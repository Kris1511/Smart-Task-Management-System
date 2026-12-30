#!/bin/bash
# Runs on the production server: starts the release this file belongs to, checks it, and goes back to the version before
# if it does not work. The Deploy workflow calls it; by hand (for example to go back when GitHub cannot be reached):
#
#   bash /opt/taskflow/releases/<version>/infrastructure/scripts/deploy.sh
#
# What is where on the server: server-lib.sh. The database is backed up first; going back does not change the database.
#
# --registry-login USER: read a token from standard input and use it to fetch the images, for this run only.
# --without-backup: used by restore.sh, which has just made one.
# Prints no container logs, because the output is public when GitHub runs it: look at them on the server.
set -euo pipefail

. "$(dirname "${BASH_SOURCE[0]}")/server-lib.sh"
new=$(basename "$release")
old=$current

registry_user="" backup=yes
while [ $# -gt 0 ]; do
  case "$1" in
    --registry-login) registry_user=${2:?user name missing}; shift 2 ;;
    --without-backup) backup=no; shift ;;
    *) fail "Unknown option: $1" ;;
  esac
done

exec 9> "$root/deploy.lock"
flock -w 5 9 || fail "Another deployment is running."   # check-server.sh holds this for a moment

# Until every container is healthy; at most 10 minutes. Gives up at once when one is unhealthy or keeps crashing, which
# "docker compose up --wait" does not notice: Docker restarts it again and again.
wait_until_healthy() {
  local version=$1 deadline=$((SECONDS + 600)) containers name state health restarts seen waiting
  local -A restarts_before=()
  while [ "$SECONDS" -lt "$deadline" ]; do
    mapfile -t containers < <(compose "$version" ps -aq)
    waiting="" seen=0
    while read -r name state health restarts; do
      seen=$((seen + 1))
      # A container that this deployment did not replace, such as MySQL, may have restarted long ago.
      [ -n "${restarts_before[$name]:-}" ] || restarts_before[$name]=$restarts
      if [ $((restarts - restarts_before[$name])) -ge 3 ]; then echo "$name keeps crashing." >&2; return 1; fi
      # Docker also calls a container unhealthy for a moment when it has crashed; that is counted above.
      if [ "$state $health" = "running unhealthy" ]; then echo "$name is unhealthy." >&2; return 1; fi
      [ "$state $health" = "running healthy" ] || [ "$name $state" = "db-setup exited" ] || waiting+=" $name"
    done < <(docker inspect "${containers[@]}" --format \
      '{{index .Config.Labels "com.docker.compose.service"}} {{.State.Status}} {{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}} {{.RestartCount}}')
    # No answer from Docker, or not about every container, is not a good answer.
    if [ -z "$waiting" ] && [ "$seen" -gt 0 ] && [ "$seen" -eq "${#containers[@]}" ]; then return 0; fi
    sleep 3
  done
  echo "Not healthy after 10 minutes:${waiting:- no answer about the containers}" >&2
  return 1
}

# Healthy containers, the start page, and an answer from the services through the web app and the gateway.
start_and_check() {
  local version=$1 answer
  # Returns when MySQL is ready and db-setup has succeeded, because the services wait for that.
  compose "$version" up -d --no-build --remove-orphans || return 1
  wait_until_healthy "$version" || return 1
  compose "$version" exec -T web wget -q -O /dev/null http://127.0.0.1:8080/ || return 1
  answer=$(compose "$version" exec -T web wget -q -O /dev/null -S http://127.0.0.1:8080/api/auth/me 2>&1 || true)
  [[ "$answer" == *" 401"* ]] || { echo "Without sign-in the API should answer 401, but: ${answer:-nothing}" >&2; return 1; }
}

if [ -n "$registry_user" ]; then
  signin=$(mktemp -d)
  export DOCKER_CONFIG=$signin
  trap 'rm -rf "$signin"' EXIT
  docker login ghcr.io --username "$registry_user" --password-stdin > /dev/null
fi
exec < /dev/null

echo "Deploying $new (now running: ${old:-nothing})"
# Only what is missing: versions never change, and going back must work even when the registry cannot be reached.
compose "$new" pull --quiet --policy missing || { echo "Could not fetch the images of $new; nothing was changed." >&2; exit 1; }
# The sign-in is not needed any more, and this way it is gone even if the server stops during the rest.
[ -z "${signin:-}" ] || { rm -rf "$signin"; unset DOCKER_CONFIG; }

# A new version may change the database, and that cannot be undone. When MySQL does not run there is nothing to read, and
# the deployment may be what repairs it.
if [ -n "$old" ] && [ "$backup" = yes ]; then
  if [ -n "$(compose "$old" ps -q --status running mysql)" ]; then
    bash "$release/infrastructure/scripts/backup.sh" || fail "No backup, so nothing was changed."
  else
    echo "MySQL is not running: going on without a backup." >&2
  fi
fi

# Removes the images and files of old versions. The five newest stay, and always the running and the previous one.
tidy_up() {
  local version image
  # shellcheck disable=SC2012 # the names are checked below
  ls -1t "$root/releases" | tail -n +6 | while IFS= read -r version; do
    [[ "$version" =~ ^r[0-9]+-[0-9a-f]{7}$ ]] || continue
    if [ "$version" = "$new" ] || [ "$version" = "$(cat "$root/previous" 2>/dev/null)" ]; then continue; fi
    docker image ls --format '{{.Repository}}:{{.Tag}}' --filter "reference=*/*/*/*:$version" | while IFS= read -r image; do
      docker image rm "$image" > /dev/null || true
    done
    rm -rf "${root:?}/releases/$version"
    echo "Removed the old version $version."
  done
}

if start_and_check "$new"; then
  if [ "$old" != "$new" ]; then
    [ -z "$old" ] || echo "$old" > "$root/previous"
    echo "$new" > "$root/current"
  fi
  echo "$new is running and healthy."
  # After the very first deployment: the nightly backup may be a day away.
  [ -n "$old" ] || bash "$release/infrastructure/scripts/backup.sh" || true
  tidy_up || true
  exit 0
fi

echo "$new does not work:" >&2
compose "$new" ps -a --format '{{.Service}}: {{.Status}}' >&2 || true
if [ -z "$old" ] || [ "$old" = "$new" ]; then
  echo "There is no earlier version to go back to." >&2
  exit 1
fi
echo "Going back to $old" >&2
if start_and_check "$old"; then
  echo "$old is running again." >&2
else
  echo "$old does not work either. The system needs attention NOW." >&2
fi
exit 1
