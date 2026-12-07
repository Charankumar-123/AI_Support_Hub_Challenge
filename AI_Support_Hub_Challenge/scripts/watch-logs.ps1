param(
    [int]$TailLines = 20
)

$ProjectRoot = Split-Path -Parent $PSScriptRoot
$LogDir = Join-Path $ProjectRoot "logs"

$Streams = @(
    @{ ShortTag = "DISCOVERY :8761     "; Color = "Magenta";  LogFile = Join-Path $LogDir "discovery-service.log" },
    @{ ShortTag = "GATEWAY   :8080     "; Color = "Cyan";     LogFile = Join-Path $LogDir "api-gateway-service.log" },
    @{ ShortTag = "CORE-PLAT :8081     "; Color = "Green";    LogFile = Join-Path $LogDir "core-platform-service.log" },
    @{ ShortTag = "AI-RAG    :8082/9082"; Color = "Yellow";   LogFile = Join-Path $LogDir "ai-rag-policy-service.log" },
    @{ ShortTag = "INT-TUNNEL:8083/9083"; Color = "Blue";     LogFile = Join-Path $LogDir "integration-tunnel-service.log" },
    @{ ShortTag = "FRONTEND  :5173     "; Color = "DarkCyan"; LogFile = Join-Path $LogDir "frontend-web.log" }
)

Write-Host "=========================================================================" -ForegroundColor White
Write-Host " E-DESK LIVE COLOR-CODED LOG MONITOR (Press Ctrl+C to exit monitor)" -ForegroundColor White
Write-Host "   [DISCOVERY :8761     ] = Magenta" -ForegroundColor Magenta
Write-Host "   [GATEWAY   :8080     ] = Cyan" -ForegroundColor Cyan
Write-Host "   [CORE-PLAT :8081     ] = Green" -ForegroundColor Green
Write-Host "   [AI-RAG    :8082/9082] = Yellow" -ForegroundColor Yellow
Write-Host "   [INT-TUNNEL:8083/9083] = Blue" -ForegroundColor Blue
Write-Host "   [FRONTEND  :5173     ] = DarkCyan" -ForegroundColor DarkCyan
Write-Host "=========================================================================" -ForegroundColor White

$LineOffsets = @{}
foreach ($s in $Streams) {
    foreach ($file in @($s.LogFile, "$($s.LogFile).err")) {
        if (Test-Path $file) {
            $lines = @(Get-Content -Path $file -ErrorAction SilentlyContinue)
            $LineOffsets[$file] = [Math]::Max(0, $lines.Count - $TailLines)
        } else {
            $LineOffsets[$file] = 0
        }
    }
}

while ($true) {
    $printedAny = $false
    foreach ($s in $Streams) {
        foreach ($file in @($s.LogFile, "$($s.LogFile).err")) {
            if (Test-Path $file) {
                $lines = @(Get-Content -Path $file -ErrorAction SilentlyContinue)
                $currentOffset = $LineOffsets[$file]
                if ($lines.Count -gt $currentOffset) {
                    for ($i = $currentOffset; $i -lt $lines.Count; $i++) {
                        $line = $lines[$i]
                        if (-not [string]::IsNullOrWhiteSpace($line)) {
                            Write-Host ("[{0}] " -f $s.ShortTag) -ForegroundColor $s.Color -NoNewline
                            if ($line -match "\[ERROR\]|Exception|Error:") {
                                Write-Host $line -ForegroundColor Red
                            } elseif ($line -match "\[WARN\]") {
                                Write-Host $line -ForegroundColor DarkYellow
                            } else {
                                Write-Host $line -ForegroundColor Gray
                            }
                            $printedAny = $true
                        }
                    }
                    $LineOffsets[$file] = $lines.Count
                }
            }
        }
    }
    if (-not $printedAny) {
        Start-Sleep -Milliseconds 250
    }
}
