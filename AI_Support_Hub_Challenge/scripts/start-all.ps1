param(
    [string]$PostgresHost = $(if ($env:POSTGRES_HOST) { $env:POSTGRES_HOST } else { "localhost" }),
    [string]$PostgresPort = $(if ($env:POSTGRES_PORT) { $env:POSTGRES_PORT } else { "5432" }),
    [string]$PostgresUser = $(if ($env:POSTGRES_USER) { $env:POSTGRES_USER } else { "postgres" }),
    [string]$PostgresPassword = $(if ($env:POSTGRES_PASSWORD) { $env:POSTGRES_PASSWORD } else { "Eoxys@110" }),
    [switch]$Rebuild
)

$ErrorActionPreference = "Stop"
$ProjectRoot = Split-Path -Parent $PSScriptRoot
Set-Location $ProjectRoot

if (-not $env:JAVA_HOME -or $env:JAVA_HOME -like "*\bin*") {
    if (Test-Path "C:\Program Files\Java\jdk-21") {
        $env:JAVA_HOME = "C:\Program Files\Java\jdk-21"
    }
}

$env:POSTGRES_HOST = $PostgresHost
$env:POSTGRES_PORT = $PostgresPort
$env:POSTGRES_USER = $PostgresUser
$env:POSTGRES_PASSWORD = $PostgresPassword

$LogDir = Join-Path $ProjectRoot "logs"
if (-not (Test-Path $LogDir)) {
    New-Item -ItemType Directory -Path $LogDir | Out-Null
}

# Stop any previously running E-Desk services before starting fresh
& (Join-Path $PSScriptRoot "stop-all.ps1") -Silent

# 1. Build Executable JARs if missing or -Rebuild is passed
$RequiredJars = @(
    "discovery-service\target\discovery-service-app-exec.jar",
    "api-gateway-service\target\api-gateway-service-app-exec.jar",
    "core-platform-service\target\core-platform-service-app-exec.jar",
    "ai-rag-policy-service\target\ai-rag-policy-service-app-exec.jar",
    "integration-tunnel-service\target\integration-tunnel-service-app-exec.jar",
    "voice-streaming-service\target\voice-streaming-service-app-exec.jar"
)

$NeedBuild = $Rebuild.IsPresent
foreach ($jar in $RequiredJars) {
    $jarFull = Join-Path $ProjectRoot $jar
    if (-not (Test-Path $jarFull)) {
        $NeedBuild = $true
    } else {
        $jarTime = (Get-Item $jarFull).LastWriteTime
        $svcDir = Split-Path (Split-Path $jarFull -Parent) -Parent
        $newerSrc = Get-ChildItem -Path (Join-Path $svcDir "src") -Recurse -File -ErrorAction SilentlyContinue |
            Where-Object { $_.LastWriteTime -gt $jarTime } | Select-Object -First 1
        if ($newerSrc) {
            $NeedBuild = $true
        }
    }
}

if ($NeedBuild) {
    $KnownMvnPaths = @(
        "$HOME\apache-maven\bin\mvn.cmd",
        "C:\apache-maven\bin\mvn.cmd",
        "C:\Program Files\apache-maven\bin\mvn.cmd",
        "C:\ProgramData\chocolatey\bin\mvn.cmd"
    )
    $MvnCmd = Get-Command mvn.cmd, mvn.exe, mvn -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $MvnCmd) {
        foreach ($p in $KnownMvnPaths) {
            if (Test-Path $p) {
                $MvnCmd = [PSCustomObject]@{ Source = $p }
                $env:Path += ";" + (Split-Path $p -Parent)
                break
            }
        }
    }
    if (-not $MvnCmd) {
        Write-Host "=================================================================" -ForegroundColor Red
        Write-Host " ERROR: Apache Maven ('mvn') is not found." -ForegroundColor Red
        Write-Host " Run the 1-minute PowerShell installer command provided." -ForegroundColor Yellow
        Write-Host "=================================================================" -ForegroundColor Red
        exit 1
    }
    Write-Host "=================================================================" -ForegroundColor Cyan
    Write-Host " Packaging All 5 Microservices (Java 21 + PostgreSQL)..." -ForegroundColor Cyan
    Write-Host "=================================================================" -ForegroundColor Cyan
    & $MvnCmd.Source package -DskipTests -o "-Daether.enhancedLocalRepository.trackingFilename=_none_"
}

# 2. Database-Per-Service Autonomy:
# Each stateful microservice (core-platform-service, ai-rag-policy-service, integration-tunnel-service)
# independently initializes and migrates its own PostgreSQL database and tenant_<key> schemas at boot and via gRPC.

# 3. Open All Services in the SAME Windows Terminal Window Across Distinct Color-Coded Tabs
# Note: Zero spaces in arguments so Windows PowerShell Start-Process & wt.exe parse every token 100% cleanly!
$TabRunner = Join-Path $PSScriptRoot "run-service-tab.ps1"

$WtCmd = Get-Command wt.exe -ErrorAction SilentlyContinue
if ($WtCmd) {
    Write-Host ""
    Write-Host "Opening all 5 Microservices + E-Desk Frontend + Unified Log Stream as tabs in a SINGLE Windows Terminal window..." -ForegroundColor Cyan

    $wtLine = @(
        "-w EDeskWorkspace",
        "new-tab --suppressApplicationTitle --title Discovery-8761 --tabColor #A855F7 powershell.exe -NoExit -ExecutionPolicy Bypass -File `"$TabRunner`" -ServiceId discovery",
        "; new-tab --suppressApplicationTitle --title AI-RAG-8082 --tabColor #EAB308 powershell.exe -NoExit -ExecutionPolicy Bypass -File `"$TabRunner`" -ServiceId ai",
        "; new-tab --suppressApplicationTitle --title Integration-8083 --tabColor #3B82F6 powershell.exe -NoExit -ExecutionPolicy Bypass -File `"$TabRunner`" -ServiceId integration",
        "; new-tab --suppressApplicationTitle --title VoiceStream-8084 --tabColor #14B8A6 powershell.exe -NoExit -ExecutionPolicy Bypass -File `"$TabRunner`" -ServiceId voice",
        "; new-tab --suppressApplicationTitle --title CorePlatform-8081 --tabColor #10B981 powershell.exe -NoExit -ExecutionPolicy Bypass -File `"$TabRunner`" -ServiceId core",
        "; new-tab --suppressApplicationTitle --title APIGateway-8080 --tabColor #06B6D4 powershell.exe -NoExit -ExecutionPolicy Bypass -File `"$TabRunner`" -ServiceId gateway",
        "; new-tab --suppressApplicationTitle --title Frontend-5173 --tabColor #EC4899 powershell.exe -NoExit -ExecutionPolicy Bypass -File `"$TabRunner`" -ServiceId frontend",
        "; new-tab --suppressApplicationTitle --title All-Logs-Stream --tabColor #F97316 powershell.exe -NoExit -ExecutionPolicy Bypass -File `"$TabRunner`" -ServiceId logs"
    ) -join " "

    Start-Process -FilePath "wt.exe" -ArgumentList $wtLine
    Write-Host "Launched all 7 color-coded tabs inside the 'EDeskWorkspace' Windows Terminal window!" -ForegroundColor Green
} else {
    & (Join-Path $PSScriptRoot "watch-logs.ps1")
}
