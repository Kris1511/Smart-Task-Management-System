<#
.SYNOPSIS
  Proves that no service reads or writes another service's database. Changes nothing.

.DESCRIPTION
  Checks in the running MySQL, for each of the four services:
    - its database holds its own tables and nothing else, with no links into another database
    - its account has rights on that database only
    - its account is really refused when it tries to read every table of the other services, and the old taskflow_db
    - every statement MySQL has recorded for its database since MySQL started uses only its own tables

.EXAMPLE
  # From the repository root, with the services running or after they have run:
  powershell -ExecutionPolicy Bypass -File infrastructure\scripts\check-database-isolation.ps1
#>
param(
	[string]$EnvFile = (Join-Path $PSScriptRoot "..\..\.env"),
	[string]$ComposeFile = (Join-Path $PSScriptRoot "..\docker-compose.yml"),
	# Check this container instead of the compose service (used for testing).
	[string]$Container = "",
	# Also fail when MySQL recorded no statements of a service, or not all of them, or cut some short. For a test run, where the services have
	# certainly run and MySQL was started with a longer digest length (see run-e2e.ps1).
	[switch]$Strict
)

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "lib.ps1")

$envValues = Read-EnvFile $EnvFile
$problems = @(Get-EnvProblems $envValues $ServiceDatabases.Password)
if ($problems.Count -gt 0) { throw ("Fix .env first:`n  - " + ($problems -join "`n  - ")) }
$mysql = Get-MySqlContainer $Container $EnvFile $ComposeFile

$failures = @()
function Test-That([string]$what, [string[]]$found) {
	$found = @($found | Where-Object { $_ })
	if ($found.Count -eq 0) { Write-Output "  ok    $what"; return }
	Write-Output "  FAIL  $what"
	$found | Select-Object -First 10 | ForEach-Object { Write-Output "          $_" }
	$script:failures += $what
}

$allTables = @(Invoke-MySql $mysql "SELECT CONCAT(table_schema, '.', table_name) FROM information_schema.tables WHERE table_schema LIKE 'taskflow%';")
foreach ($service in $ServiceDatabases) {
	$db = $service.Database
	$user = $service.Account
	$others = @($ServiceDatabases | Where-Object { $_.Database -ne $db })
	Write-Output "$($service.Service) ($db)"

	$own = @($allTables | Where-Object { $_.StartsWith("$db.") } | ForEach-Object { $_.Substring($db.Length + 1) } | Sort-Object)
	$tables = $service.Tables + $service.NewTables
	$expected = @($tables + "flyway_schema_history" | Sort-Object)
	Test-That "holds exactly its own tables: $($tables -join ', ')" @(Compare-Object $expected $own | ForEach-Object {
			if ($_.SideIndicator -eq "=>") { "unexpected: $($_.InputObject)" } else { "missing: $($_.InputObject)" } })

	Test-That "has no foreign keys, views, triggers or procedures that reach outside it" @(Invoke-MySql $mysql @"
SELECT CONCAT('foreign key to ', referenced_table_schema, '.', referenced_table_name) FROM information_schema.key_column_usage
  WHERE table_schema = '$db' AND referenced_table_schema <> '$db'
UNION ALL SELECT CONCAT('view ', table_name) FROM information_schema.views WHERE table_schema = '$db'
UNION ALL SELECT CONCAT('trigger ', trigger_name) FROM information_schema.triggers WHERE trigger_schema = '$db'
UNION ALL SELECT CONCAT('routine ', routine_name) FROM information_schema.routines WHERE routine_schema = '$db';
"@)

	Test-That "account $user has rights on $db only" @(Invoke-MySql $mysql @"
SELECT CONCAT(privilege_type, ' on everything') FROM information_schema.user_privileges
  WHERE grantee LIKE '''$user''@%' AND privilege_type <> 'USAGE'
UNION ALL SELECT DISTINCT CONCAT(privilege_type, ' on ', table_schema) FROM information_schema.schema_privileges
  WHERE grantee LIKE '''$user''@%' AND table_schema <> '$db'
UNION ALL SELECT CONCAT(privilege_type, ' on ', table_schema, '.', table_name) FROM information_schema.table_privileges
  WHERE grantee LIKE '''$user''@%'
UNION ALL SELECT CONCAT('role ', from_user) FROM mysql.role_edges WHERE to_user = '$user';
"@)

	# Really try it, signed in as the service. The password travels on standard input, not on a command line.
	$foreign = @($allTables | Where-Object { -not $_.StartsWith("$db.") })
	$password = $envValues[$service.Password]
	if ($password -notmatch '^[A-Za-z0-9+/=._~-]+$') { throw "$($service.Password) contains characters provision-service-databases.ps1 does not allow." }
	$attempts = ($foreign | ForEach-Object { "SELECT COUNT(*) FROM $_;" }) -join "`n"
	$answers = @(Invoke-InMySqlContainer $mysql @"
export MYSQL_PWD='$password'
mysql -u$user --batch --skip-column-names -e "SELECT CONCAT('own ', COUNT(*) >= 0) FROM $db.$($service.Tables[0])" 2>&1
mysql -u$user --batch --skip-column-names --force 2>&1 <<'END_SQL' || true
$attempts
END_SQL
"@)
	$refusals = @($answers | Where-Object { $_ -match "^ERROR 1142 .* SELECT command denied to user '$user'@" })
	$unexpected = @($answers | Where-Object { $refusals -notcontains $_ -and $_ -ne "own 1" })
	if ($answers -notcontains "own 1") { $unexpected += "could not read its own table $($service.Tables[0])" }
	if ($refusals.Count -ne $foreign.Count) { $unexpected += "$($refusals.Count) of $($foreign.Count) attempts were refused" }
	Test-That "is refused when it reads any of the $($foreign.Count) other tables" $unexpected

	# MySQL records each different statement once, with the database the connection uses.
	# (A table name that several services use, such as outgoing_events, says nothing; reading another database needs its name.)
	$foreignNames = @($others.Database) + @("taskflow_db") + @(@($others.Tables) + @($others.NewTables) | Where-Object { $tables -notcontains $_ })
	$pattern = "``(" + ($foreignNames -join "|") + ")``"
	$recorded = Invoke-MySql $mysql "SELECT COUNT(*) FROM performance_schema.events_statements_summary_by_digest WHERE schema_name = '$db';"
	if ([int]$recorded -eq 0) {
		$none = "no statements recorded: the service has not run since MySQL started, or MySQL's performance schema is off"
		if ($Strict) { Test-That "MySQL has recorded the statements it ran" $none } else { Write-Output "  -     $none" }
		continue
	}
	Test-That "all $recorded different statements it has run use only its own tables" @(Invoke-MySql $mysql @"
SELECT LEFT(digest_text, 200) FROM performance_schema.events_statements_summary_by_digest
  WHERE schema_name = '$db' AND REGEXP_LIKE(digest_text, '$pattern', 'i');
"@)
	# MySQL cuts long statements short without marking them. The limit counts its internal form, which is at most about a third
	# longer than the text, so everything above half the limit is treated as possibly cut.
	$cut = Invoke-MySql $mysql @"
SELECT COUNT(*) FROM performance_schema.events_statements_summary_by_digest
  WHERE schema_name = '$db' AND LENGTH(digest_text) > LEAST(@@max_digest_length, @@performance_schema_max_digest_length) / 2;
"@
	if ([int]$cut -gt 0) {
		$note = "MySQL may have cut $cut long statements short, so their ends were not checked"
		if ($Strict) { Test-That "MySQL has recorded the statements completely" $note } else { Write-Output "  -     $note" }
	}
}

$lost = Invoke-MySql $mysql "SELECT variable_value FROM performance_schema.global_status WHERE variable_name = 'Performance_schema_digest_lost';"
if ([long]$lost -gt 0) {
	$note = "MySQL ran out of room and did not record $lost statements"
	if ($Strict) { Test-That "MySQL has recorded every statement" $note } else { Write-Output "  -     $note" }
}

if ($failures.Count -gt 0) { throw "$($failures.Count) checks failed." }
Write-Output "Every service uses its own database only."
