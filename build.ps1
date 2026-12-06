param(
    [switch]$Test,
    [switch]$Bench,
    [switch]$ServerOnly,
    [switch]$AndroidOnly
)
$ErrorActionPreference = 'Stop'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$rootDir    = $PSScriptRoot
$outDir     = Join-Path $rootDir 'out'
$androidDir = Join-Path $rootDir 'android'
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

$vcDaemonSrc = Join-Path $rootDir 'tools\vc_daemon.py'
$vcTargetDir = Join-Path $env:LOCALAPPDATA 'LanMediaBrowser\videocaptioner'
if ((Test-Path $vcDaemonSrc) -and (Test-Path $vcTargetDir)) {
    Copy-Item -Force -Path $vcDaemonSrc -Destination (Join-Path $vcTargetDir 'vc_daemon.py')
}

$wasServerRunning = $false
$runningProcs = Get-Process -Name 'LanMediaServer' -ErrorAction SilentlyContinue
if ($runningProcs -and -not $AndroidOnly) {
    $wasServerRunning = $true
    Write-Host "[PC Server] Stopping running LanMediaServer.exe for hot update ..." -ForegroundColor Yellow
    $runningProcs | Stop-Process -Force
    Start-Sleep -Milliseconds 350
}

# 1. Build PC Companion Server (LanMediaServer.exe)
if (-not $AndroidOnly) {
    $srvScript = Join-Path $rootDir 'server\build-server.ps1'
    if ($Bench) {
        & powershell -NoProfile -ExecutionPolicy Bypass -File $srvScript -Bench
    } elseif ($Test) {
        & powershell -NoProfile -ExecutionPolicy Bypass -File $srvScript -Test
    } else {
        & powershell -NoProfile -ExecutionPolicy Bypass -File $srvScript
    }
    if ($LASTEXITCODE -ne 0) { throw "PC Server build/test failed" }
}

if ($ServerOnly) { exit 0 }

# 2. Ensure Android SDK & JDK 21
$javaHome = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.12.8-hotspot'
if (-not (Test-Path $javaHome)) {
    $jdkCandidate = Get-ChildItem 'C:\Program Files\Eclipse Adoptium' -Directory -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($jdkCandidate) { $javaHome = $jdkCandidate.FullName }
}
$env:JAVA_HOME = $javaHome
$env:PATH = "$javaHome\bin;$env:PATH"

$sdkRoot = if ($env:ANDROID_HOME -and (Test-Path $env:ANDROID_HOME)) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
& powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $rootDir 'tools\ensure-android-sdk.ps1') -SdkRoot $sdkRoot
if ($LASTEXITCODE -ne 0) { throw "Android SDK setup failed" }
$env:ANDROID_HOME = $sdkRoot
$env:ANDROID_SDK_ROOT = $sdkRoot

# Write android/local.properties
$escapedSdk = $sdkRoot.Replace('\', '\\').Replace(':', '\:')
Set-Content -Path (Join-Path $androidDir 'local.properties') -Value "sdk.dir=$escapedSdk" -Encoding ASCII

# 3. Bootstrap Gradle 8.11.1 Wrapper if missing
$gradlewBat = Join-Path $androidDir 'gradlew.bat'
if (-not (Test-Path $gradlewBat)) {
    Write-Host "[Android] Generating Gradle 8.11.1 Wrapper ..." -ForegroundColor Cyan
    $cachedGradle = Get-ChildItem "$env:USERPROFILE\.gradle\wrapper\dists" -Recurse -Filter 'gradle.bat' -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $cachedGradle) {
        $gZip = Join-Path $env:TEMP 'gradle-8.11.1-bin.zip'
        $gExt = Join-Path $env:LOCALAPPDATA 'GradleBootstrap'
        if (-not (Test-Path (Join-Path $gExt 'gradle-8.11.1\bin\gradle.bat'))) {
            & curl.exe -L -C - -sS -o $gZip 'https://services.gradle.org/distributions/gradle-8.11.1-bin.zip'
            Expand-Archive -Path $gZip -DestinationPath $gExt -Force
        }
        $cachedGradle = Get-Item (Join-Path $gExt 'gradle-8.11.1\bin\gradle.bat')
    }

    $tmpWrap = Join-Path $env:TEMP ('gradle_wrap_gen_' + [Guid]::NewGuid().ToString('N').Substring(0, 6))
    New-Item -ItemType Directory -Force -Path $tmpWrap | Out-Null
    Set-Content -Path (Join-Path $tmpWrap 'settings.gradle.kts') -Value 'rootProject.name = "wrap"' -Encoding UTF8
    Push-Location $tmpWrap
    try {
        & $cachedGradle.FullName wrapper --gradle-version 8.11.1 --no-daemon
        if ($LASTEXITCODE -ne 0) { throw "Failed to generate Gradle wrapper" }
        Copy-Item -Force (Join-Path $tmpWrap 'gradlew') $androidDir
        Copy-Item -Force (Join-Path $tmpWrap 'gradlew.bat') $androidDir
        New-Item -ItemType Directory -Force -Path (Join-Path $androidDir 'gradle\wrapper') | Out-Null
        Copy-Item -Force (Join-Path $tmpWrap 'gradle\wrapper\*') (Join-Path $androidDir 'gradle\wrapper')
    } finally {
        Pop-Location
        Remove-Item -Recurse -Force $tmpWrap -ErrorAction SilentlyContinue
    }
}

# 4. Build Signed Release APK & Run Unit Tests
Write-Host "[Android] Compiling R8-Optimized Native Samsung APK (LanMediaBrowser.apk) ..." -ForegroundColor Cyan
Push-Location $androidDir
try {
    $gradleTasks = if ($Test -or $Bench) { @('testReleaseUnitTest', 'assembleRelease') } else { @('assembleRelease') }
    & .\gradlew.bat @gradleTasks --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Android Gradle build failed (exit $LASTEXITCODE)" }
} finally {
    Pop-Location
}

$asciiBuildApk = Join-Path $env:LOCALAPPDATA 'LanMediaBrowserBuild\app\outputs\apk\release\app-release.apk'
$localBuildApk = Join-Path $androidDir 'app\build\outputs\apk\release\app-release.apk'
$builtApk = if (Test-Path $asciiBuildApk) { $asciiBuildApk } else { $localBuildApk }
if (-not (Test-Path $builtApk)) {
    throw "Expected APK not found at $builtApk"
}

$destApk = Join-Path $outDir 'LanMediaBrowser.apk'
Copy-Item -Force $builtApk $destApk
$apkMb = [math]::Round((Get-Item $destApk).Length / 1MB, 2)
Write-Host "[Android] Built out\LanMediaBrowser.apk ($apkMb MB) successfully!" -ForegroundColor Green

if ($wasServerRunning) {
    $serverExe = Join-Path $outDir 'LanMediaServer.exe'
    Start-Process -FilePath $serverExe
    Write-Host "[PC Server] Restarted updated LanMediaServer.exe automatically!" -ForegroundColor Green
}
