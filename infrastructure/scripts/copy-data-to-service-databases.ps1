<#
.SYNOPSIS
  Copies the data of the single application (up to Phase 7) into the per-service databases (Phase 8).

.DESCRIPTION
  Reads taskflow_db (MYSQL_DATABASE in .env) and never changes it; it stays as a backup.

    taskflow_auth          users, refresh_tokens
    taskflow_project       projects, project_members
    taskflow_task          tasks, task_comments, task_history
    taskflow_notification  notifications, notification_mutes

  IDs, passwords and sign-in sessions stay valid. Each database also gets its own part of the migration history, so the
  services continue from there and add the tables of newer versions themselves. Afterwards every copied table is compared
  with the original (row count and checksum).

  Run it once, after provision-service-databases.ps1 and BEFORE the services start for the first time: auth-service
  creates a first administrator in an empty database. The application and the services must be stopped.

  Nothing is copied if a service database already holds data. -Replace deletes that data first; it touches only the
  service databases, never taskflow_db.

.EXAMPLE
  # From the repository root, with the MySQL container running:
  powershell -ExecutionPolicy Bypass -File infrastructure\scripts\copy-data-to-service-databases.ps1
#>
param(
	# Delete what the service databases hold and copy again.
	[switch]$Replace,
	[string]$EnvFile = (Join-Path $PSScriptRoot "..\..\.env"),
	[string]$ComposeFile = (Join-Path $PSScriptRoot "..\docker-compose.yml"),
	# Use this container instead of the compose service (used for testing).
	[string]$Container = ""
)

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "lib.ps1")

$envValues = Read-EnvFile $EnvFile
$source = if ($envValues["MYSQL_DATABASE"]) { $envValues["MYSQL_DATABASE"] } else { "taskflow_db" }
$sourceAccount = if ($envValues["MYSQL_USERNAME"]) { $envValues["MYSQL_USERNAME"] } else { "taskflow_app" }
if ("$source$sourceAccount" -notmatch '^[A-Za-z0-9_]+$') { throw "MYSQL_DATABASE and MYSQL_USERNAME may contain only letters, digits and _." }
$mysql = Get-MySqlContainer $Container $EnvFile $ComposeFile

# ---- Checks; nothing is changed until all of them pass ----

$databases = @(Invoke-MySql $mysql "SELECT schema_name FROM information_schema.schemata;")
if ($databases -notcontains $source) { throw "There is no database $source to copy from." }
$missing = @($ServiceDatabases.Database | Where-Object { $databases -notcontains $_ })
if ($missing.Count -gt 0) { throw "Missing: $($missing -join ', '). Run provision-service-databases.ps1 first." }

$existing = @(Invoke-MySql $mysql "SELECT CONCAT(table_schema, '.', table_name) FROM information_schema.tables WHERE table_schema LIKE 'taskflow%';")
$needed = @($ServiceDatabases.Migrations)
$applied = @()
if ($existing -contains "$source.flyway_schema_history") {
	$applied = @(Invoke-MySql $mysql "SELECT version FROM $source.flyway_schema_history WHERE success = 1;")
}
$notApplied = @($needed | Where-Object { $applied -notcontains $_ } | Sort-Object)
if ($notApplied.Count -gt 0) {
	throw "$source is not up to date (migration $($notApplied -join ', ') missing). Start the Phase 7 application (commit a7a7cf5) once, stop it, and try again."
}

$accounts = @($sourceAccount) + $ServiceDatabases.Account
$connected = @(Invoke-MySql $mysql "SELECT DISTINCT user FROM information_schema.processlist WHERE user IN ('$($accounts -join "','")');")
if ($connected.Count -gt 0) {
	throw "Still connected to MySQL: $($connected -join ', '). Stop the TaskFlow application and services first, so that no change is missed."
}

$filled = @()
foreach ($target in $ServiceDatabases) {
	foreach ($table in $target.Tables + $target.NewTables) {
		$name = "$($target.Database).$table"
		if ($existing -contains $name) {
			$rows = [long](Invoke-MySql $mysql "SELECT COUNT(*) FROM $name;")
			if ($rows -gt 0) { $filled += "$name ($rows rows)" }
		}
	}
}
if ($filled.Count -gt 0 -and -not $Replace) {
	throw "Nothing was copied, because the service databases already hold data: $($filled -join ', ').`nTo delete that data and copy again from ${source}, run this script with -Replace."
}

# ---- Copy ----

foreach ($target in $ServiceDatabases) {
	$db = $target.Database
	$versions = "'" + ($target.Migrations -join "','") + "'"
	# Only -Replace can meet them with data in them. They must go: with the copied history the service creates them again.
	$drop = ($target.NewTables | ForEach-Object { "DROP TABLE IF EXISTS $db.$_;" }) -join "`n"
	# The dump recreates the tables exactly (keys, checks, next ID); the history tells Flyway they are already there.
	[void](Invoke-InMySqlContainer $mysql @"
mysql -uroot <<'END_SQL'
SET FOREIGN_KEY_CHECKS = 0;
$drop
END_SQL
mysqldump -uroot --single-transaction --no-tablespaces --set-gtid-purged=OFF --skip-triggers $source $($target.Tables -join ' ') | mysql -uroot $db
mysql -uroot <<'END_SQL'
DROP TABLE IF EXISTS $db.flyway_schema_history;
CREATE TABLE $db.flyway_schema_history LIKE $source.flyway_schema_history;
INSERT INTO $db.flyway_schema_history SELECT * FROM $source.flyway_schema_history WHERE version IN ($versions);
END_SQL
"@)
}

# ---- Compare every table with the original ----

$different = @()
Write-Output "Copied from ${source}:"
foreach ($target in $ServiceDatabases) {
	foreach ($table in $target.Tables) {
		$original = "$source.$table"
		$copy = "$($target.Database).$table"
		$counts = (Invoke-MySql $mysql "SELECT (SELECT COUNT(*) FROM $original), (SELECT COUNT(*) FROM $copy);") -split "`t"
		$sums = @(Invoke-MySql $mysql "CHECKSUM TABLE $original, $copy;" | ForEach-Object { ($_ -split "`t")[1] })
		$same = $counts[0] -eq $counts[1] -and $sums.Count -eq 2 -and $sums[0] -match '^\d+$' -and $sums[0] -eq $sums[1]
		if (-not $same) { $different += $copy }
		Write-Output ("  {0,-42} {1,8} rows   {2}" -f $copy, $counts[1], $(if ($same) { "same as the original" } else { "DIFFERENT" }))
	}
}
if ($different.Count -gt 0) {
	throw "These copies differ from the original: $($different -join ', '). $source is unchanged; run this script again with -Replace."
}
Write-Output "$source was only read and stays as a backup. Next: infrastructure\scripts\start-backend.ps1"
