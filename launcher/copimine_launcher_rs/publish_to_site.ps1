<#
.SYNOPSIS
  Builds (optional) and publishes CopiMine Launcher directly to https://copimine.ru/.
  Always keeps Desktop EXE, dist\{CopimineLauncher,CopimineSetup-x64,Uninstall}.exe,
  live manifest (/api/v1/launcher/manifest), CopimineSetup-x64.exe, and .torrent in sync.
#>
param(
  [switch]$Build,
  [string]$Version = "",
  [string]$Changelog = "",
  [string]$McVersion = "26.4",
  [string]$LoaderVersion = "0.20.1",
  [string]$SshHost = "qwerty@90.188.117.117",
  [int]$SshPort = 2222,
  [string]$HostKeyAlias = "server-rpgrp",
  [string]$BindIp = "192.168.0.44"
)

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$SrcTauri = Join-Path $Root "src-tauri"
$TauriConf = Get-Content (Join-Path $SrcTauri "tauri.conf.json") -Raw -Encoding UTF8 | ConvertFrom-Json
if ([string]::IsNullOrWhiteSpace($Version)) {
  $Version = [string]$TauriConf.version
}
if ([string]::IsNullOrWhiteSpace($Changelog)) {
  $Changelog = "CopiMine Launcher $Version (Rust, Windows x64)"
}

if ($Build) {
  if (Test-Path "D:\dev-cache\cargo\bin\cargo.exe") {
    $env:CARGO_HOME = "D:\dev-cache\cargo"
    $env:RUSTUP_HOME = "D:\dev-cache\rustup"
    if (Test-Path "D:\dev-cache\cargo-target-cm") {
      $env:CARGO_TARGET_DIR = "D:\dev-cache\cargo-target-cm"
    }
    $env:PATH = "D:\dev-cache\cargo\bin;$env:PATH"
  } elseif (Test-Path "$env:USERPROFILE\.cargo\bin\cargo.exe") {
    $env:PATH = "$env:USERPROFILE\.cargo\bin;$env:PATH"
  }
  Write-Host "[1/4] Building Rust launcher release ($Version)..." -ForegroundColor Cyan
  Push-Location $SrcTauri
  try {
    cargo build --release
    if ($LASTEXITCODE -ne 0) { throw "cargo build --release failed ($LASTEXITCODE)" }
  } finally {
    Pop-Location
  }
  $TargetRoot = if ($env:CARGO_TARGET_DIR) { $env:CARGO_TARGET_DIR } else { Join-Path $SrcTauri "target" }
  $BuiltExe = Join-Path $TargetRoot "release\copimine-launcher-rs.exe"
  if (-not (Test-Path $BuiltExe)) {
    $BuiltExe = Get-ChildItem (Join-Path $TargetRoot "release") -Filter "*.exe" | Sort-Object Length -Descending | Select-Object -First 1 -ExpandProperty FullName
  }
  if (-not (Test-Path $BuiltExe)) { throw "Built EXE not found in target\release" }
  $DistDir = Join-Path $Root "dist"
  New-Item -ItemType Directory -Force -Path $DistDir | Out-Null
  # Optional Authenticode signing (set CM_SIGN_PFX + CM_SIGN_PASS or CM_SIGN_THUMBPRINT in env; zero secrets in repo!)
  $SignTool = Get-ChildItem "C:\Program Files (x86)\Windows Kits\10\bin" -Filter "signtool.exe" -Recurse -ErrorAction SilentlyContinue |
    Where-Object { $_.FullName -like "*\x64\signtool.exe" } | Sort-Object FullName -Descending | Select-Object -First 1 -ExpandProperty FullName
  if ($SignTool -and ($env:CM_SIGN_PFX -or $env:CM_SIGN_THUMBPRINT)) {
    Write-Host "  Signing EXE with Authenticode ($SignTool)..." -ForegroundColor Cyan
    $SignArgs = @("sign", "/fd", "SHA256", "/tr", "http://timestamp.digicert.com", "/td", "SHA256")
    if ($env:CM_SIGN_PFX) {
      $SignArgs += @("/f", $env:CM_SIGN_PFX)
      if ($env:CM_SIGN_PASS) { $SignArgs += @("/p", $env:CM_SIGN_PASS) }
    } else {
      $SignArgs += @("/sha1", $env:CM_SIGN_THUMBPRINT)
    }
    $SignArgs += $BuiltExe
    & $SignTool @SignArgs
    if ($LASTEXITCODE -ne 0) { throw "signtool failed ($LASTEXITCODE)" }
    & $SignTool verify /pa /q $BuiltExe
    if ($LASTEXITCODE -ne 0) { Write-Warning "Signature created, but verify /pa returned $LASTEXITCODE (self-signed or untrusted root?)" }
    else { Write-Host "  Authenticode signature verified!" -ForegroundColor Green }
  } else {
    Write-Host "  Signing skipped (set CM_SIGN_PFX + CM_SIGN_PASS or CM_SIGN_THUMBPRINT to enable Authenticode)." -ForegroundColor Yellow
  }
  foreach ($target in @(
    (Join-Path $DistDir "CopimineLauncher.exe"),
    (Join-Path $DistDir "CopimineSetup-x64.exe"),
    (Join-Path $DistDir "Uninstall.exe"),
    "D:\Desktop\CopimineLauncher.exe"
  )) {
    Copy-Item $BuiltExe $target -Force
  }
  Write-Host "  Synced dist\ and D:\Desktop\CopimineLauncher.exe" -ForegroundColor Green
}

$LocalExe = Join-Path $Root "dist\CopimineLauncher.exe"
if (-not (Test-Path $LocalExe)) {
  throw "Launcher binary not found: $LocalExe (pass -Build to compile)"
}
$LocalSize = (Get-Item $LocalExe).Length
$LocalSha = (Get-FileHash $LocalExe -Algorithm SHA256).Hash.ToLower()
Write-Host "[2/4] Local EXE: $LocalSize bytes | SHA-256: $LocalSha" -ForegroundColor Cyan

# Use BindIp only when that local address is present
$UseBind = $false
if ($BindIp) {
  $addr = Get-NetIPAddress -IPAddress $BindIp -ErrorAction SilentlyContinue
  if ($addr) { $UseBind = $true }
}

$ScpArgs = @("-P", "$SshPort", "-o", "HostKeyAlias=$HostKeyAlias", "-o", "BatchMode=yes")
$SshArgs = @("-p", "$SshPort", "-o", "HostKeyAlias=$HostKeyAlias", "-o", "BatchMode=yes")
if ($UseBind) {
  $ScpArgs += @("-o", "BindAddress=$BindIp")
  $SshArgs += @("-o", "BindAddress=$BindIp")
}

$RemoteTmp = "/tmp/CopimineLauncher-$Version-upload.exe"
Write-Host "[3/4] Uploading to site & updating manifest + CopimineSetup-x64.exe..." -ForegroundColor Cyan
& scp @ScpArgs $LocalExe "${SshHost}:${RemoteTmp}"
if ($LASTEXITCODE -ne 0) { throw "scp upload failed ($LASTEXITCODE)" }

$LogB64 = [Convert]::ToBase64String([System.Text.Encoding]::UTF8.GetBytes($Changelog))
$RemoteCmd = "sudo -n /opt/copimine-site/.venv/bin/python /usr/local/bin/copimine-publish-launcher --file '$RemoteTmp' --version '$Version' --changelog-b64 '$LogB64' --mc-version '$McVersion' --loader-version '$LoaderVersion' ; rm -f '$RemoteTmp'"
$PubOut = & ssh @SshArgs $SshHost $RemoteCmd
if ($LASTEXITCODE -ne 0) { throw "Remote publish failed ($LASTEXITCODE): $PubOut" }
Write-Host "  $PubOut" -ForegroundColor Green

Write-Host "[4/4] Verifying live HTTPS manifest, installer, and torrent..." -ForegroundColor Cyan
$CurlArgs = @("-sSfL")
if ($UseBind) { $CurlArgs += @("--interface", $BindIp) }
$ManifestRaw = & curl.exe @CurlArgs "https://copimine.ru/api/v1/launcher/manifest"
$Manifest = $ManifestRaw | ConvertFrom-Json
if ($Manifest.launcher.sha256 -ne $LocalSha) {
  throw "Manifest SHA mismatch! live=$($Manifest.launcher.sha256) local=$LocalSha"
}
if ([int64]$Manifest.launcher.bytes -ne [int64]$LocalSize) {
  throw "Manifest size mismatch! live=$($Manifest.launcher.bytes) local=$LocalSize"
}
$TorrentUrl = "https://copimine.ru$($Manifest.launcher.torrentUrl)"
$SetupUrl = "https://copimine.ru/api/v1/launcher/files/launcher/CopimineSetup-x64.exe?v=$($LocalSha.Substring(0,8))"
$TCode = & curl.exe @CurlArgs -o NUL -w "%{http_code}" $TorrentUrl
$SHeaders = & curl.exe @CurlArgs -I $SetupUrl
$SLen = ($SHeaders | Select-String -Pattern "(?i)^content-length:\s*(\d+)").Matches.Groups[1].Value
if ($TCode -ne "200") { throw "Torrent HTTP $TCode at $TorrentUrl" }
if ($SLen -and ([int64]$SLen -ne [int64]$LocalSize)) {
  throw "Setup EXE size mismatch! live=$SLen local=$LocalSize"
}

Write-Host "DONE! Published v$Version ($($Manifest.launcher.file)) | Setup=$SLen B | Torrent=HTTP $TCode" -ForegroundColor Green
