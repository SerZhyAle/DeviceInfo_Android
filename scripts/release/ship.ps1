#requires -Version 7.0
<#
.SYNOPSIS
    The ship step of a release (DEVINF-0128, docs/RELEASE.md step 9): GitHub Release, Google Play, changelog heading,
    release ledger and Play record, run only on the owner's order for the exact version.

.DESCRIPTION
    Reads the release folder (-ReleaseDir, default temp/release/<Version>) of publish-play-release.ps1. Its
    play-authorization.json is the order; a "ship" object in it names what the channel steps outside Play may use:

      "ship": {
        "apks": [ { "family": "phone", "file": "DeviceInfo_phone_<Version>.apk", "sha256": .. },
                  { "family": "wear",  "file": "DeviceInfo_wear_<Version>.apk",  "sha256": .. } ],
        "skip": []          any of changelog, github, play, ledger, sourceforge
      }

    Beside the publisher's files the folder holds the two APKs with their .sha256 files and github-notes.md.

      Plan   (default) judges every input offline, lists each step with its one-way marker and sends no request.
      Ship   -Execute -AuthorizationSha256 <hash>: GitHub Release of the existing tag v<Version> (ship never tags,
             commits or pushes), the changelog heading once a channel succeeded, publish-play-release.ps1 Publish and
             ReadBack with the publisher account's key set for this process only, then the ledger rows and the section
             8.2 row. Results are written to ship.json; a re-run skips what is recorded and never repeats a Play commit.

    SourceForge is the owner's step: import the release there, then re-run Ship with -SourceForgeConfirmed.

.EXAMPLE
    pwsh -NoProfile -File scripts/release/ship.ps1 -Version 2.61.2030.023
    pwsh -NoProfile -File scripts/release/ship.ps1 -Version 2.61.2030.023 -Mode Ship -Execute -AuthorizationSha256 <sha256>

.NOTES
    Exit codes: 0 done (Plan judged, or every step of the order succeeded), 1 a stop, a refusal or a failed step, 2 the
    run could not start, 3 an indeterminate Play commit: reconcile before any other release action.
#>
[CmdletBinding(PositionalBinding = $false)]
param(
    [ValidateSet('Plan', 'Ship')][string] $Mode = 'Plan',
    [string] $Version,
    [string] $ReleaseDir,
    [string] $AuthorizationSha256,
    [string] $ConsoleObservation,
    [switch] $SourceForgeConfirmed,
    [switch] $Execute
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'ShipRelease.ps1')

exit (Invoke-ShipMode -Mode $Mode -Version $Version -ReleaseDir $ReleaseDir -AuthorizationSha256 $AuthorizationSha256 `
        -ConsoleObservation $ConsoleObservation -SourceForgeConfirmed:$SourceForgeConfirmed -Execute:$Execute)
