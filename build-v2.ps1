# App Playground native Android â€” PowerShell build (mirror of build-v2.sh)
# aapt2 compile/link -> javac -> d8 -> add classes.dex -> zipalign -p 4 -> apksigner (v1/v2/v3)
# The keystore password is read into a process env var ONLY at signing time and is never printed.
[CmdletBinding()]
param(
    [string]$Root = "",
    [string]$Sdk = "$env:LOCALAPPDATA\Android\Sdk",
    [string]$BuildTools = "36.0.0",
    [string]$Platform = "android-36",
    [int]$VersionCode = 14,
    [string]$VersionName = "2.6.4",
    [int]$MinSdk = 26,
    [int]$TargetSdk = 35,
    [string]$Keystore = "",
    [string]$KeystorePassFile = "",
    [string]$KeyAlias = "appplayground",
    [string]$OutApk = "",
    [switch]$SkipTests
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version 2

if (-not $Root) { $Root = Split-Path -Parent $MyInvocation.MyCommand.Path }
if (-not $Keystore) { $Keystore = Join-Path $Root 'keystore\appplayground-release.jks' }
if (-not $KeystorePassFile) { $KeystorePassFile = Join-Path $Root 'keystore\keystore.pass' }
if (-not $OutApk) { $OutApk = Join-Path $Root "AppPlayground-ZFold8Ultra-v$VersionName-native.apk" }

$BT = Join-Path $Sdk "build-tools\$BuildTools"
$AJ = Join-Path $Sdk "platforms\$Platform\android.jar"
$P  = Join-Path $Root 'native-v2'
if (-not (Test-Path (Join-Path $P 'AndroidManifest.xml'))) { $P = $Root }   # allow running from the clean repo layout
$O  = Join-Path $P 'obj'

function Invoke-Tool {
    param([string]$Exe, [string[]]$ToolArgs)
    & $Exe @ToolArgs
    if ($LASTEXITCODE -ne 0) { throw "$([IO.Path]::GetFileName($Exe)) failed with exit code $LASTEXITCODE" }
}

foreach ($req in @("$BT\aapt2.exe", "$BT\d8.bat", "$BT\zipalign.exe", "$BT\apksigner.bat", $AJ)) {
    if (-not (Test-Path $req)) { throw "Missing toolchain file: $req" }
}

if (Test-Path $O) { Remove-Item -Recurse -Force $O }
New-Item -ItemType Directory -Force "$O\compiled", "$O\gen", "$O\classes", "$O\dex" | Out-Null

Push-Location $P
try {
    Write-Host "== aapt2 compile/link (versionCode $VersionCode, versionName $VersionName)"
    Invoke-Tool "$BT\aapt2.exe" @('compile', '--dir', 'res', '-o', "$O\compiled\res.zip")
    Invoke-Tool "$BT\aapt2.exe" @('link', '-o', "$O\unsigned.apk", '-I', $AJ, '--manifest', 'AndroidManifest.xml',
        '--java', "$O\gen", '--min-sdk-version', "$MinSdk", '--target-sdk-version', "$TargetSdk",
        '--version-code', "$VersionCode", '--version-name', $VersionName, '--replace-version', "$O\compiled\res.zip")

    Write-Host "== javac"
    $sources = @(Get-ChildItem -Recurse -Filter *.java -Path 'src', "$O\gen" | ForEach-Object { '"' + ($_.FullName -replace '\\', '/') + '"' })
    [IO.File]::WriteAllLines("$O\sources.txt", $sources)
    Invoke-Tool 'javac' @('-encoding', 'UTF-8', '-source', '8', '-target', '8', '-Xlint:deprecation', '-nowarn',
        '-classpath', $AJ, '-d', "$O\classes", "@$O\sources.txt")

    Write-Host "== d8"
    Invoke-Tool 'jar' @('cf', "$O\classes.jar", '-C', "$O\classes", '.')
    Invoke-Tool "$BT\d8.bat" @('--release', '--min-api', "$MinSdk", '--lib', $AJ, '--output', "$O\dex", "$O\classes.jar")

    Write-Host "== add classes.dex"
    Add-Type -AssemblyName System.IO.Compression, System.IO.Compression.FileSystem
    $zip = [IO.Compression.ZipFile]::Open("$O\unsigned.apk", [IO.Compression.ZipArchiveMode]::Update)
    try {
        $existing = $zip.GetEntry('classes.dex'); if ($existing) { $existing.Delete() }
        [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$O\dex\classes.dex", 'classes.dex',
            [IO.Compression.CompressionLevel]::Optimal) | Out-Null
    } finally { $zip.Dispose() }

    Write-Host "== zipalign -p 4"
    Invoke-Tool "$BT\zipalign.exe" @('-p', '-f', '4', "$O\unsigned.apk", "$O\aligned.apk")

    Write-Host "== apksigner sign (v1/v2/v3)"
    if (-not (Test-Path $Keystore)) { throw "Keystore not found: $Keystore" }
    if (-not (Test-Path $KeystorePassFile)) { throw "Keystore password file not found: $KeystorePassFile" }
    $env:APG_KS_PASS = (Get-Content -LiteralPath $KeystorePassFile -TotalCount 1).Trim()
    try {
        if (Test-Path $OutApk) { Remove-Item -Force $OutApk }
        Invoke-Tool "$BT\apksigner.bat" @('sign', '--ks', $Keystore, '--ks-key-alias', $KeyAlias,
            '--ks-pass', 'env:APG_KS_PASS', '--key-pass', 'env:APG_KS_PASS',
            '--v1-signing-enabled', 'true', '--v2-signing-enabled', 'true', '--v3-signing-enabled', 'true',
            '--out', $OutApk, "$O\aligned.apk")
    } finally {
        Remove-Item Env:\APG_KS_PASS -ErrorAction SilentlyContinue
    }

    if (-not $SkipTests) {
        Write-Host "== unit tests"
        $T = Join-Path $P 'test'
        $TO = Join-Path $T 'out'
        if (Test-Path $TO) { Remove-Item -Recurse -Force $TO }
        New-Item -ItemType Directory -Force $TO | Out-Null
        $S = Join-Path $P 'src\space\appplayground\app'
        Invoke-Tool 'javac' @('-encoding', 'UTF-8', '-nowarn', '-cp', "$T\json.jar", '-d', $TO,
            "$S\Models.java", "$S\DisplayText.java", "$S\HealthSources.java", "$S\HealthModel.java", "$S\Offers.java", "$S\UpdateChecker.java", "$S\ReportWatch.java", "$S\SessionPolicy.java", "$S\BiometricPolicy.java", "$S\TravelModel.java", "$S\UnitedModel.java", "$S\ReportDesign.java", "$S\Comments.java", "$S\FoldGrid.java", "$S\ProposalId.java", "$S\ReturnDecisions.java", "$S\AxisLabels.java", "$S\LedgerModel.java", "$S\PriceDropModel.java",
            "$T\ParserTest.java", "$T\NotifySessionTest.java", "$T\BiometricTest.java", "$T\TravelTest.java", "$T\UnitedTest.java", "$T\ReportDesignTest.java", "$T\CommentsTest.java", "$T\ShoppedTest.java", "$T\ProposalIdTest.java", "$T\ProposalLayoutTest.java", "$T\ReturnDecisionsTest.java", "$T\ReturnLayoutTest.java", "$T\AxisLabelsTest.java", "$T\LedgerModelTest.java", "$T\OffersTest.java", "$T\PriceDropTest.java")
        Invoke-Tool 'java' @('-cp', "$TO;$T\json.jar", 'space.appplayground.app.ParserTest')
        Invoke-Tool 'java' @('-cp', "$TO;$T\json.jar", 'space.appplayground.app.NotifySessionTest')
        Invoke-Tool 'java' @('-cp', "$TO;$T\json.jar", 'space.appplayground.app.BiometricTest')
        Invoke-Tool 'java' @('-cp', "$TO;$T\json.jar", 'space.appplayground.app.TravelTest')
        Invoke-Tool 'java' @('-cp', "$TO;$T\json.jar", 'space.appplayground.app.UnitedTest')
        Invoke-Tool 'java' @('-cp', "$TO;$T\json.jar", 'space.appplayground.app.ReportDesignTest')
        Invoke-Tool 'java' @('-cp', "$TO;$T\json.jar", 'space.appplayground.app.CommentsTest')
        Invoke-Tool 'java' @('-cp', "$TO;$T\json.jar", 'space.appplayground.app.ShoppedTest')
        Invoke-Tool 'java' @('-cp', "$TO;$T\json.jar", 'space.appplayground.app.ProposalIdTest')
        Invoke-Tool 'java' @('-cp', "$TO;$T\json.jar", 'space.appplayground.app.ProposalLayoutTest')
        Invoke-Tool 'java' @('-cp', "$TO;$T\json.jar", 'space.appplayground.app.ReturnDecisionsTest')
        Invoke-Tool 'java' @('-cp', "$TO;$T\json.jar", 'space.appplayground.app.ReturnLayoutTest')
        Invoke-Tool 'java' @('-cp', "$TO;$T\json.jar", 'space.appplayground.app.AxisLabelsTest')
        Invoke-Tool 'java' @('-cp', "$TO;$T\json.jar", 'space.appplayground.app.LedgerModelTest')
        Invoke-Tool 'java' @('-cp', "$TO;$T\json.jar", 'space.appplayground.app.OffersTest')
        Invoke-Tool 'java' @('-cp', "$TO;$T\json.jar", 'space.appplayground.app.PriceDropTest')
    }
} finally {
    Pop-Location
}

Write-Host "BUILD_V2_OK"
Get-Item $OutApk | Select-Object FullName, Length
