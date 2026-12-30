<#
.SYNOPSIS
  Creates one database and one MySQL account per TaskFlow service in the Docker MySQL, for running the services outside
  Docker. (With all of TaskFlow in Docker, "docker compose up" does this by itself.)

.DESCRIPTION
  Reads the service passwords from the repository-root .env:
    AUTH_DB_PASSWORD, PROJECT_DB_PASSWORD, TASK_DB_PASSWORD, NOTIFICATION_DB_PASSWORD

  Creates (if missing)              Account (rights on its own database only)
    taskflow_auth                     taskflow_auth_app
    taskflow_project                  taskflow_project_app
    taskflow_task                     taskflow_task_app
    taskflow_notification             taskflow_notification_app

  Safe to re-run: missing databases and accounts are created, and each account's password and rights are
  set to match .env. Nothing is dropped, and taskflow_db and its data are not touched. The MySQL root
  password is taken from inside the container, so no password appears on a command line or in the output.

.EXAMPLE
  # From the repository root, with the MySQL container running:
  powershell -ExecutionPolicy Bypass -File infrastructure\scripts\provision-service-databases.ps1
#>
param(
	[string]$EnvFile = (Join-Path $PSScriptRoot "..\..\.env"),
	[string]$ComposeFile = (Join-Path $PSScriptRoot "..\docker-compose.yml"),
	# Run against this container with "docker exec" instead of the compose service (used for testing).
	[string]$Container = ""
)

$ErrorActionPreference = "Stop"

. (Join-Path $PSScriptRoot "lib.ps1")

$envValues = Read-EnvFile $EnvFile
$lines = @()
foreach ($name in $ServiceDatabases.Password) {
	$value = [string]$envValues[$name]
	# Checked in full by the script below; a quote would end the string it is passed in.
	if ($value.Contains("'")) { throw "Fix .env first:`n  - $name must not contain a quote" }
	$lines += "export $name='$value'"
}
# The same script as in docker-compose.yml. The passwords go in through its input, not on a command line.
$lines += [IO.File]::ReadAllText((Join-Path $PSScriptRoot "..\mysql\create-service-databases.sh"))
Invoke-InMySqlContainer (Get-MySqlContainer $Container $EnvFile $ComposeFile) ($lines -join "`n")
