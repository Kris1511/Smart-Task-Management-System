# shellcheck shell=bash disable=SC2034 # used by the scripts that read this file
# Shared by the scripts that run on the production server: deploy.sh, backup.sh, restore.sh, check-server.sh.
#
#   /opt/taskflow/.env                 settings and secrets, written by server-setup.sh and the administrator
#   /opt/taskflow/releases/<version>/  Compose files and scripts of each version, and release.env (which images)
#   /opt/taskflow/current, previous    the version that runs, and the last working one before it
#   /opt/taskflow/backups/             database backups

release=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)
root=$(cd "$release/../.." && pwd)
current=$(cat "$root/current" 2>/dev/null || true)
databases=(taskflow_auth taskflow_project taskflow_task taskflow_notification)

fail() { echo "$1" >&2; exit 1; }

[ -r "$root/.env" ] || fail "$root/.env is missing; see docs/DEPLOYMENT.md"

# compose VERSION ARGUMENTS...: Docker Compose with the files and images of that version
compose() {
  local version=$1
  shift
  docker compose --env-file "$root/.env" --env-file "$root/releases/$version/release.env" \
    -f "$root/releases/$version/infrastructure/docker-compose.yml" \
    -f "$root/releases/$version/infrastructure/docker-compose.prod.yml" "$@"
}
