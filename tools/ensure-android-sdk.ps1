param(
    [string]$SdkRoot = $(if ($env:ANDROID_HOME -and (Test-Path $env:ANDROID_HOME)) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA 'Android\Sdk' })
)
$ErrorActionPreference = 'Stop'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$javaHome = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.12.8-hotspot'
if (-not (Test-Path $javaHome)) {
    $jdkCandidate = Get-ChildItem 'C:\Program Files\Eclipse Adoptium' -Directory -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($jdkCandidate) { $javaHome = $jdkCandidate.FullName }
}
$env:JAVA_HOME = $javaHome
$env:PATH = "$javaHome\bin;$env:PATH"

$platformJar = Join-Path $SdkRoot 'platforms\android-35\android.jar'
$aapt2Exe    = Join-Path $SdkRoot 'build-tools\35.0.0\aapt2.exe'
if ((Test-Path $platformJar) -and (Test-Path $aapt2Exe)) {
    Write-Host "[SDK] Android SDK already ready at $SdkRoot" -ForegroundColor Green
    exit 0
}

New-Item -ItemType Directory -Force -Path $SdkRoot | Out-Null
$sdkManagerBat = Join-Path $SdkRoot 'cmdline-tools\latest\bin\sdkmanager.bat'

if (-not (Test-Path $sdkManagerBat)) {
    $zipUrl  = 'https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip'
    $zipPath = Join-Path $env:TEMP 'commandlinetools-win-latest.zip'
    $extDir  = Join-Path $env:TEMP 'cmdline-tools-extract'
    Write-Host "[SDK] Downloading Android Command-Line Tools (resumable) ..." -ForegroundColor Cyan

    for ($attempt = 1; $attempt -le 12; $attempt++) {
        $prevEap = $ErrorActionPreference
        $ErrorActionPreference = 'Continue'
        & curl.exe -L -C - -sS --connect-timeout 10 --speed-time 6 --speed-limit 65536 -o $zipPath $zipUrl
        $code = $LASTEXITCODE
        $ErrorActionPreference = $prevEap
        if ($code -eq 0 -and (Test-Path $zipPath) -and (Get-Item $zipPath).Length -gt 140000000) {
            break
        }
        Write-Host "[SDK] Resuming download (attempt $attempt, current=$((Get-Item $zipPath -ErrorAction SilentlyContinue).Length) bytes) ..." -ForegroundColor Yellow
        Start-Sleep -Seconds 1
    }

    if (-not (Test-Path $zipPath) -or (Get-Item $zipPath).Length -lt 140000000) {
        throw "Failed to complete commandlinetools download"
    }

    if (Test-Path $extDir) { Remove-Item -Recurse -Force $extDir }
    Expand-Archive -Path $zipPath -DestinationPath $extDir -Force
    $latestDir = Join-Path $SdkRoot 'cmdline-tools\latest'
    if (Test-Path $latestDir) { Remove-Item -Recurse -Force $latestDir }
    New-Item -ItemType Directory -Force -Path (Split-Path $latestDir -Parent) | Out-Null
    Move-Item -Path (Join-Path $extDir 'cmdline-tools') -Destination $latestDir -Force
    Remove-Item -Recurse -Force $extDir -ErrorAction SilentlyContinue
}

Write-Host "[SDK] Accepting Android SDK licenses and installing platform-35 + build-tools 35.0.0 ..." -ForegroundColor Cyan
$yesInput = ("y`n" * 40)
$yesInput | & $sdkManagerBat --sdk_root="$SdkRoot" --licenses | Out-Null
$yesInput | & $sdkManagerBat --sdk_root="$SdkRoot" "platform-tools" "platforms;android-35" "build-tools;35.0.0"
if (-not (Test-Path $platformJar)) {
    throw "Android platform-35 failed to install at $platformJar"
}
Write-Host "[SDK] Android SDK ready at $SdkRoot" -ForegroundColor Green
