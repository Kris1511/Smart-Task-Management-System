<#
.SYNOPSIS
  Runs the end-to-end tests: a real browser against the web app, the gateway, the four services, MySQL and Redis.

.DESCRIPTION
  Starts a complete, separate TaskFlow with an empty temporary database and passwords made up for this run, on ports of
  its own. It can run while the normal development version is running, and never touches its data. In order:
    1. MySQL, Redis and a mailbox in temporary containers, the four databases and accounts, the five backend processes, the
       built web app
    2. the browser tests in frontend\e2e (needs Google Chrome); the last one after Redis has been stopped
    3. check-database-isolation.ps1: no service used another service's database
    4. the service logs: no errors, no passwords or keys, and the cache was in use until Redis was stopped
  Everything it started is stopped and removed afterwards, also after a failure or Ctrl+C. After a failure the logs are
  kept in .run\e2e-logs, and Playwright's screenshots and traces in frontend\test-results.

  Needs Docker, "npm install" in the frontend folder, and roughly 2.5 GB of free memory.

.EXAMPLE
  # From the repository root. Add -Build after changing backend code:
  powershell -ExecutionPolicy Bypass -File infrastructure\scripts\run-e2e.ps1
#>
param(
	# Rebuild the services first, even if they have been built before.
	[switch]$Build,
	# Only remove what an interrupted run left behind.
	[switch]$CleanUp
)

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "lib.ps1")

$frontend = Join-Path $RepoRoot "frontend"
$instance = Join-Path $RepoRoot ".run\e2e"
$keptLogs = Join-Path $RepoRoot ".run\e2e-logs"
$container = "taskflow-e2e-mysql"
$redis = "taskflow-e2e-redis"
$mailbox = "taskflow-e2e-mailbox"
$ports = [ordered]@{ MYSQL_PORT = 13307; REDIS_PORT = 16379; GATEWAY_PORT = 18080; AUTH_SERVICE_PORT = 18081; PROJECT_SERVICE_PORT = 18082
	TASK_SERVICE_PORT = 18083; NOTIFICATION_SERVICE_PORT = 18084; MAIL_PORT = 11025; WEB = 15173; MAILBOX = 18025 }
$webUrl = "http://127.0.0.1:$($ports.WEB)"
$script:web = $null

function Remove-Everything {
	if ($script:web -and -not $script:web.HasExited) { $script:web.Kill(); $script:web.WaitForExit() }
	if (Test-Path (Join-Path $instance ".run\backend.json")) { & (Join-Path $PSScriptRoot "stop-backend.ps1") -InstanceDir $instance | Out-Null }
	foreach ($name in $container, $redis, $mailbox) { if (docker ps -aq --filter "name=^$name`$") { docker rm -f -v $name | Out-Null } }
	if (Test-Path $instance) { Remove-Item -Recurse -Force $instance }
}

if ($CleanUp) { Remove-Everything; Write-Output "Cleaned up."; return }

# ---- Checks ----

if (-not (Test-Path (Join-Path $frontend "node_modules\@playwright\test\cli.js"))) { throw "Run 'npm install' in the frontend folder first." }
if ((Test-Path $instance) -or (docker ps -aq --filter "name=^taskflow-e2e-")) {
	throw "Another run is still going, or an earlier one was interrupted. If none is running, clean up with: run-e2e.ps1 -CleanUp"
}
if ($LASTEXITCODE -ne 0) { throw "Docker is not running. Start Docker Desktop first." }
$busy = @(Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue | Where-Object { $ports.Values -contains $_.LocalPort } |
	Select-Object -ExpandProperty LocalPort -Unique | Sort-Object)
if ($busy.Count -gt 0) { throw "Port $($busy -join ', ') is in use by another program." }

# ---- Settings that exist only for this run ----

function New-Secret([int]$bytes) {
	$random = New-Object byte[] $bytes
	$generator = [Security.Cryptography.RandomNumberGenerator]::Create()
	try { $generator.GetBytes($random) } finally { $generator.Dispose() }
	return [Convert]::ToBase64String($random)
}
$secrets = [ordered]@{ MYSQL_ROOT_PASSWORD = New-Secret 24; JWT_SECRET = New-Secret 48; INTERNAL_TOKEN_SECRET = New-Secret 48
	REDIS_PASSWORD = New-Secret 24
	BOOTSTRAP_ADMIN_PASSWORD = "E2e1-" + (New-Secret 15) }
foreach ($service in $ServiceDatabases) { $secrets[$service.Password] = New-Secret 24 }
$settings = [ordered]@{ MYSQL_HOST = "127.0.0.1"; REDIS_HOST = "127.0.0.1"; CORS_ALLOWED_ORIGINS = $webUrl; BOOTSTRAP_ADMIN_EMAIL = "admin@e2e.test"
	BOOTSTRAP_ADMIN_NAME = "Administrator"; MAIL_HOST = "127.0.0.1"; MAIL_SECURITY = "none"; MAIL_FROM = "TaskFlow <taskflow@e2e.test>"
	APP_URL = $webUrl }
# Emails wait a while, so that several become one, and are skipped if the person has seen the news in the meantime.
$settings["taskflow.mail.delay"] = "2s"
$settings["taskflow.mail.interval"] = "2s"
# On a busy computer a single answer from Redis can take longer than the usual 0.5 s, and the service would go on without it.
# That limit has a test of its own (ProjectCacheTest); here every loss of Redis should be a real one.
$settings["spring.data.redis.timeout"] = "10s"
foreach ($name in $ports.Keys) { if ($name -notin "WEB", "MAILBOX") { $settings[$name] = $ports[$name] } }
foreach ($name in "AUTH_SERVICE", "PROJECT_SERVICE", "TASK_SERVICE", "NOTIFICATION_SERVICE") {
	$settings["${name}_URL"] = "http://127.0.0.1:$($ports["${name}_PORT"])"
}

$testVariables = @{ API_PROXY_TARGET = "http://127.0.0.1:$($ports.GATEWAY_PORT)"; E2E_BASE_URL = $webUrl
	E2E_ADMIN_EMAIL = $settings.BOOTSTRAP_ADMIN_EMAIL; E2E_ADMIN_PASSWORD = $secrets.BOOTSTRAP_ADMIN_PASSWORD
	E2E_MAILBOX_URL = "http://127.0.0.1:$($ports.MAILBOX)" }
$clock = [Diagnostics.Stopwatch]::StartNew()
function Write-Step([string]$text) { Write-Output ("[{0,3:n0} s] {1}" -f $clock.Elapsed.TotalSeconds, $text) }
$succeeded = $false

try {
	[void](New-Item -ItemType Directory -Force $instance)
	$envFile = Join-Path $instance ".env"
	$mysqlEnvFile = Join-Path $instance "mysql.env"
	$redisEnvFile = Join-Path $instance "redis.env"
	$lines = @($settings.Keys | ForEach-Object { "$_=$($settings[$_])" }) + @($secrets.Keys | ForEach-Object { "$_=$($secrets[$_])" })
	[IO.File]::WriteAllLines($envFile, [string[]]$lines)
	[IO.File]::WriteAllLines($mysqlEnvFile, [string[]]@("MYSQL_ROOT_PASSWORD=$($secrets.MYSQL_ROOT_PASSWORD)"))
	[IO.File]::WriteAllLines($redisEnvFile, [string[]]@("REDIS_PASSWORD=$($secrets.REDIS_PASSWORD)"))

	# ---- 1. Start ----

	Write-Step "Starting a temporary MySQL, Redis and mailbox and building the web app"
	# Same image and settings as in docker-compose.yml. PowerShell 5.1 passes on a quote only if it is written as \".
	docker run -d --name $redis -p "127.0.0.1:$($ports.REDIS_PORT):6379" --user redis --tmpfs /data --env-file $redisEnvFile `
		redis:8.12.2-alpine sh -c 'exec redis-server --save \"\" --appendonly no --maxmemory 64mb --maxmemory-policy volatile-ttl --requirepass \"$REDIS_PASSWORD\"' | Out-Null
	if ($LASTEXITCODE -ne 0) { throw "Could not start the Redis container; see the message above." }
	docker run -d --name $mailbox -p "127.0.0.1:$($ports.MAIL_PORT):1025" -p "127.0.0.1:$($ports.MAILBOX):8025" --user 65534:65534 `
		axllent/mailpit:v1.35.1 | Out-Null
	if ($LASTEXITCODE -ne 0) { throw "Could not start the mailbox container; see the message above." }
	# The longer digest length lets check-database-isolation.ps1 see long statements completely (the longest, a query of the
	# Java driver, has nearly 6,000 characters); the two size limits keep the memory this takes small.
	# This database need not survive a crash, so it does not wait for the disk on every save: in Docker Desktop that can take
	# seconds, longer than the tests wait.
	docker run -d --name $container -p "127.0.0.1:$($ports.MYSQL_PORT):3306" --env-file $mysqlEnvFile mysql:8.4.13 `
		--innodb-flush-log-at-trx-commit=2 --skip-log-bin `
		--innodb-buffer-pool-size=64M --max-digest-length=16384 --performance-schema-max-digest-length=16384 `
		--performance-schema-digests-size=2000 --performance-schema-events-statements-history-long-size=100 | Out-Null
	if ($LASTEXITCODE -ne 0) { throw "Could not start the MySQL container; see the message above." }

	Push-Location $frontend
	try { node node_modules\vite\bin\vite.js build --logLevel warn --outDir (Join-Path $instance "web") --emptyOutDir } finally { Pop-Location }
	if ($LASTEXITCODE -ne 0) { throw "The web app could not be built; see the messages above." }

	$deadline = (Get-Date).AddMinutes(2)
	while ($true) {
		# Over TCP: while MySQL prepares its first start it answers on the local socket only.
		$answer = Invoke-InMySqlContainer $container 'mysql -h127.0.0.1 -uroot --skip-column-names -e "SELECT 1" 2>/dev/null || true'
		if ($answer -eq "1") { break }
		if ((Get-Date) -gt $deadline) { throw "MySQL did not start within 2 minutes." }
		Start-Sleep -Milliseconds 500
	}
	& (Join-Path $PSScriptRoot "provision-service-databases.ps1") -EnvFile $envFile -Container $container | Out-Null

	Write-Step "Starting the gateway and the four services"
	& (Join-Path $PSScriptRoot "start-backend.ps1") -InstanceDir $instance -Container $container -Build:$Build

	foreach ($name in $testVariables.Keys) { Set-Item "env:$name" $testVariables[$name] }
	# A mode of its own: Vite refuses a second preview of the same project and mode, and the normal one may be running.
	$script:web = Start-Process (Get-Command node).Source -PassThru -WindowStyle Hidden -WorkingDirectory $frontend `
		-RedirectStandardOutput (Join-Path $instance ".run\logs\web.log") -RedirectStandardError (Join-Path $instance ".run\logs\web.err.log") `
		-ArgumentList @("node_modules\vite\bin\vite.js", "preview", "--outDir", "`"$(Join-Path $instance "web")`"",
			"--mode", "e2e", "--host", "127.0.0.1", "--port", $ports.WEB, "--strictPort")
	$deadline = (Get-Date).AddSeconds(30)
	while ($true) {
		try { if ((Invoke-WebRequest -UseBasicParsing -TimeoutSec 3 $webUrl).StatusCode -eq 200) { break } } catch { Start-Sleep -Milliseconds 300 }
		if ($script:web.HasExited -or (Get-Date) -gt $deadline) { throw "The web app did not start; see web.err.log." }
	}

	# The first use of each part after a start loads its classes and opens its connections. On a busy laptop that took over
	# 20 seconds, longer than the web app waits. The tests are about what TaskFlow does, not about its first seconds.
	Write-Step "Making the first request to every part"
	$login = @{ email = $settings.BOOTSTRAP_ADMIN_EMAIL; password = $secrets.BOOTSTRAP_ADMIN_PASSWORD } | ConvertTo-Json
	$deadline = (Get-Date).AddMinutes(3)
	$token = $null
	foreach ($path in "auth/login", "projects", "tasks", "dashboard/summary", "dashboard/insights", "team", "analytics", "reports/projects", "notifications") {
		while ($true) {
			try {
				if ($path -eq "auth/login") {
					$token = (Invoke-RestMethod -Method Post -Uri "$webUrl/api/$path" -Body $login -ContentType "application/json" -TimeoutSec 60).accessToken
				}
				else { [void](Invoke-RestMethod -Uri "$webUrl/api/$path" -Headers @{ Authorization = "Bearer $token" } -TimeoutSec 60) }
				break
			}
			catch { if ((Get-Date) -gt $deadline) { throw "/api/$path did not answer within 3 minutes: $($_.Exception.Message)" }; Start-Sleep -Seconds 1 }
		}
	}

	# ---- 2. Browser tests ----

	Write-Step "Running the browser tests"
	Push-Location $frontend
	try {
		# One after the other: the first one counts on an empty system.
		foreach ($spec in "workflow.spec.ts", "task-features.spec.ts", "collaboration.spec.ts", "reports.spec.ts", "account-security.spec.ts", "operations.spec.ts") {
			node node_modules\@playwright\test\cli.js test $spec
			if ($LASTEXITCODE -ne 0) { throw "Browser tests failed; see above, and frontend\test-results for screenshots and traces." }
		}
	}
	finally { Pop-Location }
	$cacheLost = "Redis is not available"
	if (@(Get-ChildItem (Join-Path $instance ".run\logs") -Filter *.log | Select-String -SimpleMatch -List $cacheLost).Count -gt 0) {
		throw "A service could not use Redis during the tests; see its log."
	}
	if (@(Select-String -Path (Join-Path $instance ".run\logs\task-service.log") -SimpleMatch "Cache hit: dashboard:user:").Count -eq 0) {
		throw "No dashboard was ever answered from the cache."
	}

	Write-Step "Running the last browser test without Redis"
	docker stop -t 1 $redis | Out-Null
	Push-Location $frontend
	try { node node_modules\@playwright\test\cli.js test without-redis.spec.ts } finally { Pop-Location }
	if ($LASTEXITCODE -ne 0) { throw "TaskFlow does not work without Redis; see above, and frontend\test-results for screenshots and traces." }
	if (@(Select-String -Path (Join-Path $instance ".run\logs\task-service.log") -SimpleMatch $cacheLost, "Cannot reconnect").Count -ne 1) {
		throw "Losing Redis should be logged exactly once."
	}

	# ---- 3. Databases ----

	Write-Step "Checking that no service used another service's database"
	& (Join-Path $PSScriptRoot "check-database-isolation.ps1") -EnvFile $envFile -Container $container -Strict

	# ---- 4. Logs ----

	Write-Step "Checking the logs"
	$logs = @(Get-ChildItem (Join-Path $instance ".run\logs") -Filter *.log)
	$errors = @($logs | Select-String -CaseSensitive -Pattern '\bERROR\b', '^Exception in thread')
	if ($errors.Count -gt 0) {
		$errors | Select-Object -First 10 | ForEach-Object { Write-Output "  $($_.Filename): $($_.Line)" }
		throw "The services logged $($errors.Count) errors."
	}
	foreach ($name in $secrets.Keys) {
		# Not -Quiet: with several files that returns one True or False per file, and such a list always counts as true.
		$found = @($logs | Select-String -SimpleMatch -List -Pattern $secrets[$name])
		if ($found.Count -gt 0) { throw "The value of $name appears in $($found[0].Filename)." }
	}
	if (@($logs | Select-String -SimpleMatch -List "token=").Count -gt 0) { throw "A link for a new password appears in the logs." }
	Write-Output "  ok    no errors, none of the $($secrets.Count) passwords and keys, and no link for a new password"
	$succeeded = $true
}
finally {
	if (-not $succeeded -and (Test-Path (Join-Path $instance ".run\logs"))) {
		if (Test-Path $keptLogs) { Remove-Item -Recurse -Force $keptLogs }
		Copy-Item -Recurse (Join-Path $instance ".run\logs") $keptLogs
	}
	foreach ($name in $testVariables.Keys) { Remove-Item "env:$name" -ErrorAction SilentlyContinue }
	Remove-Everything
	if (-not $succeeded) { Write-Output "FAILED. The temporary system was removed; its logs are in $keptLogs" }
}
Write-Step "All end-to-end checks passed; the temporary system was removed."
