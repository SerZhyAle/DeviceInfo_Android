#requires -Version 7.0
<#
.SYNOPSIS
    The guarded Play Developer API publisher of DeviceInfo (DEVINF-0063): one release of com.sza.deviceinfo, phone and
    watch bundles in one edit, committed once (GOOGLE-PLAY 0.4 rules 18, 19, 20, 22, 26, 28 and 29).

.DESCRIPTION
    Reads one release folder (-ReleaseDir, default temp/release/<Version>), written by the release flow:
      play-authorization.json   the owner's order for this exact release: applicationId, version, ownerOrder,
                                orderedOn, authorizedWrites (upload, commit), expectedPendingChanges, notes,
                                notesSha256 and artifacts[] { family, file, sha256, versionCode, track, status }
      preflight.json            the written pre-flight verdict: { version, verdict: "PASS", .. }
      play-upload-<family>.json the bundle gate's verdict, scripts/release/check-play-upload.ps1 -VerdictOut
      <notes>.json              { "en-US": .., "ru-RU": .., "uk": .. }, each within 500 characters
      <bundle>.aab              the signed bundles the authorization names
      console-observation.json  (Publish) what Publishing overview shows: applicationId, observedAt, inReview,
                                pendingChanges, consoleWritesQuiet; at most 15 minutes old, read again before the commit
    The accepted prior artifacts and the used version codes come from publishing/play/listing/PLAY_RELEASE_RECORD.md section 5. The
    service account key is the file named by SZA_PLAY_SERVICE_ACCOUNT_JSON, outside every repository; its content is
    read only by a live mode and is never printed or written.

      Plan      (default) the dry-run: judges every input offline and prints the batch. Sends no request.
      Publish   -Execute: one edit, every bundle uploaded and attached to its track with the notes, validated, then one
                commit with changesInReviewBehavior=ERROR_IF_IN_REVIEW; the held commit (changesNotSentForReview=true,
                same guard) only after the refusal that names that parameter; never a retry. Writes play-publish.json.
      ReadBack  -Execute: after the edit has ended, the configured tracks through a transient read edit (deleted at
                once) and the release lifecycle GET of each track. Writes play-readback.json. Review, Policy status,
                App content and public serving are not established here.

    A live mode needs -AuthorizationSha256 equal to the SHA-256 of play-authorization.json, so a changed record cannot
    run. In an agent shell (CLAUDECODE=1) it also needs DEVICEINFO_TIER=Release. Runs of the same application id are
    serialized by an operating-system lock in temp/play-lock; Console writes and the release-ledger probe are the
    release flow's side of rule 19. The Console steps (App content, Send for review, Publish) stay the owner's.

.EXAMPLE
    pwsh -NoProfile -File scripts/release/publish-play-release.ps1 -Version 2.61.1201.120
    pwsh -NoProfile -File scripts/release/publish-play-release.ps1 -Version 2.61.1201.120 -Mode Publish -Execute -AuthorizationSha256 <sha256>
    pwsh -NoProfile -File scripts/release/publish-play-release.ps1 -Version 2.61.1201.120 -Mode ReadBack -Execute -AuthorizationSha256 <sha256>

.NOTES
    Exit codes: 0 done (Plan judged, the batch committed once, read-back matches), 1 a stop, a refusal or a read-back
    mismatch, 2 the run could not start, 3 an indeterminate commit: reconcile with ReadBack before any other release
    action and never run Publish for this release again.
#>
[CmdletBinding(PositionalBinding = $false)]
param(
    [ValidateSet('Plan', 'Publish', 'ReadBack')][string] $Mode = 'Plan',
    [string] $Version,
    [string] $ReleaseDir,
    [string] $AuthorizationSha256,
    [string] $ConsoleObservation,
    [switch] $Execute
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'PlayPublisher.ps1')

if (-not $ReleaseDir) {
    if (-not $Version) {
        Write-Host 'publish-play-release: NOT STARTED - pass -Version <versionName> or -ReleaseDir <folder>'
        exit 2
    }
    $ReleaseDir = Join-Path $script:PlayRepoRoot "temp/release/$Version"
}

$code = Invoke-PlayPublisherMode -Mode $Mode -ReleaseDir $ReleaseDir -AuthorizationSha256 $AuthorizationSha256 `
    -ConsoleObservation $ConsoleObservation -Execute:$Execute
exit $code
