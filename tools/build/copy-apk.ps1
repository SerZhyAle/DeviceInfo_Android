#requires -Version 7.0
<#
.SYNOPSIS
    Copies the built debug APKs of DeviceInfo to the Google Drive work folder under stable names.

.DESCRIPTION
    Mirrors the convention of FastMediaSorter (c:\GD\WORK\FastMediaSorter\FastMediaSorter_<variant>_debug.apk):
    one product folder under c:\GD\WORK, unversioned file names, so a new build overwrites the previous copy
    instead of accumulating.

      variant     source (repository root relative)                                 file in the Drive folder
      store       phone/build/outputs/apk/store/debug/phone-store-debug.apk           DeviceInfo_phone_store_debug.apk
      restricted  phone/build/outputs/apk/restricted/debug/phone-restricted-debug.apk DeviceInfo_phone_restricted_debug.apk
      wear        wear/build/outputs/apk/debug/wear-debug.apk                         DeviceInfo_wear_debug.apk

    This script copies what is already built; it builds nothing (tools/build/build-debug.ps1 builds, then calls it).
    Every requested source is checked before the first copy, so the Drive folder never holds a mix of generations
    after a partial failure. Each copy is read back and compared by SHA-256 with its source.

    Destination, first match wins: -DriveDir, the environment variable DEVICEINFO_SINK_DRIVE, then the default
    c:\GD\WORK\DeviceInfo. A destination named explicitly (-DriveDir or the variable) is created when absent.
    The default is created only when its parent c:\GD\WORK exists; a machine without that folder has no Drive
    delivery target, and the copy is skipped with a warning (exit 0) rather than failing the caller.

.PARAMETER Variant
    One or more of store, restricted, wear, all. Default: all.

.PARAMETER DriveDir
    Destination folder.

.PARAMETER DryRun
    Prints the plan (sources, destinations, sizes) and copies nothing.

.EXAMPLE
    pwsh -NoProfile -File tools/build/copy-apk.ps1
    pwsh -NoProfile -File tools/build/copy-apk.ps1 -Variant wear
    pwsh -NoProfile -File tools/build/copy-apk.ps1 -DriveDir D:\scratch\apk -DryRun

.NOTES
    Exit codes: 0 every requested copy landed and matches its source, or the default Drive folder is not
    available on this machine and the copy was skipped; 1 a requested source is missing, or a copy failed or
    differs from its source; 2 the call shape is wrong.
#>
[CmdletBinding()]
param(
    [ValidateSet('store', 'restricted', 'wear', 'all')][string[]]$Variant = @('all'),
    [string]$DriveDir,
    [switch]$DryRun
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$defaultDriveDir = 'C:\GD\WORK\DeviceInfo'

# Ordered, so the report reads the same on every run.
$table = [ordered]@{
    store      = @{ Source = 'phone\build\outputs\apk\store\debug\phone-store-debug.apk';            Name = 'DeviceInfo_phone_store_debug.apk' }
    restricted = @{ Source = 'phone\build\outputs\apk\restricted\debug\phone-restricted-debug.apk';  Name = 'DeviceInfo_phone_restricted_debug.apk' }
    wear       = @{ Source = 'wear\build\outputs\apk\debug\wear-debug.apk';                          Name = 'DeviceInfo_wear_debug.apk' }
}

$wanted = if ($Variant -contains 'all') { @($table.Keys) } else { @($table.Keys | Where-Object { $Variant -contains $_ }) }

# Sources first: nothing is copied unless every requested one exists.
$plan = foreach ($key in $wanted) {
    $source = Join-Path $root $table[$key].Source
    [pscustomobject]@{ Variant = $key; Source = $source; Name = $table[$key].Name; Exists = (Test-Path -LiteralPath $source -PathType Leaf) }
}
$missing = @($plan | Where-Object { -not $_.Exists })
if ($missing.Count -gt 0) {
    foreach ($m in $missing) { Write-Host "copy-apk: not built - $($m.Source)" -ForegroundColor Red }
    Write-Host 'copy-apk: build first: pwsh -NoProfile -File tools/build/build-debug.ps1' -ForegroundColor Red
    exit 1
}

# Destination.
$explicit = $PSBoundParameters.ContainsKey('DriveDir') -or -not [string]::IsNullOrWhiteSpace($env:DEVICEINFO_SINK_DRIVE)
if ($PSBoundParameters.ContainsKey('DriveDir')) { $dest = $DriveDir }
elseif (-not [string]::IsNullOrWhiteSpace($env:DEVICEINFO_SINK_DRIVE)) { $dest = $env:DEVICEINFO_SINK_DRIVE }
else { $dest = $defaultDriveDir }

if (-not $explicit) {
    $parent = Split-Path -Parent $dest
    if (-not (Test-Path -LiteralPath $parent -PathType Container)) {
        Write-Host "copy-apk: $parent does not exist on this machine - Drive copy skipped." -ForegroundColor Yellow
        exit 0
    }
}

if ($DryRun) {
    Write-Host "copy-apk: dry run, destination $dest" -ForegroundColor Cyan
    foreach ($p in $plan) {
        $item = Get-Item -LiteralPath $p.Source
        Write-Host ("  {0,-10} {1,7:N2} MB  built {2:yyyy-MM-dd HH:mm:ss}  {3} -> {4}" -f $p.Variant, ($item.Length / 1MB), $item.LastWriteTime, $p.Source, $p.Name)
    }
    exit 0
}

try {
    if (-not (Test-Path -LiteralPath $dest -PathType Container)) { New-Item -ItemType Directory -Path $dest -ErrorAction Stop | Out-Null }
    $dest = (Resolve-Path -LiteralPath $dest).Path
}
catch {
    Write-Host "copy-apk: destination unavailable ($dest): $_" -ForegroundColor Red
    exit 1
}

$failed = $false
foreach ($p in $plan) {
    $target = Join-Path $dest $p.Name
    try {
        Copy-Item -LiteralPath $p.Source -Destination $target -Force -ErrorAction Stop
        $sourceHash = (Get-FileHash -LiteralPath $p.Source -Algorithm SHA256).Hash
        $targetHash = (Get-FileHash -LiteralPath $target -Algorithm SHA256).Hash
        if ($sourceHash -ne $targetHash) { throw "the copy differs from its source (SHA-256 $targetHash, expected $sourceHash)" }
        $item = Get-Item -LiteralPath $target
        $built = (Get-Item -LiteralPath $p.Source).LastWriteTime
        Write-Host ("Drive: {0}  ({1:N2} MB, built {2:yyyy-MM-dd HH:mm:ss})" -f $target, ($item.Length / 1MB), $built) -ForegroundColor Green
    }
    catch {
        Write-Host "copy-apk: $($p.Variant) failed: $_" -ForegroundColor Red
        $failed = $true
    }
}

if ($failed) { exit 1 }
exit 0
