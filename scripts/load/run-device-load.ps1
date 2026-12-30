#requires -Version 7.0
<#
.SYNOPSIS
    Seeded load run of the phone app's debug build on one connected phone or tablet (DEVINF-0145).

.DESCRIPTION
    Drives the app with adb monkey in batches until -Minutes have passed, in the asked orientation, and records
    build, duration, memory (PSS), frames (gfxinfo), crashes, ANRs and the exact command in result.json.
    Only a '.debug' package is accepted: monkey presses whatever it finds, delete buttons included.
    Run it only on a dedicated test device, never on one holding the owner's data, and take the lease first
    (device-lease.ps1 -Verb Claim -Id <serial>). The status shade is blocked for the run where the device allows it;
    rotation and stay-awake settings are put back at the end. Install the build under test before the run, or pass -Apk.

.EXAMPLE
    pwsh -NoProfile -File scripts/load/run-device-load.ps1 -Serial <serial> -Orientation portrait -Minutes 30

.NOTES
    Exit codes: 0 the run finished with no crash or ANR, 1 a crash or ANR of the app, 2 could not verify.
    The same -Seed and build send the same event streams, batch by batch; -Minutes only sets how many batches run.
    The run is also COULD NOT VERIFY when the display is not in the asked orientation after the app starts
    or when reading the crash buffer fails.
    Ported from StreamsPlayer_mob scripts/load/run-device-load.ps1 (STRMOB-0455).
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Serial,
    [Parameter(Mandatory)][ValidateSet('portrait', 'landscape')][string]$Orientation,
    [ValidateRange(1, 720)][int]$Minutes = 30,
    [int]$Seed = 145,
    [string]$Package = 'com.sza.deviceinfo.debug',
    [string]$Apk,
    [string]$OutDir,
    [ValidateRange(0, 100000)][int]$MaxBatches = 0
)

$ErrorActionPreference = 'Stop'
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'filedo-cli.ps1')

# The bytes Set-Content writes for piped lines: UTF-8 without a BOM, each line ended.
function Save-Line([string]$Path, [object[]]$Line) {
    Write-FileDoText -Path $Path -Text (-join ($Line | ForEach-Object { "$_$([Environment]::NewLine)" }))
}
$command = "pwsh -NoProfile -File scripts/load/run-device-load.ps1 -Serial $Serial -Orientation $Orientation -Minutes $Minutes -Seed $Seed -Package $Package"
if ($Apk) { $command += " -Apk $Apk" }
if ($MaxBatches -gt 0) { $command += " -MaxBatches $MaxBatches" }

function Stop-Load([string]$Message) {
    Write-Host "device-load: COULD NOT VERIFY ($Message)"
    exit 2
}

if ($Package -notlike '*.debug') { Stop-Load "refusing '$Package': only a .debug package is driven" }
$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
if (-not (Test-FileDoPath -Path $adb)) { $adb = (Get-Command adb).Source }

function Invoke-Adb { & $adb -s $Serial @args 2>&1 | ForEach-Object { "$_" } }
function Get-Setting([string]$Space, [string]$Name) { "$(Invoke-Adb shell settings get $Space $Name)".Trim() }
function Set-Setting([string]$Space, [string]$Name, [string]$Value) {
    if ($Value -eq 'null') { Invoke-Adb shell settings delete $Space $Name | Out-Null }
    else { Invoke-Adb shell settings put $Space $Name $Value | Out-Null }
}

if ("$(Invoke-Adb get-state)".Trim() -ne 'device') { Stop-Load "$Serial is not online" }
if ($Apk) {
    # -d allows installing the between-release sentinel versionCode over a newer .debug build on a test device.
    $installOutput = @(Invoke-Adb install -r -d $Apk)
    if ($installOutput -notcontains 'Success') {
        $detail = ($installOutput | Where-Object { $_ -and $_.Trim() } | Select-Object -Last 1)
        if ($detail) { Stop-Load "install of $Apk failed: $detail" }
        Stop-Load "install of $Apk failed"
    }
}
if (-not (@(Invoke-Adb shell pm path $Package) -match '^package:')) { Stop-Load "$Package is not installed on $Serial" }

# user_rotation counts from the natural orientation, which is landscape on some tablets.
if ("$(Invoke-Adb shell wm size)" -notmatch 'Physical size: (\d+)x(\d+)') { Stop-Load 'cannot read the screen size' }
$naturalPortrait = [int]$Matches[1] -lt [int]$Matches[2]
$rotation = if (($Orientation -eq 'portrait') -eq $naturalPortrait) { '0' } else { '1' }

if (-not $OutDir) {
    $OutDir = Join-Path $PSScriptRoot "../../temp/load/$(Get-Date -Format 'yyyyMMdd-HHmmss')-$Serial"
}
$OutDir = ConvertTo-FileDoFullPath $OutDir
New-FileDoDirectory -Path $OutDir | Out-Null

$versionName = "$(@(Invoke-Adb shell dumpsys package $Package) -match 'versionName=' | Select-Object -First 1)".Trim() -replace '^versionName='
$device = "$(Invoke-Adb shell getprop ro.product.model)".Trim()

$saved = @(
    @('system', 'accelerometer_rotation'), @('system', 'user_rotation'), @('global', 'stay_on_while_plugged_in')
) | ForEach-Object { , @($_[0], $_[1], (Get-Setting $_[0] $_[1])) }

$memory = [System.Collections.Generic.List[int]]::new()
$crashes = 0
$anrs = 0
$events = 0
$batches = 0
$incomplete = 0
$frames = $null
$janky = $null
$bufferRead = $false
$crashBufferExitCode = $null
$seconds = 0
$display = $null
$oriented = $false
$batchEvents = 250

try {
    Set-Setting system accelerometer_rotation 0
    Set-Setting system user_rotation $rotation
    Set-Setting global stay_on_while_plugged_in 7
    Invoke-Adb shell input keyevent KEYCODE_WAKEUP | Out-Null
    Invoke-Adb shell wm dismiss-keyguard | Out-Null
    Invoke-Adb shell cmd statusbar send-disable-flag statusbar-expansion | Out-Null
    Invoke-Adb shell am force-stop $Package | Out-Null
    $since = "$(Invoke-Adb shell "date '+%m-%d %H:%M:%S.000'")".Trim()
    Save-Line (Join-Path $OutDir 'start.txt') @(Invoke-Adb shell am start -W -n "$Package/com.sza.deviceinfo.MainActivity")
    Invoke-Adb shell dumpsys gfxinfo $Package reset | Out-Null
    if ("$(Invoke-Adb shell dumpsys window displays)" -match '\bcur=(\d+)x(\d+)') {
        $display = "$($Matches[1])x$($Matches[2])"
        $oriented = ([int]$Matches[1] -lt [int]$Matches[2]) -eq ($Orientation -eq 'portrait')
    }

    $clock = [Diagnostics.Stopwatch]::StartNew()
    do {
        $batches++
        $output = @(Invoke-Adb shell monkey -p $Package -s ($Seed + $batches - 1) --throttle 200 --pct-syskeys 0 --pct-rotation 0 --pct-appswitch 5 --pct-majornav 5 -v $batchEvents)
        Save-Line (Join-Path $OutDir "monkey-$batches.txt") $output
        $injected = [int]("$($output -match '^Events injected: \d+' | Select-Object -Last 1)" -replace '\D')
        $events += $injected
        $own = [regex]::Escape($Package)
        $crashes += @($output -match "^// CRASH: $own").Count
        $anrs += @($output -match "^// NOT RESPONDING: $own").Count
        if (-not ($output -match '^// Monkey finished') -or $injected -lt $batchEvents) { $incomplete++ }
        if ("$(Invoke-Adb shell dumpsys meminfo $Package)" -match 'TOTAL(?: PSS:)?\s+(\d+)') { $memory.Add([int]$Matches[1]) }
    } while ($clock.Elapsed.TotalMinutes -lt $Minutes -and ($MaxBatches -eq 0 -or $batches -lt $MaxBatches) -and ($crashes + $anrs) -eq 0 -and $incomplete -eq 0)
    $seconds = [int]$clock.Elapsed.TotalSeconds

    $gfx = @(Invoke-Adb shell dumpsys gfxinfo $Package)
    Save-Line (Join-Path $OutDir 'gfxinfo.txt') $gfx
    if ("$($gfx -match 'Total frames rendered:' | Select-Object -First 1)" -match '(\d+)') { $frames = [int]$Matches[1] }
    if ("$($gfx -match 'Janky frames:' | Select-Object -First 1)" -match ':\s*(\d+)') { $janky = [int]$Matches[1] }

    # A crash on a background thread can miss monkey's own report; the crash buffer does not.
    $buffer = @(Invoke-Adb logcat -b crash -d -T $since)
    $crashBufferExitCode = $LASTEXITCODE
    $bufferRead = (-not [string]::IsNullOrWhiteSpace($since)) -and ($crashBufferExitCode -eq 0)
    Save-Line (Join-Path $OutDir 'crash-buffer.txt') $buffer
    $fatal = @($buffer -match "Process: $([regex]::Escape($Package)),|>>> $([regex]::Escape($Package)) <<<").Count
    $crashes = [Math]::Max($crashes, $fatal)
}
finally {
    Invoke-Adb shell cmd statusbar send-disable-flag none | Out-Null
    Invoke-Adb shell am force-stop $Package | Out-Null
    foreach ($s in $saved) { Set-Setting $s[0] $s[1] $s[2] }
}

$code = if ($crashes + $anrs -gt 0) { 1 } elseif (-not $oriented -or $incomplete -gt 0 -or $memory.Count -eq 0 -or -not $frames -or -not $bufferRead) { 2 } else { 0 }
$result = [ordered]@{
    command             = $command
    exitCode            = $code
    serial              = $Serial
    device              = $device
    orientation         = $Orientation
    display             = $display
    package             = $Package
    build               = $versionName
    seconds             = $seconds
    events              = $events
    batches             = $batches
    incomplete          = $incomplete
    pssKib              = [ordered]@{
        first = if ($memory.Count) { $memory[0] }
        last  = if ($memory.Count) { $memory[-1] }
        peak  = if ($memory.Count) { ($memory | Measure-Object -Maximum).Maximum }
    }
    frames              = $frames
    jankyFrames         = $janky
    crashes             = $crashes
    anrs                = $anrs
    crashBufferRead     = $bufferRead
    crashBufferExitCode = $crashBufferExitCode
} | ConvertTo-Json
Save-Line (Join-Path $OutDir 'result.json') @($result)

$verdict = @('PASS', 'FAIL', 'COULD NOT VERIFY')[$code]
Write-Host "device-load: $verdict ($device $Orientation $display, ${seconds}s, events=$events, crashes=$crashes, anrs=$anrs, incomplete=$incomplete, crashBufferExit=$crashBufferExitCode) -> $(Join-Path $OutDir 'result.json')"
exit $code
