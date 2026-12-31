# Helpers shared by the scripts in this folder. Not meant to be run on its own.

$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path

# The services, in the order they are listed everywhere: database, account and .env password of each, the tables it took over
# from the single application (with the migrations that created them there), and the tables it has added since.
$ServiceDatabases = @(
	[pscustomobject]@{ Service = "auth-service"; Database = "taskflow_auth"; Account = "taskflow_auth_app"
		Password = "AUTH_DB_PASSWORD"; Tables = @("users", "refresh_tokens"); Migrations = @("1", "2", "6")
		NewTables = @("two_factor_codes", "password_reset_tokens", "login_activity", "outgoing_events") }
	[pscustomobject]@{ Service = "project-service"; Database = "taskflow_project"; Account = "taskflow_project_app"
		Password = "PROJECT_DB_PASSWORD"; Tables = @("projects", "project_members"); Migrations = @("3")
		NewTables = @("project_attachments", "outgoing_events") }
	[pscustomobject]@{ Service = "task-service"; Database = "taskflow_task"; Account = "taskflow_task_app"
		Password = "TASK_DB_PASSWORD"; Tables = @("tasks", "task_comments", "task_history"); Migrations = @("4")
		NewTables = @("task_dependencies", "task_locks", "recurring_tasks", "task_time_entries", "task_comment_versions"
			"task_comment_mentions", "task_attachments", "outgoing_events") }
	[pscustomobject]@{ Service = "notification-service"; Database = "taskflow_notification"; Account = "taskflow_notification_app"
		Password = "NOTIFICATION_DB_PASSWORD"; Tables = @("notifications", "notification_mutes"); Migrations = @("5", "7")
		NewTables = @("audit_logs", "email_log") }
)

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

# Problems with required .env values, by name only; the values are never printed.
function Get-EnvProblems([hashtable]$values, [string[]]$names) {
	foreach ($name in $names) {
		$value = $values[$name]
		if ([string]::IsNullOrEmpty($value)) { "$name is missing" }
		elseif ($value -like "change-me*" -or $value -like "replace-with*") { "$name still has the placeholder value" }
	}
}

# The container that runs MySQL: the one given, or the "mysql" service of docker-compose.yml.
function Get-MySqlContainer([string]$container, [string]$envFile, [string]$composeFile) {
	if ($container) { return $container }
	$id = docker compose --env-file $envFile -f $composeFile ps --status running -q mysql
	if (-not $id) {
		throw "The MySQL container is not running. Start it with: docker compose --env-file .env -f infrastructure/docker-compose.yml up -d mysql"
	}
	return $id
}

# Runs a shell script inside the MySQL container. MYSQL_PWD comes from the container's own environment, so no
# password appears on this machine's command line or in the output.
function Invoke-InMySqlContainer([string]$container, [string]$script) {
	# The closing comment swallows the line ending PowerShell adds.
	$text = "set -euo pipefail`nexport MYSQL_PWD=`"`$MYSQL_ROOT_PASSWORD`"`n" + ($script -replace "`r", "") + "`n#"
	$output = $text | docker exec -i $container bash -s
	if ($LASTEXITCODE -ne 0) { throw "MySQL reported an error (exit code $LASTEXITCODE); see the message above." }
	return $output
}

# Runs SQL as root and returns the result rows, columns separated by tabs. The SQL must not contain a line "END_SQL".
function Invoke-MySql([string]$container, [string]$sql) {
	return Invoke-InMySqlContainer $container ("mysql -uroot --batch --skip-column-names <<'END_SQL'`n" + $sql + "`nEND_SQL")
}
