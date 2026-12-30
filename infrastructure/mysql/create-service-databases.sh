#!/bin/bash
# Creates (if missing) one database and one account per TaskFlow service. Each account has rights on its own database only.
#
# Safe to re-run: passwords and rights are set to match the environment again, nothing is dropped. Runs as the "db-setup"
# service of docker-compose.yml, and through scripts/provision-service-databases.ps1.
# Needs in the environment: MYSQL_PWD (root's password), AUTH_, PROJECT_, TASK_ and NOTIFICATION_DB_PASSWORD; MYSQL_HOST
# unless it runs in the MySQL container itself. No password is printed or put on a command line.
set -euo pipefail

services="AUTH PROJECT TASK NOTIFICATION"
problems=""
used=" "
for service in $services; do
  name="${service}_DB_PASSWORD"
  password="${!name:-}"
  if [ -z "$password" ]; then
    problems+="  - $name is missing"$'\n'
  elif [[ "$password" == change-me* ]]; then
    problems+="  - $name still has the placeholder value"$'\n'
  # The limited set of characters is safe inside SQL quotes.
  elif [[ ! "$password" =~ ^[A-Za-z0-9+/=._~-]{16,128}$ ]]; then
    problems+="  - $name must be 16-128 characters of A-Z a-z 0-9 + / = . _ ~ - (e.g. openssl rand -base64 24)"$'\n'
  elif [[ "$used" == *" $password "* ]]; then
    problems+="  - $name is the same as another one; each service needs its own"$'\n'
  fi
  used+="$password "
done
if [ -n "$problems" ]; then
  printf 'Fix .env first:\n%s' "$problems" >&2
  exit 1
fi

# Started empty, the services could not take over the data of the former single application any more (docker-compose.yml only).
old="${OLD_DATABASE:-}"
if [[ "$old" =~ ^[A-Za-z0-9_]+$ ]] && [ "${WITHOUT_OLD_DATA:-}" != yes ]; then
  query() { mysql -uroot --batch --skip-column-names -e "$1"; }
  tables=$(query "SELECT CONCAT(' ', table_schema, '.', table_name, ' ') FROM information_schema.tables WHERE table_name = 'users'")
  if [[ "$tables" == *" $old.users "* && "$tables" != *" taskflow_auth.users "* ]] && [ "$(query "SELECT COUNT(*) FROM $old.users")" -gt 0 ]; then
    echo "$old holds data that has not been copied to the service databases yet. See \"Moving existing data\" in README.md," >&2
    echo "or set WITHOUT_OLD_DATA=yes in .env to start empty." >&2
    exit 1
  fi
fi

for service in $services; do
  name="${service}_DB_PASSWORD"
  database="taskflow_${service,,}"
  account="${database}_app"
  # Table rights include what the Flyway migrations need. No global rights.
  cat <<SQL
CREATE DATABASE IF NOT EXISTS \`$database\` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER IF NOT EXISTS '$account'@'%' IDENTIFIED BY '${!name}';
ALTER USER '$account'@'%' IDENTIFIED BY '${!name}';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, DROP, INDEX, REFERENCES ON \`$database\`.* TO '$account'@'%';
SHOW GRANTS FOR '$account'@'%';
SQL
done | mysql -uroot --batch --skip-column-names
echo "Service databases and accounts are ready."
