param(
    [switch]$Test,
    [switch]$Bench
)
$ErrorActionPreference = 'Stop'
$rootDir = Split-Path $PSScriptRoot -Parent
$outDir  = Join-Path $rootDir 'out'
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

$csc = 'C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe'
if (-not (Test-Path $csc)) { throw "csc.exe not found at $csc" }

$wpfDir = 'C:\Windows\Microsoft.NET\Framework64\v4.0.30319\WPF'
$outExe = Join-Path $outDir 'LanMediaServer.exe'
$appIco = Join-Path $PSScriptRoot 'app.ico'
$srcFiles = Get-ChildItem -Path (Join-Path $PSScriptRoot 'src') -Recurse -Filter '*.cs' | ForEach-Object { $_.FullName }

$sw = [Diagnostics.Stopwatch]::StartNew()
$cscArgs = @(
    '/nologo',
    '/codepage:65001',
    '/optimize+',
    '/target:winexe',
    "/out:$outExe"
)
if (Test-Path $appIco) { $cscArgs += "/win32icon:$appIco" }
$cscArgs += @(
    '/r:System.dll',
    '/r:System.Core.dll',
    '/r:System.Drawing.dll',
    '/r:System.Windows.Forms.dll',
    '/r:System.Web.Extensions.dll',
    '/r:System.Xaml.dll',
    "/r:$wpfDir\WindowsBase.dll",
    "/r:$wpfDir\PresentationCore.dll"
) + $srcFiles

& $csc @cscArgs
if ($LASTEXITCODE -ne 0) { throw "LanMediaServer compilation failed (exit $LASTEXITCODE)" }
$sw.Stop()
$sizeKb = [math]::Round((Get-Item $outExe).Length / 1KB, 1)
Write-Host "[PC Server] Compiled LanMediaServer.exe ($sizeKb KB) in $($sw.ElapsedMilliseconds) ms" -ForegroundColor Green

if ($Bench) {
    $benchOut = Join-Path $rootDir 'docs\bench_server_raw.txt'
    New-Item -ItemType Directory -Force -Path (Split-Path $benchOut -Parent) | Out-Null
    $p = Start-Process -FilePath $outExe -ArgumentList "--bench `"$benchOut`"" -NoNewWindow -Wait -PassThru
    if ($p.ExitCode -ne 0) { throw "Server bench/self-test failed!" }
} elseif ($Test) {
    $p = Start-Process -FilePath $outExe -ArgumentList '--self-test' -NoNewWindow -Wait -PassThru
    if ($p.ExitCode -ne 0) { throw "Server self-test failed!" }
}
