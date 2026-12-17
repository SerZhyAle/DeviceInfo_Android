#requires -Version 7.0
<#
.SYNOPSIS
    Builds the debug APKs of DeviceInfo (phone store, phone restricted, wear) and copies them to the Google Drive work folder.

.DESCRIPTION
    Takes the Build lock of the canon's agent-lock library (another session may build at the same moment; the call
    waits for its turn), runs one Gradle invocation for the requested variants, then calls
    scripts/build/copy-apk.ps1, which puts the APKs into c:\GD\WORK\DeviceInfo under stable names and verifies each copy
    by SHA-256. The lock is held until the copy is done, so no other build replaces an output in between.

      variant     Gradle task                       output
      store       :phone:assembleStoreDebug         phone/build/outputs/apk/store/debug/phone-store-debug.apk
      restricted  :phone:assembleRestrictedDebug    phone/build/outputs/apk/restricted/debug/phone-restricted-debug.apk
      wear        :wear:assembleDebug               wear/build/outputs/apk/debug/wear-debug.apk

    Debug builds carry the non-releasable version sentinels of gradle.properties, which is what a sideload build
    should say about itself. A release package is never built or copied from here; the release flow is
    docs/RELEASE.md and runs on the owner's order only.

.PARAMETER Variant
    One or more of store, restricted, wear, all. Default: all.

.PARAMETER DriveDir
    Destination folder, passed to copy-apk.ps1 (default there: DEVICEINFO_SINK_DRIVE, then c:\GD\WORK\DeviceInfo).

.PARAMETER NoCopy
    Build only.

.PARAMETER DryRun
    Takes and releases the Build lock, prints the Gradle command and the copy plan, and runs neither the build nor
    the copy.

.EXAMPLE
    pwsh -NoProfile -File scripts/build/build-debug.ps1
    pwsh -NoProfile -File scripts/build/build-debug.ps1 -Variant wear
    pwsh -NoProfile -File scripts/build/build-debug.ps1 -NoCopy

.NOTES
    Exit codes: the Build lock's own (1 busy with fail-fast, 2 wait ran out, 3 broken JDK), 4 the harness or its lock
    library was not found, Gradle's exit code when the build fails, otherwise copy-apk.ps1's (0 or 1).
#>
[CmdletBinding()]
param(
    [ValidateSet('store', 'restricted', 'wear', 'all')][string[]]$Variant = @('all'),
    [string]$DriveDir,
    [switch]$NoCopy,
    [switch]$DryRun
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path

$tasks = [ordered]@{
    store      = ':phone:assembleStoreDebug'
    restricted = ':phone:assembleRestrictedDebug'
    wear       = ':wear:assembleDebug'
}
$wanted = if ($Variant -contains 'all') { @($tasks.Keys) } else { @($tasks.Keys | Where-Object { $Variant -contains $_ }) }
$gradleArgs = @($wanted | ForEach-Object { $tasks[$_] })

# The lock has to be taken in this process (a Build lock belongs to the process that holds it), so the library is
# dot-sourced here instead of being run through the harness forwarder.
. (Join-Path $PSScriptRoot '_common.ps1')
$lockLibrary = Get-LockLibraryPath
if (-not $lockLibrary) {
    Write-Host 'build-debug: locks/agent-lock.ps1 not found. Install the sza plugin (sza@sza-unified-rules) or set SZA_HARNESS_ROOT.' -ForegroundColor Red
    exit 4
}

$env:SZA_PROJECT_ROOT = $root
. $lockLibrary

Enter-BuildLockOrExit -Reason 'scripts/build/build-debug.ps1'
try {
    Push-Location -LiteralPath $root
    try {
        if ($DryRun) {
            Write-Host "build-debug: dry run - would run: .\gradlew.bat $($gradleArgs -join ' ')" -ForegroundColor Cyan
        }
        else {
            Write-Host "Building debug APKs [$($wanted -join ', ')].." -ForegroundColor Cyan
            & (Join-Path $root 'gradlew.bat') @gradleArgs
            if ($LASTEXITCODE -ne 0) {
                Write-Host "`nBuild failed (Gradle exit $LASTEXITCODE)." -ForegroundColor Red
                exit $LASTEXITCODE
            }
            Write-Host "`nBuild successful." -ForegroundColor Green
        }

        $ledgerTargets = @{
            store      = @{ Package = 'phone'; Flavor = 'store';      Artifact = 'phone/build/outputs/apk/store/debug/phone-store-debug.apk' }
            restricted = @{ Package = 'phone'; Flavor = 'restricted'; Artifact = 'phone/build/outputs/apk/restricted/debug/phone-restricted-debug.apk' }
            wear       = @{ Package = 'wear';  Flavor = 'default';    Artifact = 'wear/build/outputs/apk/debug/wear-debug.apk' }
        }
        $debugVersion = Get-DeviceInfoSentinelVersion -RepoRoot $root
        if (-not $debugVersion) { $debugVersion = 'unknown' }
        foreach ($v in $wanted) {
            $meta = $ledgerTargets[$v]
            Invoke-ReleaseLedgerBuild -RepoRoot $root -Package $meta.Package -Flavor $meta.Flavor -Kind 'debug' -Version $debugVersion -Artifact $meta.Artifact -DryRun:$DryRun
        }

        if ($NoCopy) { exit 0 }

        $copy = @{ Variant = $wanted }
        if ($PSBoundParameters.ContainsKey('DriveDir')) { $copy.DriveDir = $DriveDir }
        if ($DryRun) { $copy.DryRun = $true }
        & (Join-Path $PSScriptRoot 'copy-apk.ps1') @copy
        exit $LASTEXITCODE
    }
    finally {
        Pop-Location
    }
}
finally {
    Exit-AgentLock -Name Build
}
