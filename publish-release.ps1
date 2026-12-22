# Publish App Playground Android release to GitHub.
# NOT RUN AUTOMATICALLY. Requires Val's approval. gh on BOT-PC is logged in as val9146.
#
# Dry run (default) prints the plan only:
#   .\publish-release.ps1
# Actually publish (creates the public repo if missing, pushes, creates the release):
#   .\publish-release.ps1 -Publish
[CmdletBinding()]
param(
    [string]$Repo = 'val9146/appplayground-android-releases',
    [string]$Tag = 'v2.1.0',
    [string]$Title = 'App Playground 2.1.0',
    [string]$Apk = (Join-Path (Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)) 'AppPlayground-ZFold8Ultra-v2.1.0-native.apk'),
    [string]$ExpectedCertSha256 = 'c0298ec8da7a6c547cecd6909b68b1bff782eb7e38e555f00522f9adde10d1e0',
    [string]$Sdk = "$env:LOCALAPPDATA\Android\Sdk",
    [switch]$Publish
)
$ErrorActionPreference = 'Stop'
$RepoDir = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $RepoDir

function Invoke-Checked([string]$Exe, [string[]]$ToolArgs) {
    & $Exe @ToolArgs
    if ($LASTEXITCODE -ne 0) { throw "$Exe $($ToolArgs -join ' ') failed ($LASTEXITCODE)" }
}

# ---- Pre-flight (safe, read-only) ------------------------------------------
if (-not (Test-Path $Apk)) { throw "Signed APK not found: $Apk" }
$apksigner = Join-Path $Sdk 'build-tools\36.0.0\apksigner.bat'
$certs = & $apksigner verify --print-certs $Apk 2>$null
if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed' }
if (-not ($certs -match "SHA-256 digest: $ExpectedCertSha256")) { throw 'APK is not signed with the App Playground release key' }

$tracked = git ls-files
$bad = $tracked | Where-Object { $_ -match '(^|/)keystore/|\.jks$|\.keystore$|\.pass$|local\.properties$|\.tgz$|(^|/)obj/|\.apk$|\.idsig$' }
if ($bad) { throw "Refusing to publish: sensitive/build files are tracked: $($bad -join ', ')" }
if (git status --porcelain) { throw 'Working tree is not clean; commit first.' }

gh auth status | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'gh is not logged in' }

$sha = (Get-FileHash -Algorithm SHA256 $Apk).Hash.ToLower()
$notes = @"
App Playground native Android $($Tag.TrimStart('v'))

- Health Summary: clean collapsible "Data Sources" drawer (no raw JSON anywhere in the app)
- 1Password / Android Autofill support + Digital Asset Links
- Settings -> Updates: check GitHub Releases and install updates in-app

APK SHA-256: $sha
Signing cert SHA-256: $ExpectedCertSha256
"@

Write-Host "Plan:"
Write-Host "  1. gh repo create $Repo --public (only if it does not exist)"
Write-Host "  2. git push -u origin main"
Write-Host "  3. gh release create $Tag `"$Apk`" --title `"$Title`""
Write-Host "  APK: $Apk ($sha)"

if (-not $Publish) {
    Write-Host "`nDry run only. Re-run with -Publish after Val approves."
    return
}

# ---- Publish (only with -Publish) ------------------------------------------
gh repo view $Repo *> $null
if ($LASTEXITCODE -ne 0) {
    Invoke-Checked 'gh' @('repo', 'create', $Repo, '--public', '--description', 'App Playground native Android app + signed releases')
}
$remote = "https://github.com/$Repo.git"
$hasOrigin = (git remote) -contains 'origin'
if ($hasOrigin) { Invoke-Checked 'git' @('remote', 'set-url', 'origin', $remote) }
else { Invoke-Checked 'git' @('remote', 'add', 'origin', $remote) }
Invoke-Checked 'git' @('push', '-u', 'origin', 'main')

$notesFile = [IO.Path]::GetTempFileName()
try {
    Set-Content -LiteralPath $notesFile -Value $notes -Encoding UTF8
    Invoke-Checked 'gh' @('release', 'create', $Tag, $Apk, '--repo', $Repo, '--title', $Title, '--notes-file', $notesFile)
} finally {
    Remove-Item -LiteralPath $notesFile -Force -ErrorAction SilentlyContinue
}
Write-Host "Published $Tag to https://github.com/$Repo/releases/tag/$Tag"
