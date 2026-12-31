#!/bin/bash
# Prepares a new server (Ubuntu 24.04) for TaskFlow. Run it on the server as root, from a copy of the folder "infrastructure":
#
#   sudo bash infrastructure/scripts/server-setup.sh <address> <your email> <file with the public deployment key>
#   sudo bash infrastructure/scripts/server-setup.sh taskflow.example.com you@example.com taskflow-deploy.pub
#
# The address must already point to this server. Safe to run again: it never replaces /opt/taskflow/.env.
#
# It installs Docker, Nginx and Certbot, closes the firewall except for SSH, HTTP and HTTPS, gets the certificate, makes the
# user "deploy", /opt/taskflow and its .env with new passwords, and starts the nightly backup and the check every 5 minutes.
# CERTBOT_OPTIONS=--test-cert tries everything with a test certificate.
set -euo pipefail

fail() { echo "$1" >&2; exit 1; }
step() { echo; echo "== $1"; }

[ $# -eq 3 ] || fail "Usage: server-setup.sh <address> <your email> <file with the public deployment key>"
domain=$1 email=$2 key_file=$3
infrastructure=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
[ "$(id -u)" = 0 ] || fail "Run it as root (sudo)."
grep -q '^VERSION_ID="24.04"' /etc/os-release || fail "Made for Ubuntu 24.04."
[[ "$domain" =~ ^([a-z0-9]([a-z0-9-]*[a-z0-9])?\.)+[a-z]{2,}$ ]] || fail "Not an address like taskflow.example.com: $domain"
[[ "$email" =~ ^[^@[:space:]]+@[^@[:space:]]+\.[^@[:space:]]+$ ]] || fail "Not an email address: $email"
if grep -q "PRIVATE KEY" "$key_file"; then fail "$key_file is the PRIVATE key. That one belongs only into GitHub; bring the .pub file."; fi
ssh-keygen -l -f "$key_file" > /dev/null 2>&1 || fail "$key_file is not a public SSH key."

step "Programs"
export DEBIAN_FRONTEND=noninteractive
apt-get update -q
apt-get install -q -y ca-certificates curl openssl nginx certbot ufw unattended-upgrades
if ! docker compose version > /dev/null 2>&1; then
  install -m 755 -d /etc/apt/keyrings
  curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
  echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu noble stable" \
    > /etc/apt/sources.list.d/docker.list
  apt-get update -q
  apt-get install -q -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
fi
systemctl enable --now docker nginx certbot.timer unattended-upgrades
printf 'APT::Periodic::Update-Package-Lists "1";\nAPT::Periodic::Unattended-Upgrade "1";\n' > /etc/apt/apt.conf.d/20auto-upgrades

step "Firewall: only SSH, HTTP and HTTPS"
# The port SSH really uses, so that nobody is locked out.
for port in $(sshd -T | awk '$1 == "port" {print $2}'); do ufw allow "$port/tcp"; done
ufw allow 80/tcp
ufw allow 443/tcp
ufw default deny incoming
ufw --force enable

step "SSH: only with a key"
admin_home=$(getent passwd "${SUDO_USER:-root}" | cut -d: -f6)
if [ -s "$admin_home/.ssh/authorized_keys" ]; then
  # Read before the other files there; for SSH the first value counts.
  printf 'PasswordAuthentication no\nKbdInteractiveAuthentication no\nPermitRootLogin prohibit-password\n' > /etc/ssh/sshd_config.d/10-taskflow.conf
  sshd -t
  systemctl try-reload-or-restart ssh
  echo "Signing in with a password is off."
else
  echo "NOT DONE: ${SUDO_USER:-root} has no key yet, and would be locked out. Add one, then run this script again."
fi

step "User deploy and /opt/taskflow"
id deploy > /dev/null 2>&1 || adduser --disabled-password --gecos "" deploy
usermod -aG docker deploy
install -d -o deploy -g deploy -m 700 /home/deploy/.ssh
# "restrict": commands only; no port forwarding, no terminal.
echo "restrict $(cat "$key_file")" | install -o deploy -g deploy -m 600 /dev/stdin /home/deploy/.ssh/authorized_keys
install -d -o deploy -g deploy -m 750 /opt/taskflow
install -d -o deploy -g deploy -m 755 /var/lib/taskflow

if [ -e /opt/taskflow/.env ]; then
  echo "/opt/taskflow/.env exists and stays as it is."
else
  secret() { openssl rand -base64 48 | tr -d '\n'; }
  {
    echo "# Made by server-setup.sh. Keep it on this server; what each value means: .env.example in the repository."
    for name in MYSQL_ROOT MYSQL REDIS AUTH_DB PROJECT_DB TASK_DB NOTIFICATION_DB; do echo "${name}_PASSWORD=$(openssl rand -hex 24)"; done
    echo "JWT_SECRET=$(secret)"
    echo "INTERNAL_TOKEN_SECRET=$(secret)"
    echo "CORS_ALLOWED_ORIGINS=https://$domain"
    echo "APP_URL=https://$domain"
    echo "BOOTSTRAP_ADMIN_EMAIL=$email"
    echo "BOOTSTRAP_ADMIN_PASSWORD=Tf1-$(openssl rand -hex 12)"
  } | install -o deploy -g deploy -m 600 /dev/stdin /opt/taskflow/.env
  echo "/opt/taskflow/.env made, with passwords that exist nowhere else."
fi

step "Nginx and the certificate"
install -d -m 755 /var/www/certbot
site=/etc/nginx/sites-available/taskflow
if [ ! -e "/etc/letsencrypt/live/$domain/fullchain.pem" ]; then
  # Without a certificate only the first part works, and that is what Let's Encrypt needs to give one.
  sed -e "s/__DOMAIN__/$domain/g" -e '/^# --- HTTPS/,$d' "$infrastructure/nginx/taskflow.conf" > "$site"
  ln -sfn "$site" /etc/nginx/sites-enabled/default   # in place of Nginx's own welcome page
  nginx -t -q
  systemctl reload nginx
  # shellcheck disable=SC2086 # may be several options
  certbot certonly --webroot -w /var/www/certbot -d "$domain" -m "$email" --agree-tos --no-eff-email --non-interactive ${CERTBOT_OPTIONS:-} \
    || fail "No certificate. Does $domain point to this server (getent hosts $domain)? Is port 80 open at your provider too? Then run this script again; what is done stays."
fi
sed "s/__DOMAIN__/$domain/g" "$infrastructure/nginx/taskflow.conf" > "$site"
ln -sfn "$site" /etc/nginx/sites-enabled/default
nginx -t -q
systemctl reload nginx
# Certbot renews by itself (certbot.timer); Nginx has to notice.
printf '#!/bin/sh\nsystemctl reload nginx\n' | install -m 755 /dev/stdin /etc/letsencrypt/renewal-hooks/deploy/reload-nginx.sh

step "Nightly backup, and a check every 5 minutes"
# Both use the scripts of the version that is running.
unit() {   # name, description, script, when
  cat > "/etc/systemd/system/$1.service" <<END
[Unit]
Description=$2
After=docker.service
ConditionPathExists=/opt/taskflow/current

[Service]
Type=oneshot
User=deploy
ExecStart=/bin/bash -c 'exec bash "/opt/taskflow/releases/\$\$(cat /opt/taskflow/current)/infrastructure/scripts/$3"'
END
  cat > "/etc/systemd/system/$1.timer" <<END
[Unit]
Description=$2

[Timer]
$4

[Install]
WantedBy=timers.target
END
}
unit taskflow-backup "TaskFlow: nightly database backup" backup.sh $'OnCalendar=*-*-* 02:30:00\nPersistent=true'
unit taskflow-check "TaskFlow: is everything all right?" check-server.sh 'OnCalendar=*:0/5'
systemctl daemon-reload
systemctl enable --now taskflow-backup.timer taskflow-check.timer

step "Done"
cat <<END
Next: the settings on GitHub (docs/DEPLOYMENT.md), then the first deployment.
For the GitHub secret DEPLOY_KNOWN_HOSTS, this server's identity:

$domain $(cut -d' ' -f1,2 /etc/ssh/ssh_host_ed25519_key.pub)

First sign-in after the deployment: $email, password:  sudo grep BOOTSTRAP_ADMIN_PASSWORD /opt/taskflow/.env
Change it under Profile, then delete that line from the file.
END
