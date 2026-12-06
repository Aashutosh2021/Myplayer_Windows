<#
.SYNOPSIS
  One-click Automatic Windows Installer & Updater for MyPlayer Desktop
  (Modeled after FilmCraft's Windows install policy & automatic self-update flow).

.DESCRIPTION
  - Checks GitHub Releases (Aashutosh2021/Myplayer_Windows) for the latest Windows .msi/.exe.
  - Detects any existing MyPlayer installation & remembered InstallDir (HKCU / HKLM).
  - Downloads and verifies the installer header (OLE MSI or MZ EXE).
  - Cleanly closes any running MyPlayer.exe instance.
  - Installs or upgrades MyPlayer silently (/qn /norestart) into the remembered folder & scope.
  - Automatically opens MyPlayer.exe once installation finishes.

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File packaging\windows\install-myplayer.ps1
  powershell -ExecutionPolicy Bypass -File packaging\windows\install-myplayer.ps1 -AllUsers
  powershell -ExecutionPolicy Bypass -File packaging\windows\install-myplayer.ps1 -IncludeBeta -NoLaunch
#>
param(
  [string] $Owner = 'Aashutosh2021',
  [string] $Repo = 'Myplayer_Windows',
  [switch] $AllUsers,
  [switch] $IncludeBeta,
  [switch] $NoLaunch,
  [string] $LocalInstallerPath = ''
)

$ErrorActionPreference = 'Stop'

function Write-Step([string]$msg) {
  Write-Host "==> $msg" -ForegroundColor Cyan
}

function Get-RememberedInstallContext {
  $hkcu = $null
  $hklm = $null
  try { $hkcu = (Get-ItemProperty -Path 'HKCU:\Software\MyPlayer' -Name 'InstallDir' -ErrorAction SilentlyContinue).InstallDir } catch {}
  try { $hklm = (Get-ItemProperty -Path 'HKLM:\Software\MyPlayer' -Name 'InstallDir' -ErrorAction SilentlyContinue).InstallDir } catch {}
  if (-not $hkcu) {
    try { $hkcu = (Get-ItemProperty -Path 'HKCU:\Software\Microsoft\Windows\CurrentVersion\App Paths\MyPlayer.exe' -Name 'Path' -ErrorAction SilentlyContinue).Path } catch {}
  }
  if (-not $hklm) {
    try { $hklm = (Get-ItemProperty -Path 'HKLM:\Software\Microsoft\Windows\CurrentVersion\App Paths\MyPlayer.exe' -Name 'Path' -ErrorAction SilentlyContinue).Path } catch {}
  }
  return @{
    UserDir    = $hkcu
    MachineDir = $hklm
  }
}

function Test-InstallerHeader([string]$Path) {
  if (-not (Test-Path -LiteralPath $Path)) { throw "Installer not found: $Path" }
  $bytes = [System.IO.File]::ReadAllBytes($Path)
  if ($bytes.Length -lt 256000) { throw "Installer appears incomplete ($($bytes.Length) bytes)." }
  if ($Path.ToLowerInvariant().EndsWith('.msi')) {
    if ($bytes[0] -ne 0xD0 -or $bytes[1] -ne 0xCF -or $bytes[2] -ne 0x11 -or $bytes[3] -ne 0xE0) {
      throw "Invalid MSI header in $Path"
    }
  } elseif ($Path.ToLowerInvariant().EndsWith('.exe')) {
    if ($bytes[0] -ne 0x4D -or $bytes[1] -ne 0x5A) {
      throw "Invalid EXE header in $Path"
    }
  }
}

function Resolve-MyPlayerExe([string]$PreferredDir) {
  $candidates = @()
  if ($PreferredDir) { $candidates += (Join-Path $PreferredDir 'MyPlayer.exe') }
  $ctx = Get-RememberedInstallContext
  if ($ctx.UserDir) { $candidates += (Join-Path $ctx.UserDir 'MyPlayer.exe') }
  if ($ctx.MachineDir) { $candidates += (Join-Path $ctx.MachineDir 'MyPlayer.exe') }
  if ($env:LOCALAPPDATA) {
    $candidates += (Join-Path $env:LOCALAPPDATA 'MyPlayer\MyPlayer.exe')
    $candidates += (Join-Path $env:LOCALAPPDATA 'Programs\MyPlayer\MyPlayer.exe')
  }
  if ($env:ProgramFiles) {
    $candidates += (Join-Path $env:ProgramFiles 'MyPlayer\MyPlayer.exe')
  }
  foreach ($c in ($candidates | Select-Object -Unique)) {
    if ($c -and (Test-Path -LiteralPath $c)) { return $c }
  }
  return $null
}

$ctx = Get-RememberedInstallContext
$useMachineScope = $AllUsers.IsPresent -or (-not $ctx.UserDir -and [bool]$ctx.MachineDir)
$existingDir = if ($useMachineScope) { $ctx.MachineDir } else { $ctx.UserDir }

$installerPath = $LocalInstallerPath
$tempDir = Join-Path ([System.IO.Path]::GetTempPath()) 'MyPlayer_AutoInstaller'
New-Item -ItemType Directory -Force -Path $tempDir | Out-Null

if (-not $installerPath) {
  Write-Step "Checking latest MyPlayer Windows release from github.com/$Owner/$Repo..."
  $headers = @{ 'Accept' = 'application/vnd.github+json'; 'User-Agent' = 'MyPlayer-Windows-AutoInstaller' }
  $releases = Invoke-RestMethod -Uri "https://api.github.com/repos/$Owner/$Repo/releases?per_page=15" -Headers $headers
  $release = $releases | Where-Object { -not $_.draft -and ($IncludeBeta -or -not $_.prerelease) } | Select-Object -First 1
  if (-not $release) { throw "No published release found for $Owner/$Repo." }

  $asset = $release.assets | Where-Object { $_.name -match '\.msi$' } | Select-Object -First 1
  if (-not $asset) { $asset = $release.assets | Where-Object { $_.name -match '\.exe$' } | Select-Object -First 1 }
  if (-not $asset) { throw "Release $($release.tag_name) has no .msi or .exe Windows installer asset." }

  $installerPath = Join-Path $tempDir $asset.name
  Write-Step "Downloading $($asset.name) ($($release.tag_name))..."
  Invoke-WebRequest -Uri $asset.browser_download_url -OutFile $installerPath -Headers @{ 'User-Agent' = 'MyPlayer-Windows-AutoInstaller' }
}

Write-Step "Verifying installer integrity..."
Test-InstallerHeader $installerPath

Write-Step "Closing any running MyPlayer instance..."
Get-Process -Name 'MyPlayer' -ErrorAction SilentlyContinue | ForEach-Object {
  try { $_.CloseMainWindow() | Out-Null } catch {}
}
Start-Sleep -Milliseconds 800
Get-Process -Name 'MyPlayer' -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue

$logPath = Join-Path $tempDir 'myplayer_silent_install.log'
Write-Step "Installing MyPlayer automatically (silent mode)..."
if ($installerPath.ToLowerInvariant().EndsWith('.msi')) {
  $msiArgs = @('/i', "`"$installerPath`"", '/qn', '/norestart', 'MSIFASTINSTALL=7', 'LAUNCH_APP_AFTER_INSTALL=0', '/L*V', "`"$logPath`"")
  if ($useMachineScope) { $msiArgs += 'ALLUSERS=1' }
  if ($existingDir) { $msiArgs += "INSTALLDIR=`"$existingDir`"" }
  if ($useMachineScope) {
    $proc = Start-Process -FilePath 'msiexec.exe' -ArgumentList $msiArgs -Verb RunAs -PassThru -Wait
  } else {
    $proc = Start-Process -FilePath 'msiexec.exe' -ArgumentList $msiArgs -WindowStyle Hidden -PassThru -Wait
  }
  if ($proc.ExitCode -ne 0 -and $proc.ExitCode -ne 3010) {
    throw "Silent MSI install failed with exit code $($proc.ExitCode). Check log: $logPath"
  }
} else {
  $exeArgs = @('/qn', '/norestart')
  if ($useMachineScope) {
    $proc = Start-Process -FilePath $installerPath -ArgumentList $exeArgs -Verb RunAs -PassThru -Wait
  } else {
    $proc = Start-Process -FilePath $installerPath -ArgumentList $exeArgs -WindowStyle Hidden -PassThru -Wait
  }
  if ($proc.ExitCode -ne 0 -and $proc.ExitCode -ne 3010) {
    throw "Silent EXE install failed with exit code $($proc.ExitCode)."
  }
}

Write-Step "MyPlayer installed successfully!"

if (-not $NoLaunch) {
  Start-Sleep -Milliseconds 600
  $exe = Resolve-MyPlayerExe $existingDir
  if ($exe) {
    Write-Step "Opening MyPlayer automatically ($exe)..."
    Start-Process -FilePath $exe -WorkingDirectory (Split-Path -Parent $exe)
  } else {
    Write-Warning "Installed, but could not locate MyPlayer.exe automatically. Launch it from the Start Menu."
  }
}
