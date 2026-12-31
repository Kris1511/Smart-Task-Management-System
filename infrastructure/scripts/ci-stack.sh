#!/bin/bash
# The whole system in containers, for the CI workflow: ci-stack.sh build | start | test | logs | save FILE
#
# Uses an empty database and passwords made up on the spot. Made for a machine that is thrown away afterwards: it
# removes nothing. On a developer's computer use run-e2e.ps1. "test" needs Node, "npm ci" in frontend, Google Chrome
# and PowerShell.
set -euo pipefail
cd "$(dirname "$0")/../.."

export COMPOSE_PROJECT_NAME="${COMPOSE_PROJECT_NAME:-taskflow-ci}"
web_port="${WEB_PORT:-5173}"
env_file=.run/ci/.env
images="web api-gateway auth-service project-service task-service notification-service"

fail() { echo "FAIL  $1" >&2; exit 1; }

if [ ! -e "$env_file" ]; then
  command -v openssl > /dev/null || fail "openssl is needed to make up the passwords"
  mkdir -p "$(dirname "$env_file")"
  (
    umask 077
    {
      for name in MYSQL_ROOT MYSQL REDIS AUTH_DB PROJECT_DB TASK_DB NOTIFICATION_DB; do echo "${name}_PASSWORD=$(openssl rand -hex 24)"; done
      echo "JWT_SECRET=$(openssl rand -base64 48 | tr -d '\n')"
      echo "INTERNAL_TOKEN_SECRET=$(openssl rand -base64 48 | tr -d '\n')"
      echo "BOOTSTRAP_ADMIN_EMAIL=admin@ci.test"
      echo "BOOTSTRAP_ADMIN_PASSWORD=Ci1-$(openssl rand -hex 12)"
      echo "CORS_ALLOWED_ORIGINS=http://localhost:$web_port"
    } > "$env_file"
  )
fi
value() { sed -n "s/^$1=//p" "$env_file"; }
compose() { docker compose --env-file "$env_file" -f infrastructure/docker-compose.yml -f infrastructure/docker-compose.ci.yml "$@"; }

case "${1:-}" in
  build)
    compose build
    ;;
  start)
    compose up -d --no-build --wait --wait-timeout 600 || { compose ps -a; compose logs --no-color --tail 40; exit 1; }
    compose ps -a
    ;;
  test)
    export E2E_BASE_URL="http://localhost:$web_port"
    E2E_ADMIN_EMAIL=$(value BOOTSTRAP_ADMIN_EMAIL)
    E2E_ADMIN_PASSWORD=$(value BOOTSTRAP_ADMIN_PASSWORD)
    export E2E_ADMIN_EMAIL E2E_ADMIN_PASSWORD
    export E2E_MAILBOX_URL="http://localhost:${MAILBOX_WEB_PORT:-8025}"
    playwright() { (cd frontend && node node_modules/@playwright/test/cli.js test "$1"); }

    playwright workflow.spec.ts # first: it counts on an empty system
    playwright task-features.spec.ts
    playwright collaboration.spec.ts
    playwright reports.spec.ts
    playwright account-security.spec.ts
    playwright operations.spec.ts
    # shellcheck disable=SC2016 # the password is filled in inside the container
    hits=$(compose exec -T redis sh -c 'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli info stats' | tr -d '\r' | sed -n 's/^keyspace_hits://p')
    [ "${hits:-0}" -gt 0 ] || fail "nothing was ever answered from the cache"
    echo "ok    the cache was in use ($hits hits)"

    compose stop -t 1 redis
    playwright without-redis.spec.ts

    pwsh -NoProfile -File infrastructure/scripts/check-database-isolation.ps1 -EnvFile "$env_file" -Container "$(compose ps -q mysql)" -Strict

    # The services log JSON, which writes / as \/.
    logs=$(compose logs --no-color | sed 's|\\/|/|g')
    grep -q '^task-service-1 .*"service"' <<< "$logs" || fail "task-service does not write its logs as JSON"
    errors=$(grep -E '\bERROR\b' <<< "$logs" | grep -v '^mysql-1 ' || true)
    [ -z "$errors" ] || { head -20 <<< "$errors"; fail "errors in the logs"; }
    while IFS='=' read -r name secret; do
      case "$name" in *PASSWORD | *SECRET) if grep -qF -- "$secret" <<< "$logs"; then fail "$name appears in the logs"; fi ;; esac
    done < "$env_file"
    if grep -qF 'token=' <<< "$logs"; then fail "a link for a new password appears in the logs"; fi
    echo "ok    no errors, passwords, keys or links for a new password in the logs"
    ;;
  logs)
    compose ps -a
    compose logs --no-color --tail 200
    ;;
  save)
    list=()
    for image in $images; do list+=("${TASKFLOW_IMAGES:-taskflow}/$image:${TASKFLOW_VERSION:-local}"); done
    docker save "${list[@]}" | gzip -1 > "${2:?Name the file to write}"
    ls -lh "$2"
    ;;
  *)
    sed -n '2,6p' "$0" >&2
    exit 2
    ;;
esac
