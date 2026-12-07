param(
    [Parameter(Mandatory=$true)][string]$ServiceId
)

$ProjectRoot = Split-Path -Parent $PSScriptRoot
Set-Location $ProjectRoot

if (-not $env:JAVA_HOME -or $env:JAVA_HOME -like "*\bin*") {
    if (Test-Path "C:\Program Files\Java\jdk-21") {
        $env:JAVA_HOME = "C:\Program Files\Java\jdk-21"
    }
}

# Load optional git-ignored local credential files (credentials\voice.local.env, credentials\razorpay.local.env)
foreach ($envFile in @("credentials\razorpay.local.env", "credentials\voice.local.env")) {
    $envPath = Join-Path $ProjectRoot $envFile
    if (Test-Path $envPath) {
        Get-Content $envPath | ForEach-Object {
            $line = $_.Trim()
            if ($line -and -not $line.StartsWith("#") -and $line.Contains("=")) {
                $idx = $line.IndexOf("=")
                $key = $line.Substring(0, $idx).Trim()
                $val = $line.Substring($idx + 1).Trim().Trim('"').Trim("'")
                if ($key -and $val -ne "") {
                    Set-Item -Path "Env:$key" -Value $val
                }
            }
        }
    }
}

$env:POSTGRES_HOST = if ($env:POSTGRES_HOST) { $env:POSTGRES_HOST } else { "localhost" }
$env:POSTGRES_PORT = if ($env:POSTGRES_PORT) { $env:POSTGRES_PORT } else { "5432" }
$env:POSTGRES_USER = if ($env:POSTGRES_USER) { $env:POSTGRES_USER } else { "postgres" }
$env:POSTGRES_PASSWORD = if ($env:POSTGRES_PASSWORD) { $env:POSTGRES_PASSWORD } else { "root" }
$env:RAZORPAY_KEY_ID = if ($env:RAZORPAY_KEY_ID) { $env:RAZORPAY_KEY_ID } else { "" }
$env:RAZORPAY_KEY_SECRET = if ($env:RAZORPAY_KEY_SECRET) { $env:RAZORPAY_KEY_SECRET } else { "" }
$env:RAZORPAY_WEBHOOK_SECRET = if ($env:RAZORPAY_WEBHOOK_SECRET) { $env:RAZORPAY_WEBHOOK_SECRET } else { "" }

$EurekaLoopbackArgs = @(
    "--eureka.instance.hostname=localhost",
    "--eureka.instance.ip-address=127.0.0.1",
    "--eureka.instance.prefer-ip-address=true"
)

$Configs = @{
    "discovery" = @{
        Title   = "0. Discovery Service (Eureka Registry)"
        Color   = "Magenta"
        Type    = "JAVA"
        Jar     = "discovery-service\target\discovery-service-app-exec.jar"
        Args    = @()
        LogFile = "discovery-service.log"
    }
    "ai" = @{
        Title   = "3. AI & RAG Service (Eureka Registered)"
        Color   = "Yellow"
        Type    = "JAVA"
        Jar     = "ai-rag-policy-service\target\ai-rag-policy-service-app-exec.jar"
        Args    = $EurekaLoopbackArgs
        LogFile = "ai-rag-policy-service.log"
    }
    "integration" = @{
        Title   = "4. Integration Tunnel Service (Eureka Registered)"
        Color   = "Blue"
        Type    = "JAVA"
        Jar     = "integration-tunnel-service\target\integration-tunnel-service-app-exec.jar"
        Args    = $EurekaLoopbackArgs
        LogFile = "integration-tunnel-service.log"
    }
    "voice" = @{
        Title   = "5. Voice Streaming Service (Deepgram STT/TTS :8084)"
        Color   = "DarkCyan"
        Type    = "JAVA"
        Jar     = "voice-streaming-service\target\voice-streaming-service-app-exec.jar"
        Args    = $EurekaLoopbackArgs
        LogFile = "voice-streaming-service.log"
    }
    "core" = @{
        Title   = "2. Core Platform Service (Eureka Registered)"
        Color   = "Green"
        Type    = "JAVA"
        Jar     = "core-platform-service\target\core-platform-service-app-exec.jar"
        Args    = $EurekaLoopbackArgs + @(
            "--platform.razorpay.key-id=$($env:RAZORPAY_KEY_ID)",
            "--platform.razorpay.key-secret=$($env:RAZORPAY_KEY_SECRET)",
            "--platform.razorpay.webhook-secret=$($env:RAZORPAY_WEBHOOK_SECRET)"
        )
        LogFile = "core-platform-service.log"
    }
    "gateway" = @{
        Title   = "1. API Gateway (Single Edge Ingress :8080)"
        Color   = "Cyan"
        Type    = "JAVA"
        Jar     = "api-gateway-service\target\api-gateway-service-app-exec.jar"
        Args    = $EurekaLoopbackArgs
        LogFile = "api-gateway-service.log"
    }
    "frontend" = @{
        Title   = "5. E-Desk Frontend (:5173 -> Gateway :8080)"
        Color   = "Cyan"
        Type    = "FRONTEND"
        LogFile = "frontend-web.log"
    }
}

if ($ServiceId -eq "logs") {
    & (Join-Path $PSScriptRoot "watch-logs.ps1")
    exit 0
}

$cfg = $Configs[$ServiceId]
if (-not $cfg) {
    Write-Host "Unknown ServiceId: $ServiceId" -ForegroundColor Red
    exit 1
}

$Host.UI.RawUI.WindowTitle = $cfg.Title
$LogDir = Join-Path $ProjectRoot "logs"
$RuntimeJarDir = Join-Path $LogDir "runtime-jars"
if (-not (Test-Path $RuntimeJarDir)) {
    New-Item -ItemType Directory -Path $RuntimeJarDir -Force | Out-Null
}
$PidFile = Join-Path $LogDir "running-pids.txt"
Add-Content -Path $PidFile -Value "$PID|tab-$ServiceId" -ErrorAction SilentlyContinue
$LogPath = Join-Path $LogDir $cfg.LogFile
"" | Set-Content $LogPath

Write-Host "=========================================================================" -ForegroundColor $cfg.Color
Write-Host ("  E-DESK SERVICE TAB: {0}" -f $cfg.Title) -ForegroundColor $cfg.Color
if ($cfg.Type -eq "JAVA") {
    Write-Host ("  PostgreSQL 16: jdbc:postgresql://{0}:{1} (User: {2})" -f $env:POSTGRES_HOST, $env:POSTGRES_PORT, $env:POSTGRES_USER) -ForegroundColor $cfg.Color
} else {
    Write-Host "  Network URL: http://192.168.0.167:5173 (Proxying /api -> Gateway :8080)" -ForegroundColor $cfg.Color
}
Write-Host "=========================================================================" -ForegroundColor $cfg.Color
Write-Host ""

if ($cfg.Type -eq "JAVA") {
    $JavaExe = Join-Path $env:JAVA_HOME "bin\java.exe"
    $SourceJar = Join-Path $ProjectRoot $cfg.Jar
    $RuntimeJar = Join-Path $RuntimeJarDir ("{0}-{1}.jar" -f $ServiceId, $PID)
    Copy-Item -Path $SourceJar -Destination $RuntimeJar -Force
    $ArgArray = @("-jar", $RuntimeJar) + $cfg.Args
    & $JavaExe @ArgArray 2>&1 | Tee-Object -FilePath $LogPath
} else {
    Set-Location (Join-Path $ProjectRoot "frontend-web")
    npm run dev 2>&1 | Tee-Object -FilePath $LogPath
}
