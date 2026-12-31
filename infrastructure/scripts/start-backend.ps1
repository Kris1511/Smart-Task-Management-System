<#
.SYNOPSIS
  Starts the gateway and the four services in the background for local development (dev profile).

.DESCRIPTION
  Checks .env, Java, MySQL and the ports first, builds the services if they have not been built yet, then waits until
  each one reports healthy. Logs and process IDs go to the git-ignored .run folder. Stop with stop-backend.ps1.

  Each process gets a small fixed memory limit; all five together need roughly 1.5 GB.

.EXAMPLE
  # From the repository root, with the MySQL container running:
  powershell -ExecutionPolicy Bypass -File infrastructure\scripts\start-backend.ps1

.EXAMPLE
  # After changing backend code (skips the tests; run them with .\mvnw.cmd -T 2 clean verify in backend):
  powershell -ExecutionPolicy Bypass -File infrastructure\scripts\start-backend.ps1 -Build
#>
param(
	# Rebuild the services even if they have been built before.
	[switch]$Build,
	# Start with empty databases although taskflow_db holds data that has not been copied.
	[switch]$WithoutOldData,
	# Use this MySQL container instead of the compose service (used for testing).
	[string]$Container = "",
	# The folder that holds the .env to use; logs and process IDs go to its .run folder. Another folder than the
	# repository root runs a second, separate copy beside the normal one (see run-e2e.ps1).
	[string]$InstanceDir = ""
)

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "lib.ps1")

$instance = if ($InstanceDir) { (Resolve-Path $InstanceDir).Path } else { $RepoRoot }
$envFile = Join-Path $instance ".env"
$runDir = Join-Path $instance ".run"
$stateFile = Join-Path $runDir "backend.json"
$processes = @(
	[pscustomobject]@{ Name = "auth-service"; PortName = "AUTH_SERVICE_PORT"; Port = 8081; Memory = "192m" }
	[pscustomobject]@{ Name = "project-service"; PortName = "PROJECT_SERVICE_PORT"; Port = 8082; Memory = "192m" }
	[pscustomobject]@{ Name = "task-service"; PortName = "TASK_SERVICE_PORT"; Port = 8083; Memory = "192m" }
	[pscustomobject]@{ Name = "notification-service"; PortName = "NOTIFICATION_SERVICE_PORT"; Port = 8084; Memory = "192m" }
	[pscustomobject]@{ Name = "api-gateway"; PortName = "GATEWAY_PORT"; Port = 8080; Memory = "128m" }
)

# ---- Checks ----

if (Test-Path $stateFile) { throw "The backend was already started (see $stateFile). Stop it first with stop-backend.ps1." }

$envValues = Read-EnvFile $envFile
$problems = @(Get-EnvProblems $envValues (@("JWT_SECRET", "INTERNAL_TOKEN_SECRET") + $ServiceDatabases.Password))
if ($problems.Count -gt 0) { throw ("Fix .env first:`n  - " + ($problems -join "`n  - ")) }

# "java" on the PATH can be a launcher that starts the real one as a second process, which would survive when the first is
# stopped. So ask it where the real one is. (cmd merges the two output streams; PowerShell 5.1 would treat stderr as an error.)
if (-not (Get-Command java -ErrorAction SilentlyContinue)) { throw "Java was not found. Install Java 17 or newer and open a new terminal." }
$javaSettings = (cmd /c "java -XshowSettings:properties -version 2>&1") -join "`n"
$java = if ($javaSettings -match "java\.home = (.+)") { Join-Path $Matches[1].Trim() "bin\java.exe" }
if (-not $java -or -not (Test-Path $java)) { throw "Could not find the Java installation behind the java command." }
if ($javaSettings -notmatch "java\.specification\.version = (\d+)" -or [int]$Matches[1] -lt 17) { throw "Java 17 or newer is needed; the java command is an older version." }

foreach ($process in $processes) {
	if ($envValues[$process.PortName]) { $process.Port = [int]$envValues[$process.PortName] }
}
$busy = @(Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue | Where-Object { $processes.Port -contains $_.LocalPort } |
	Select-Object -ExpandProperty LocalPort -Unique | Sort-Object)
if ($busy.Count -gt 0) { throw "Port $($busy -join ', ') is already in use, perhaps by an earlier version of TaskFlow. Stop that program first." }

$mysql = Get-MySqlContainer $Container $envFile (Join-Path $RepoRoot "infrastructure\docker-compose.yml")
$tables = @(Invoke-MySql $mysql "SELECT CONCAT(table_schema, '.', table_name) FROM information_schema.tables WHERE table_schema LIKE 'taskflow%';")
$source = if ($envValues["MYSQL_DATABASE"]) { $envValues["MYSQL_DATABASE"] } else { "taskflow_db" }
if (-not $WithoutOldData -and $source -match '^[A-Za-z0-9_]+$' -and $tables -contains "$source.users" -and $tables -notcontains "taskflow_auth.users") {
	if ([long](Invoke-MySql $mysql "SELECT COUNT(*) FROM $source.users;") -gt 0) {
		throw "$source holds data that has not been copied to the service databases yet. Run copy-data-to-service-databases.ps1 first, or pass -WithoutOldData to start empty."
	}
}

# TaskFlow also works without Redis, so a missing one is no reason not to start.
$redisHost = if ($envValues["REDIS_HOST"]) { $envValues["REDIS_HOST"] } else { "localhost" }
$redisPort = if ($envValues["REDIS_PORT"]) { [int]$envValues["REDIS_PORT"] } else { 6379 }
$probe = New-Object Net.Sockets.TcpClient
try { $redisFound = $probe.ConnectAsync($redisHost, $redisPort).Wait(2000) } catch { $redisFound = $false } finally { $probe.Dispose() }
if (-not $redisFound) {
	Write-Output "Redis is not running, so TaskFlow works without its cache: correct, only slower. To start it:"
	Write-Output "  docker compose --env-file .env -f infrastructure/docker-compose.yml up -d redis"
}

# ---- Build ----

$backend = Join-Path $RepoRoot "backend"
function Get-Jar([string]$name) { Join-Path $backend "$name\target\$name-0.1.0-SNAPSHOT.jar" }
if ($Build -or @($processes | Where-Object { -not (Test-Path (Get-Jar $_.Name)) }).Count -gt 0) {
	Write-Output "Building the services (a few minutes the first time) ..."
	Push-Location $backend
	try { & .\mvnw.cmd -B -q -DskipTests package } finally { Pop-Location }
	if ($LASTEXITCODE -ne 0) { throw "The build failed; see the messages above." }
}
else { Write-Output "Using the existing build. After changing backend code, start with -Build." }

# ---- Start ----

[void](New-Item -ItemType Directory -Force (Join-Path $runDir "logs"))
$started = @()
try {
	foreach ($process in $processes) {
		$log = Join-Path $runDir "logs\$($process.Name)"
		# The dev profile reads ..\..\.env, so the working folder decides which .env is used. In the repository it is the
		# module's own folder.
		$workDir = Join-Path $instance "backend\$($process.Name)"
		[void](New-Item -ItemType Directory -Force $workDir)
		$running = Start-Process $java -PassThru -WindowStyle Hidden -WorkingDirectory $workDir `
			-RedirectStandardOutput "$log.log" -RedirectStandardError "$log.err.log" -ArgumentList @(
				"-Xmx$($process.Memory)", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1",
				"-jar", "`"$(Get-Jar $process.Name)`"", "--spring.profiles.active=dev")
		$started += [pscustomobject]@{ Name = $process.Name; Port = $process.Port; Id = $running.Id
			StartTime = $running.StartTime.ToUniversalTime().ToString("o"); Process = $running }
		ConvertTo-Json @($started | Select-Object Name, Port, Id, StartTime) | Out-File -Encoding utf8 $stateFile
	}
	$deadline = (Get-Date).AddMinutes(5)
	foreach ($service in $started) {
		while ($true) {
			if ($service.Process.HasExited) { throw "$($service.Name) stopped while starting." }
			try {
				$health = Invoke-WebRequest -UseBasicParsing -TimeoutSec 3 "http://127.0.0.1:$($service.Port)/actuator/health"
				if ($health.StatusCode -eq 200) { break }
			}
			catch { Start-Sleep -Milliseconds 500 }
			if ((Get-Date) -gt $deadline) { throw "$($service.Name) did not become healthy within 5 minutes." }
		}
		Write-Output ("  {0,-22} ready on port {1}" -f $service.Name, $service.Port)
	}
}
catch {
	$failure = $_.Exception.Message
	Write-Output "Could not start: $failure Stopping everything that was started."
	foreach ($service in $started) {
		if ($failure.StartsWith($service.Name)) {
			Write-Output "Last lines of its log:"
			Get-Content "$runDir\logs\$($service.Name).log" -Tail 15 | ForEach-Object { "    $_" }
		}
		if (-not $service.Process.HasExited) { $service.Process.Kill() }
	}
	Remove-Item $stateFile -ErrorAction SilentlyContinue
	throw
}

$gateway = ($processes | Where-Object { $_.Name -eq "api-gateway" }).Port
Write-Output "The backend is running: http://localhost:$gateway/api. Logs: $runDir\logs"
if ($instance -eq $RepoRoot) { Write-Output "Web app: run 'npm run dev' in the frontend folder, then open http://localhost:5173" }
