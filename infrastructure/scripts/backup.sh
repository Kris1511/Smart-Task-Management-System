#!/bin/bash
# Saves the databases of all four services in one file on this server: backups/<UTC time>_<version>.sql.gz
# Runs every night (taskflow-backup.timer) and before every deployment. By hand:
#
#   bash /opt/taskflow/releases/$(cat /opt/taskflow/current)/infrastructure/scripts/backup.sh
#
# All four are read at the same moment, so they fit together. Keeps the backups of 14 days, and always the newest 7.
# The files hold personal data and stay readable for the deployment user only.
set -euo pipefail
. "$(dirname "${BASH_SOURCE[0]}")/server-lib.sh"
[ -n "$current" ] || fail "No version is running, so there is nothing to back up."

umask 077
mkdir -p "$root/backups"
cd "$root/backups"
exec 8> "$root/backup.lock"
flock -w 600 8 || fail "Another backup is still running."

file="$(date -u +%Y%m%dT%H%M%SZ)_$current.sql.gz"
trap 'rm -f "$file.part"' EXIT
# shellcheck disable=SC2016 # the password is filled in inside the container, and is on no command line
compose "$current" exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump -uroot --single-transaction --quick \
  --routines --triggers --no-tablespaces --set-gtid-purged=OFF --databases "$@"' sh "${databases[@]}" < /dev/null | gzip > "$file.part"

# mysqldump writes this line last. Without it the file is not complete, whatever the exit codes said.
gzip -dc "$file.part" | tail -n 1 | grep -q '^-- Dump completed' || fail "The backup is not complete."
mv "$file.part" "$file"
echo "Backup: $root/backups/$file ($(du -h "$file" | cut -f1))"

# shellcheck disable=SC2012 # the names are made above
ls -1 ./*_r*.sql.gz | sort -r | tail -n +8 | while IFS= read -r old; do
  find "$old" -mtime +14 -delete
done
