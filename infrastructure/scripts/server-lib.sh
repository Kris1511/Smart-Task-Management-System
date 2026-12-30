# shellcheck shell=bash disable=SC2034 # used by the scripts that read this file
# Shared by the scripts that run on the production server: deploy.sh, backup.sh, restore.sh, check-server.sh.
#
#   /opt/taskflow/.env                 settings and secrets, written by server-setup.sh and the administrator
#   /opt/taskflow/releases/<version>/  Compose files and scripts of each version, and release.env (which images)
#   /opt/taskflow/current, previous    the version that runs, and the last working one before it
#   /opt/taskflow/backups/             backups: databases and uploaded files (see backup.sh)

export LC_ALL=C   # one sort order everywhere
release=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)
root=$(cd "$release/../.." && pwd)
current=$(cat "$root/current" 2>/dev/null || true)
databases=(taskflow_auth taskflow_project taskflow_task taskflow_notification)
file_services=(project-service task-service)   # these keep uploaded files, each in a Docker volume under /files/<service>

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

# in_volume SERVICE SCRIPT: runs it where the uploaded files of that service are; $1 is the service. In a container of its
# own, so that it also works while the service does not run.
in_volume() {
  COMPOSE_PROGRESS=quiet compose "$current" run --rm --no-deps -T --entrypoint sh "$1" -c "$2" sh "$1"
}

# The names of the uploaded files in the present folder, sorted. Only what the services store: two characters, /, 32 characters.
file_names() { find . -type f | sed -n 's#^\./\([0-9a-f]\{2\}/[0-9a-f]\{32\}\)$#\1#p' | sort; }

# The names of the uploaded files a service has now. None if it is a version from before there were any.
stored_files() {
  # shellcheck disable=SC2016 # filled in inside the container
  in_volume "$1" 'cd "/files/$1" 2> /dev/null || exit 0; find . -type f' < /dev/null \
    | sed -n 's#^\./\([0-9a-f]\{2\}/[0-9a-f]\{32\}\)$#\1#p' | sort
}
