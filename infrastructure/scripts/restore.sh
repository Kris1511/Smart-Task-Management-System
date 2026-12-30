#!/bin/bash
# Replaces the databases of all four services with a backup, brings back the uploaded files that belong to it, and starts
# everything again:
#
#   bash /opt/taskflow/releases/$(cat /opt/taskflow/current)/infrastructure/scripts/restore.sh <file>
#
# Everything entered since that backup is gone afterwards, so it asks first, and it saves the present state before it starts.
# On a new server: server-setup.sh, deploy the version in the file's name (or a later one), then this script. The passwords
# in .env may be different ones; people only have to sign in again.
set -euo pipefail
. "$(dirname "${BASH_SOURCE[0]}")/server-lib.sh"
[ -n "$current" ] || fail "Deploy a version first; the backup is loaded into its databases."
# shellcheck disable=SC2012 # the names are made by backup.sh
[ -r "${1:-}" ] || fail "Which backup? $(ls "$root/backups" 2>/dev/null | tail -5 | tr '\n' ' ')"
file=$(realpath "$1")

gzip -dc "$file" | tail -n 1 | grep -q '^-- Dump completed' || fail "$file is damaged or not complete; nothing was changed."
# shellcheck disable=SC2016 # the ` belong to the file
contents=$(gzip -dc "$file" | sed -n 's/^USE `\(.*\)`;$/\1/p')
for database in "${databases[@]}"; do
  grep -qx "$database" <<< "$contents" || fail "$file does not contain $database; nothing was changed."
done

# The uploaded files are beside it, see backup.sh. Without them the databases can still be restored.
files_list=${file%.sql.gz}.files
saved_files=$(dirname "$file")/files
if [ ! -r "$files_list" ]; then
  echo "There is no list of uploaded files ($(basename "$files_list")), so none will be brought back."
  files_list=/dev/null
fi
missing=$(while IFS= read -r one; do [ -r "$saved_files/$one" ] || echo "$one"; done < "$files_list" | wc -l)
[ "$missing" -eq 0 ] || echo "NOTE: $missing of $(wc -l < "$files_list") uploaded files are not in $saved_files."

echo "This replaces ALL present data of $current with $(basename "$file")."
read -r -p "Type  restore  to go on: " answer
[ "$answer" = restore ] || fail "Nothing was changed."

if ! bash "$release/infrastructure/scripts/backup.sh"; then
  # For example when an earlier try stopped half-way and some databases are missing.
  read -r -p "The present data could not be saved. Type  lose it  to go on without: " answer
  [ "$answer" = "lose it" ] || fail "Nothing was changed."
fi

exec 9> "$root/deploy.lock"
flock -n 9 || fail "A deployment is running; nothing was changed."
# Redis too: it keeps nothing on disk, so its copies of the old data are gone.
compose "$current" stop web api-gateway auth-service project-service task-service notification-service redis < /dev/null

# Dropped first: a table that is newer than the backup would otherwise stay and get in the way of the next migration.
{
  for database in "${databases[@]}"; do echo "DROP DATABASE IF EXISTS \`$database\`;"; done
  gzip -dc "$file"
} | {
  # shellcheck disable=SC2016 # as in backup.sh
  compose "$current" exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot'
} || fail "Loading stopped half-way, and TaskFlow is stopped. Run this script again, with this file or the one saved just now."

# Only what is not there. Files that were added since the backup stay on the disk, but nobody can reach them any more.
for service in "${file_services[@]}"; do
  present=$(stored_files "$service") || fail "The uploaded files cannot be read, and TaskFlow is stopped. Run this script again."
  needed=$(comm -13 <(echo "$present") <(sed -n "s#^$service/##p" "$files_list" | sort) \
    | while IFS= read -r one; do if [ -r "$saved_files/$service/$one" ]; then echo "$one"; fi; done)
  [ -n "$needed" ] || continue
  # shellcheck disable=SC2016 # filled in inside the container
  tar -cf - -C "$saved_files/$service" -T - <<< "$needed" \
    | in_volume "$service" 'mkdir -p "/files/$1" && cd "/files/$1" && tar -xf -' \
    || fail "The uploaded files could not be brought back, and TaskFlow is stopped. Run this script again."
  echo "$(wc -l <<< "$needed") uploaded files brought back for $service"
done
flock -u 9

exec bash "$root/releases/$current/infrastructure/scripts/deploy.sh" --without-backup
