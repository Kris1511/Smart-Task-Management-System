#!/bin/bash
# Looks after the production server, every 5 minutes (taskflow-check.timer): containers, the site over HTTPS, certificate,
# disk, memory, age of the last backup. By hand:
#
#   bash /opt/taskflow/releases/$(cat /opt/taskflow/current)/infrastructure/scripts/check-server.sh
#
# Details go to the log (journalctl -u taskflow-check). The site shows only "ok" or "problem" and the time, in /status.txt;
# the Monitor workflow on GitHub reads that, and GitHub sends a mail when it fails.
set -euo pipefail
. "$(dirname "${BASH_SOURCE[0]}")/server-lib.sh"
status_file=${STATUS_FILE:-/var/lib/taskflow/status.txt}
site=$(sed -n 's/^CORS_ALLOWED_ORIGINS=//p' "$root/.env" | cut -d, -f1)
host=${site#https://}

problems=()
problem() { problems+=("$1"); echo "PROBLEM  $1"; }

report() {
  echo "$1 $(date +%s)" > "$status_file.new"
  chmod 644 "$status_file.new"
  mv "$status_file.new" "$status_file"
}

[ -n "$current" ] || { echo "Nothing is deployed yet."; report ok; exit 0; }
# During a deployment containers are down on purpose. It has its own checks, and ends by itself.
exec 9> "$root/deploy.lock"
flock -n 9 || { echo "A deployment is running."; report ok; exit 0; }
flock -u 9

containers=$(compose "$current" ps -a --format '{{.Service}} {{.State}} {{.Health}}' < /dev/null)
for service in mysql redis auth-service project-service task-service notification-service api-gateway web; do
  grep -q "^$service running healthy" <<< "$containers" || problem "$service: $(grep "^$service " <<< "$containers" || echo missing)"
done

# From the server itself, but by its public name, so that Nginx and the certificate are tested too.
answer() { curl -s -o /dev/null -m 15 --resolve "$host:443:127.0.0.1" -w '%{http_code}' "$1" || true; }
page=$(answer "$site/")
[ "$page" = 200 ] || problem "$site/ answers $page instead of 200"
api=$(answer "$site/api/auth/me")
[ "$api" = 401 ] || problem "$site/api/auth/me answers $api instead of 401"

# Renewed 30 days before it ends; at 14 days that has failed for two weeks.
certificate=$(openssl s_client -connect 127.0.0.1:443 -servername "$host" < /dev/null 2>/dev/null || true)
openssl x509 -noout -checkend $((14 * 86400)) <<< "$certificate" > /dev/null 2>&1 || problem "the certificate ends in less than 14 days, or there is none"

while read -r used where; do
  [ "${used%\%}" -lt 85 ] || problem "disk $where is $used full"
done < <(df --output=pcent,target "$root" /var/lib/docker 2>/dev/null | tail -n +2 | sort -u)

free=$(awk '/^MemTotal/ {total=$2} /^MemAvailable/ {print int($2 * 100 / total)}' /proc/meminfo)
[ "$free" -ge 7 ] || problem "only $free% of the memory is available"

[ -n "$(find "$root/backups" -name '*.sql.gz' -mmin -1560 2>/dev/null | head -1)" ] || problem "the last backup is older than 26 hours"

if [ ${#problems[@]} -eq 0 ]; then
  report ok
  echo "ok: 8 containers healthy, site, certificate, disk, memory ($free% available) and backup"
else
  report problem
  exit 1
fi
