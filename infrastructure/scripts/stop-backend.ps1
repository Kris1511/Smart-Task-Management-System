<#
.SYNOPSIS
  Stops the gateway and services that start-backend.ps1 started, and nothing else.

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File infrastructure\scripts\stop-backend.ps1
#>
param(
	# The same folder that was given to start-backend.ps1, if any.
	[string]$InstanceDir = ""
)

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "lib.ps1")

$stateFile = Join-Path $(if ($InstanceDir) { $InstanceDir } else { $RepoRoot }) ".run\backend.json"
if (-not (Test-Path $stateFile)) { Write-Output "Nothing to stop: start-backend.ps1 has not started anything."; return }

# Assigned first: in Windows PowerShell, ConvertFrom-Json hands an array on as one object.
$services = Get-Content -Raw $stateFile | ConvertFrom-Json
foreach ($service in $services) {
	$process = Get-Process -Id $service.Id -ErrorAction SilentlyContinue
	# Windows reuses process IDs, so the start time must match too.
	$startTime = if ($service.StartTime -is [datetime]) { $service.StartTime } else { [datetime]::Parse($service.StartTime, $null, "RoundtripKind") }
	if ($process -and $process.StartTime.ToUniversalTime() -eq $startTime.ToUniversalTime()) {
		Stop-Process -Id $service.Id -Force
		$process.WaitForExit()
		if (Get-NetTCPConnection -State Listen -LocalPort $service.Port -ErrorAction SilentlyContinue) {
			Write-Warning "$($service.Name) was stopped, but something else still listens on port $($service.Port)."
		}
		else { Write-Output "  $($service.Name) stopped" }
	}
	else { Write-Output "  $($service.Name) was not running any more" }
}
Remove-Item $stateFile
