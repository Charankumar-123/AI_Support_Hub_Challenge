# ============================================================================
# Automated Apache Maven 3.9.9 Installer for Windows (No Admin Rights Needed)
# ============================================================================
$ErrorActionPreference = "Stop"

$MavenVersion = "3.9.9"
$DownloadUrl = "https://archive.apache.org/dist/maven/maven-3/$MavenVersion/binaries/apache-maven-$MavenVersion-bin.zip"
$ZipFile = Join-Path $env:TEMP "apache-maven-$MavenVersion-bin.zip"
$TargetDir = Join-Path $HOME "apache-maven"

Write-Host "=================================================================" -ForegroundColor Cyan
Write-Host " Installing Apache Maven $MavenVersion for Windows..." -ForegroundColor Cyan
Write-Host "=================================================================" -ForegroundColor Cyan

# 1. Download Maven zip
Write-Host "1. Downloading Apache Maven from official Apache mirror..." -ForegroundColor Green
Invoke-WebRequest -Uri $DownloadUrl -OutFile $ZipFile -UseBasicParsing

# 2. Extract to $HOME\apache-maven
Write-Host "2. Extracting to $TargetDir..." -ForegroundColor Green
if (Test-Path $TargetDir) {
    Remove-Item -Path $TargetDir -Recurse -Force
}
Expand-Archive -Path $ZipFile -DestinationPath $HOME -Force
Rename-Item -Path (Join-Path $HOME "apache-maven-$MavenVersion") -NewName "apache-maven" -Force

# 3. Clean up zip
if (Test-Path $ZipFile) {
    Remove-Item -Path $ZipFile -Force
}

# 4. Add to User PATH permanently
$BinPath = Join-Path $TargetDir "bin"
$UserPath = [System.Environment]::GetEnvironmentVariable("Path", "User")
if ($UserPath -notlike "*$BinPath*") {
    Write-Host "3. Adding $BinPath to User PATH..." -ForegroundColor Green
    [System.Environment]::SetEnvironmentVariable("Path", "$UserPath;$BinPath", "User")
}

# 5. Add to current session PATH
$env:Path += ";$BinPath"

Write-Host ""
Write-Host "=================================================================" -ForegroundColor Green
Write-Host " Apache Maven successfully installed!" -ForegroundColor Green
Write-Host "=================================================================" -ForegroundColor Green
& (Join-Path $BinPath "mvn.cmd") -version
