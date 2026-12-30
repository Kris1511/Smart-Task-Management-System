#!/bin/bash
# Saves the databases of all four services and the uploaded files on this server, in the folder backups:
#
#   <UTC time>_<version>.sql.gz   the databases
#   <UTC time>_<version>.files    the names of the uploaded files that belong to them
#   files/<service>/              the uploaded files themselves, each only once for all backups: their content never changes
#
# Runs every night (taskflow-backup.timer) and before every deployment. By hand:
#
#   bash /opt/taskflow/releases/$(cat /opt/taskflow/current)/infrastructure/scripts/backup.sh
#
# All four databases are read at the same moment, so they fit together. Files are copied before that and once more afterwards,
# so that one that is deleted or added meanwhile is not missing. Keeps the backups of 14 days, and always the newest 7.
# The files hold personal data and stay readable for the deployment user only.
set -euo pipefail
. "$(dirname "${BASH_SOURCE[0]}")/server-lib.sh"
[ -n "$current" ] || fail "No version is running, so there is nothing to back up."

umask 077
mkdir -p "$root/backups"
cd "$root/backups"
exec 8> "$root/backup.lock"
flock -w 600 8 || fail "Another backup is still running."

name="$(date -u +%Y%m%dT%H%M%SZ)_$current"
file="$name.sql.gz"
trap 'rm -rf "$file.part" "$name.files.part" files/incoming' EXIT

# Copies the uploaded files that are not here yet, and adds the names of all to the list.
save_files() {
  local service present new
  for service in "${file_services[@]}"; do
    mkdir -p "files/$service"
    for _ in 1 2 3; do
      present=$(stored_files "$service") || return 1
      new=$(comm -23 <(echo "$present") <(cd "files/$service" && file_names) | sed '/^$/d')
      if [ -z "$new" ]; then
        sed "/^\$/d; s#^#$service/#" <<< "$present" >> "$name.files.part"
        continue 2
      fi
      # Through a folder of its own, so that an interrupted copy never looks like a complete file.
      rm -rf files/incoming && mkdir files/incoming
      # tar complains about a file that was deleted a moment ago. The next round sees whether that was all.
      # shellcheck disable=SC2016 # filled in inside the container
      { in_volume "$service" 'cd "/files/$1" && tar -cf - -T -' <<< "$new" || true; } | tar -xf - -C files/incoming || continue
      (cd files/incoming && file_names) | while IFS= read -r one; do
        mkdir -p "files/$service/${one%/*}"
        mv "files/incoming/$one" "files/$service/$one"
      done
    done
    return 1
  done
}

save_files || fail "The uploaded files could not be saved."
# shellcheck disable=SC2016 # the password is filled in inside the container, and is on no command line
compose "$current" exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump -uroot --single-transaction --quick \
  --routines --triggers --no-tablespaces --set-gtid-purged=OFF --databases "$@"' sh "${databases[@]}" < /dev/null | gzip > "$file.part"

# mysqldump writes this line last. Without it the file is not complete, whatever the exit codes said.
gzip -dc "$file.part" | tail -n 1 | grep -q '^-- Dump completed' || fail "The backup is not complete."
save_files || fail "The uploaded files could not be saved."
sort -u -o "$name.files.part" "$name.files.part"
mv "$name.files.part" "$name.files"
mv "$file.part" "$file"
echo "Backup: $root/backups/$file ($(du -h "$file" | cut -f1)) and $(wc -l < "$name.files") uploaded files"

# shellcheck disable=SC2012 # the names are made above
ls -1 ./*_r*.sql.gz | sort -r | tail -n +8 | while IFS= read -r old; do
  if [ -n "$(find "$old" -mtime +14)" ]; then rm -f "$old" "${old%.sql.gz}.files"; fi
done

# Uploaded files that no backup needs any more. While one has no list, nobody knows which files it needs: then all stay.
for one in ./*.sql.gz; do
  [ -e "${one%.sql.gz}.files" ] || exit 0
done
needed=$(sort -u ./*.files)
comm -23 <(cd files && find . -type f | sed 's#^\./##' | sort) <(echo "$needed") | while IFS= read -r one; do rm -f "files/$one"; done
