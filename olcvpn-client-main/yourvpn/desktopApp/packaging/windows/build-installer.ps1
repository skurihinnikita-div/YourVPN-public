# Builds the multilingual (en/ru/zh/fa) Windows installer from the Compose app image.
#
# Run :desktopApp:createDistributable first - this only packages what it produced. See yourvpn.iss for
# why the installer is Inno Setup rather than jpackage's WiX/MSI wrapper.
#
# Kept strictly ASCII: Windows PowerShell 5.1 reads a BOM-less .ps1 as ANSI, so a stray em dash in a
# string literal breaks the parse.
#
#   powershell -File build-installer.ps1 [-Version 3.1.1] [-OutDir <dir>]

param(
    [string]$Version = "",
    [string]$AppDir  = "",
    [string]$OutDir  = "",
    # amd64 | arm64. Defaults to the machine building it, which is what createDistributable produced.
    [string]$Arch    = ""
)

$ErrorActionPreference = "Stop"
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$desktopApp = (Resolve-Path (Join-Path $here "..\..")).Path

if (-not $Version) {
    $props = Get-Content (Join-Path $desktopApp "..\gradle.properties")
    $Version = ($props | Where-Object { $_ -match '^olcbox\.version=' }) -replace '^olcbox\.version=', ''
}
if (-not $AppDir) { $AppDir = Join-Path $desktopApp "build\compose\binaries\main-release\app\your_vpn" }
if (-not $OutDir) { $OutDir = Join-Path $desktopApp "build\compose\binaries\main\exe" }
if (-not $Arch) {
    $Arch = if ($env:PROCESSOR_ARCHITECTURE -match 'ARM64') { "arm64" } else { "amd64" }
}
if ($Arch -ne "amd64" -and $Arch -ne "arm64") { throw "Unsupported -Arch '$Arch' (amd64|arm64)" }

# Guard against shipping an app image built for the other architecture: a mismatch only shows up at
# runtime. The cores live inside the desktopApp jar, so check the launcher's PE machine type instead
# (0xAA64 = ARM64, 0x8664 = x64).
if (-not (Test-Path (Join-Path $AppDir "your_vpn.exe"))) {
    throw "App image not found at $AppDir - run :desktopApp:createDistributable first"
}
$launcher = [IO.File]::ReadAllBytes((Join-Path $AppDir "your_vpn.exe"))
$peOff = [BitConverter]::ToInt32($launcher, 0x3C)
$machine = [BitConverter]::ToUInt16($launcher, $peOff + 4)
$expected = if ($Arch -eq "arm64") { 0xAA64 } else { 0x8664 }
if ($machine -ne $expected) {
    throw ("App image is 0x{0:X4} but -Arch is '{1}' (expected 0x{2:X4})" -f $machine, $Arch, $expected)
}

$iscc = @(
    "$env:LOCALAPPDATA\Programs\Inno Setup 6\ISCC.exe",
    "${env:ProgramFiles(x86)}\Inno Setup 6\ISCC.exe",
    "$env:ProgramFiles\Inno Setup 6\ISCC.exe"
) | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $iscc) { throw "ISCC.exe not found - install Inno Setup 6 (winget install JRSoftware.InnoSetup)" }

# Build the privileged service from Go when a toolchain is available (the release pipeline always has
# one); otherwise fall back to the committed windows-service\*.exe. sing-box.exe and wintun.dll are
# vendored engine/runtime files and are copied as-is either way. Output goes to a build\ subdirectory
# so the committed binaries stay pristine as the offline fallback (see yourvpn.iss ServiceDir).
$serviceSource = (Resolve-Path (Join-Path $desktopApp "..\windows-service")).Path
$serviceDir = $serviceSource
$go = Get-Command go.exe -ErrorAction SilentlyContinue
if ($go) {
    $serviceBuild = Join-Path $serviceSource "build"
    New-Item -ItemType Directory -Force $serviceBuild | Out-Null
    Write-Host "Building your_vpn_service.exe $Arch (version $Version) from Go"
    Push-Location $serviceSource
    try {
        $env:GOOS = "windows"
        $env:GOARCH = $Arch
        $env:CGO_ENABLED = "0"
        & $go.Source build -trimpath -ldflags "-s -w -X main.version=$Version" -o (Join-Path $serviceBuild "your_vpn_service.exe") .
        if ($LASTEXITCODE -ne 0) { throw "go build your_vpn_service failed with exit code $LASTEXITCODE" }
    } finally {
        Pop-Location
    }
    Copy-Item (Join-Path $serviceSource "sing-box.exe") $serviceBuild -Force
    Copy-Item (Join-Path $serviceSource "wintun.dll") $serviceBuild -Force
    $serviceDir = (Resolve-Path $serviceBuild).Path
} else {
    Write-Host "Go toolchain not found - using the committed windows-service binaries"
}

New-Item -ItemType Directory -Force $OutDir | Out-Null
Write-Host "Building your_vpn $Version $Arch installer from $AppDir"
& $iscc "/DAppVersion=$Version" "/DAppDir=$AppDir" "/DOutDir=$OutDir" "/DAppArch=$Arch" "/DServiceDir=$serviceDir" (Join-Path $here "yourvpn.iss")
if ($LASTEXITCODE -ne 0) { throw "ISCC failed with exit code $LASTEXITCODE" }

$suffix = if ($Arch -eq "arm64") { "arm64" } else { "x64" }
Write-Host "Installer: $(Join-Path $OutDir ("your_vpn-$Version-$suffix-installer.exe"))"
