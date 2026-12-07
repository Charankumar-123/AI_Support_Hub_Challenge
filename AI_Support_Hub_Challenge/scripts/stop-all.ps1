param(
    [switch]$Silent,
    [switch]$KeepTabsOpen
)

$ProjectRoot = Split-Path -Parent $PSScriptRoot
$LogDir = Join-Path $ProjectRoot "logs"
$PidFile = Join-Path $LogDir "running-pids.txt"
$RuntimeJarDir = Join-Path $LogDir "runtime-jars"

$StoppedPids = New-Object System.Collections.Generic.HashSet[int]

# Strictly allow stopping ONLY our Java, Node, or tab PowerShell processes — NEVER IDEs or system tools
$AllowedProcessNames = @("java", "javaw", "node", "powershell", "pwsh")

function Stop-ProcessSafely {
    param(
        [int]$TargetPid,
        [string]$Label
    )
    if ($TargetPid -le 0 -or $TargetPid -eq $PID -or $StoppedPids.Contains($TargetPid)) {
        return
    }
    try {
        $proc = Get-Process -Id $TargetPid -ErrorAction SilentlyContinue
        if ($proc) {
            $procNameLower = $proc.ProcessName.ToLower()
            if ($AllowedProcessNames -notcontains $procNameLower) {
                return
            }
            Stop-Process -Id $TargetPid -Force -ErrorAction SilentlyContinue
            [void]$StoppedPids.Add($TargetPid)
            if (-not $Silent) {
                Write-Host (" -> Stopped {0} (PID: {1}, Name: {2})" -f $Label, $TargetPid, $proc.ProcessName) -ForegroundColor Yellow
            }
        }
    } catch {
    }
}

if (-not $Silent) {
    Write-Host "=================================================================" -ForegroundColor Yellow
    Write-Host " Stopping All E-Desk Microservices, Frontend & Service Tabs..." -ForegroundColor Yellow
    Write-Host "=================================================================" -ForegroundColor Yellow
}

# 1. Stop any PIDs recorded in logs\running-pids.txt
if (Test-Path $PidFile) {
    $entries = Get-Content $PidFile -ErrorAction SilentlyContinue
    foreach ($entry in $entries) {
        if (-not [string]::IsNullOrWhiteSpace($entry)) {
            $parts = $entry.Split("|")
            $parsedPid = 0
            if ([int]::TryParse($parts[0], [ref]$parsedPid)) {
                $svcName = if ($parts.Count -gt 1) { $parts[1] } else { "Recorded Process" }
                if ($KeepTabsOpen -and $svcName -like "tab-*") {
                    continue
                }
                Stop-ProcessSafely -TargetPid $parsedPid -Label $svcName
            }
        }
    }
    Remove-Item $PidFile -Force -ErrorAction SilentlyContinue
}

# 2. Stop Java/Node processes listening on E-Desk service ports (HTTP, gRPC, Eureka, Vite)
$ServicePorts = @(8761, 8080, 8081, 8082, 9082, 8083, 9083, 8084, 5173)
foreach ($port in $ServicePorts) {
    try {
        $conns = Get-NetTCPConnection -LocalPort $port -ErrorAction SilentlyContinue
        foreach ($conn in $conns) {
            if ($conn.OwningProcess -gt 4) {
                Stop-ProcessSafely -TargetPid $conn.OwningProcess -Label "Port :$port Listener"
            }
        }
    } catch {
    }
}

# 3. Stop only java.exe running our microservice JARs or powershell.exe running run-service-tab.ps1 / watch-logs.ps1
try {
    $wmiProcs = Get-CimInstance Win32_Process -ErrorAction SilentlyContinue | Where-Object {
        $_.ProcessId -ne $PID -and $_.CommandLine -and (
            ($_.Name -match "^java(w)?\.exe$" -and (
                $_.CommandLine -match "discovery-service" -or
                $_.CommandLine -match "api-gateway-service" -or
                $_.CommandLine -match "core-platform-service" -or
                $_.CommandLine -match "ai-rag-policy-service" -or
                $_.CommandLine -match "integration-tunnel-service" -or
                $_.CommandLine -match "voice-streaming-service" -or
                $_.CommandLine -match "runtime-jars"
            )) -or
            ($_.Name -match "^(powershell|pwsh)\.exe$" -and (
                $_.CommandLine -match "run-service-tab\.ps1" -or
                $_.CommandLine -match "watch-logs\.ps1"
            ))
        )
    }

    foreach ($wp in $wmiProcs) {
        if ($KeepTabsOpen -and $wp.Name -match "powershell|pwsh") {
            continue
        }
        Stop-ProcessSafely -TargetPid ([int]$wp.ProcessId) -Label "Service Process ($($wp.Name))"
    }
} catch {
}

# 4. Clean up temporary runtime JAR copies
if (Test-Path $RuntimeJarDir) {
    Start-Sleep -Milliseconds 300
    Remove-Item (Join-Path $RuntimeJarDir "*.jar") -Force -ErrorAction SilentlyContinue
}

if (-not $Silent) {
    if ($StoppedPids.Count -eq 0) {
        Write-Host "No running E-Desk services were found." -ForegroundColor Gray
    } else {
        Write-Host ("Successfully stopped {0} E-Desk process(es)." -f $StoppedPids.Count) -ForegroundColor Green
    }
}
