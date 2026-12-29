<#
.SYNOPSIS
  Creates one database and one MySQL account per TaskFlow service (Phase 8) in the Docker MySQL.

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

function Read-EnvFile([string]$path) {
	if (-not (Test-Path $path)) { throw "No .env file at $path. Copy .env.example to .env and fill it in first." }
	$values = @{}
	foreach ($line in Get-Content $path) {
		$trimmed = $line.Trim()
		if ($trimmed -eq "" -or $trimmed.StartsWith("#")) { continue }
		$eq = $trimmed.IndexOf("=")
		if ($eq -lt 1) { continue }
		$key = $trimmed.Substring(0, $eq).Trim()
		$value = $trimmed.Substring($eq + 1).Trim()
		if ($value.Length -ge 2 -and (($value.StartsWith('"') -and $value.EndsWith('"')) -or ($value.StartsWith("'") -and $value.EndsWith("'")))) {
			$value = $value.Substring(1, $value.Length - 2)
		}
		$values[$key] = $value
	}
	return $values
}

$services = [ordered]@{
	auth         = "AUTH_DB_PASSWORD"
	project      = "PROJECT_DB_PASSWORD"
	task         = "TASK_DB_PASSWORD"
	notification = "NOTIFICATION_DB_PASSWORD"
}

$envValues = Read-EnvFile $EnvFile
$problems = @()
foreach ($name in $services.Values) {
	$value = $envValues[$name]
	if ([string]::IsNullOrEmpty($value)) { $problems += "$name is missing"; continue }
	if ($value -like "change-me*" -or $value -like "replace-with*") { $problems += "$name still has the placeholder value"; continue }
	# Restricting the characters keeps the value safe inside SQL quotes without escaping.
	if ($value -notmatch '^[A-Za-z0-9+/=._~-]{16,128}$') {
		$problems += "$name must be 16-128 characters of A-Z a-z 0-9 + / = . _ ~ - (e.g. openssl rand -base64 24)"
	}
}
$distinct = @($services.Values | ForEach-Object { $envValues[$_] } | Where-Object { $_ } | Select-Object -Unique)
if ($problems.Count -eq 0 -and $distinct.Count -ne $services.Count) { $problems += "each service needs its own password" }
if ($problems.Count -gt 0) {
	throw ("Fix .env first:`n  - " + ($problems -join "`n  - "))
}

$sql = New-Object System.Text.StringBuilder
foreach ($service in $services.Keys) {
	$db = "taskflow_$service"
	$user = "taskflow_${service}_app"
	$password = $envValues[$services[$service]]
	[void]$sql.AppendLine("CREATE DATABASE IF NOT EXISTS ``$db`` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;")
	[void]$sql.AppendLine("CREATE USER IF NOT EXISTS '$user'@'%' IDENTIFIED BY '$password';")
	[void]$sql.AppendLine("ALTER USER '$user'@'%' IDENTIFIED BY '$password';")
	# Table rights for the service's own schema, including what Flyway migrations need. No global rights.
	[void]$sql.AppendLine("GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, DROP, INDEX, REFERENCES ON ``$db``.* TO '$user'@'%';")
}
foreach ($service in $services.Keys) {
	[void]$sql.AppendLine("SHOW GRANTS FOR 'taskflow_${service}_app'@'%';")
}

# The root password is read from the container's own environment, never passed on this machine's command line.
$mysqlInContainer = 'MYSQL_PWD=$MYSQL_ROOT_PASSWORD exec mysql -uroot --batch --skip-column-names'
if ($Container) {
	$output = $sql.ToString() | docker exec -i $Container sh -c $mysqlInContainer
}
else {
	$running = docker compose --env-file $EnvFile -f $ComposeFile ps --status running -q mysql
	if (-not $running) {
		throw "The MySQL container is not running. Start it with: docker compose --env-file .env -f infrastructure/docker-compose.yml up -d mysql"
	}
	$output = $sql.ToString() | docker compose --env-file $EnvFile -f $ComposeFile exec -T mysql sh -c $mysqlInContainer
}
if ($LASTEXITCODE -ne 0) { throw "MySQL reported an error (exit code $LASTEXITCODE); nothing after the failing statement was applied." }

Write-Output "Service databases and accounts are ready. Rights per account:"
$output | ForEach-Object { Write-Output "  $_" }
