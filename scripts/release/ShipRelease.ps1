# The one-way ship step of a DeviceInfo release (DEVINF-0128): GitHub Release, Google Play through the guarded
# publisher, the changelog heading, the release ledger and the Play record rows. SourceForge stays the owner's step.
# Dot-sourced by ship.ps1 (the entry) and test-ship.ps1 (the self-test); never run directly. It does none of the work
# the publisher, gh and the release-ledger harness script already do.
# The order is play-authorization.json, the publisher's own record, with one more object the publisher ignores:
#   "ship": { "apks": [ { "family": "phone"|"wear", "file": .., "sha256": .. } ], "skip": [ <step>.. ] }
# Seams for the self-test: $script:ShipRoot, $script:ShipChangelogPath, $script:ShipKeyPath, $script:ShipGh,
# $script:ShipPlay, $script:ShipLedger, and the publisher's own seams.

. (Join-Path $PSScriptRoot 'PlayPublisher.ps1')

$script:ShipRepo = 'SerZhyAle/DeviceInfo_Android'
$script:ShipSteps = @('changelog', 'github', 'play', 'ledger', 'sourceforge')
$script:ShipStoreUrl = 'https://play.google.com/store/apps/details?id=com.sza.deviceinfo'
$script:ShipMirrorUrl = 'https://sourceforge.net/projects/deviceinfo-android/files'
$script:ShipNote = 'These APKs are signed with the upload key: they are not signature-compatible with the Google Play install, so they do not update it and it does not update them.'
if (-not $script:ShipRoot) { $script:ShipRoot = $script:PlayRepoRoot }
if (-not $script:ShipChangelogPath) { $script:ShipChangelogPath = Join-Path $script:ShipRoot 'CHANGELOG.md' }
if (-not $script:ShipKeyPath) { $script:ShipKeyPath = Join-Path $HOME '.sza/secrets/play-publisher.json' }

if (-not $script:ShipGh) {
    $script:ShipGh = {
        param([string[]] $GhArgs)
        if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { return [pscustomobject]@{ Code = 127; Output = 'gh is not on PATH' } }
        $out = & gh @GhArgs 2>&1 | Out-String
        return [pscustomobject]@{ Code = $LASTEXITCODE; Output = $out }
    }
}
if (-not $script:ShipPlay) {
    $script:ShipPlay = {
        param([string] $Mode, [string] $Dir, [string] $Sha, [string] $Observation)
        $call = @('-NoProfile', '-File', (Join-Path $script:ShipRoot 'scripts/release/publish-play-release.ps1'),
            '-ReleaseDir', $Dir, '-Mode', $Mode, '-Execute', '-AuthorizationSha256', $Sha)
        if ($Observation) { $call += @('-ConsoleObservation', $Observation) }
        & pwsh @call | Out-Host
        return $LASTEXITCODE
    }
}
if (-not $script:ShipLedger) {
    $script:ShipLedger = {
        param([string[]] $LedgerArgs)
        & pwsh -NoProfile -File (Join-Path $script:ShipRoot 'scripts/harness.ps1') releases/release-ledger @LedgerArgs | Out-Host
        return $LASTEXITCODE
    }
}

# --- state: ship.json in the release folder --------------------------------------------------------------------------

function Read-ShipState([string] $ReleaseDir, [string] $Version) {
    $state = [ordered]@{ version = $Version; authorizationSha256 = $null; updatedAt = $null; channels = [ordered]@{}; ledger = @() }
    $path = Join-Path $ReleaseDir 'ship.json'
    if (-not (Test-FileDoPath -Path $path -PathType Leaf)) { return $state }
    $was = Read-PlayJsonFile $path 'the ship record (ship.json)'
    if ((Get-PlayProp $was 'version') -ne $Version) { Stop-Play 'ship-record' "ship.json records version $(Get-PlayProp $was 'version'), not $Version" }
    foreach ($p in @((Get-PlayProp $was 'channels').PSObject.Properties)) { $state.channels[$p.Name] = $p.Value }
    $state.ledger = @(@(Get-PlayProp $was 'ledger') | Where-Object { $_ })
    return $state
}

function Save-ShipState($Ship) {
    $Ship.state.authorizationSha256 = $Ship.plan.authorizationSha256
    $Ship.state.updatedAt = (Get-PlayNow).ToString('o')
    $null = Write-PlayRecordFile $Ship.dir 'ship.json' $Ship.state
}

function Get-ShipResult($State, [string] $Step) { return [string](Get-PlayProp $State.channels[$Step] 'state') }

function Test-ShipGitHubDone($State) { return (Get-ShipResult $State 'github') -in 'created', 'present' }

# --- judging ---------------------------------------------------------------------------------------------------------

# The two upload-key APKs, bound by the order as the bundles are, each with its .sha256 file beside it.
function Resolve-ShipApks([string] $ReleaseDir, [string] $Version, $Order) {
    $listed = @(@(Get-PlayProp $Order 'apks') | Where-Object { $null -ne $_ })
    foreach ($family in 'phone', 'wear') {
        $rows = @($listed | Where-Object { (Get-PlayProp $_ 'family') -ceq $family })
        if ($rows.Count -ne 1) { Stop-Play 'ship-order' "ship.apks must list exactly one $family APK" }
        $name = [string](Get-PlayProp $rows[0] 'file')
        if ($name -cne "DeviceInfo_${family}_$Version.apk") { Stop-Play 'ship-order' "the $family APK of $Version is DeviceInfo_${family}_$Version.apk, the order names '$name'" }
        $file = Resolve-PlayReleaseFile $ReleaseDir $name "the $family APK"
        if (-not (Test-FileDoPath -Path $file -PathType Leaf)) { Stop-Play 'artifact-missing' "$name is not in the release folder" }
        $sha = Get-PlayFileSha256 $file
        if ($sha -ne ([string](Get-PlayProp $rows[0] 'sha256')).ToLowerInvariant()) { Stop-Play 'artifact-mismatch' "$name differs from the authorized SHA-256" }
        $sumFile = "$file.sha256"
        if (-not (Test-FileDoPath -Path $sumFile -PathType Leaf)) { Stop-Play 'artifact-missing' "$name.sha256 is not in the release folder" }
        if (((Read-FileDoText -Path $sumFile) -split '\s+')[0] -ne $sha) { Stop-Play 'artifact-mismatch' "$name.sha256 does not hold the hash of $name" }
        [pscustomobject]@{ family = $family; name = $name; file = $file; sha256 = $sha }
    }
}

# 'present' when the version already has its heading, 'ready' when [Unreleased] holds entries to move; else a stop.
function Get-ShipChangelogState([string] $Version) {
    if (-not (Test-FileDoPath -Path $script:ShipChangelogPath -PathType Leaf)) { Stop-Play 'changelog' 'CHANGELOG.md is missing' }
    $text = Read-FileDoText -Path ($script:ShipChangelogPath)
    if ($text -match "(?m)^## \[$([regex]::Escape($Version))\]") { return 'present' }
    $m = [regex]::Match($text, '(?ms)^## \[Unreleased\][ \t]*\r?$(.*?)(?=^## \[|\z)')
    if (-not $m.Success -or $m.Groups[1].Value -notmatch '(?m)^\s*- ') { Stop-Play 'changelog' "CHANGELOG.md has neither a [$Version] heading nor entries under [Unreleased]" }
    return 'ready'
}

# Judges every input of the ship step offline. A Play result already recorded for this very order is not judged again:
# the release record may by then hold this release's own codes, which the publisher's version-code guard refuses.
function Resolve-ShipRelease([string] $ReleaseDir, [string] $Version) {
    if (-not (Test-FileDoPath -Path $ReleaseDir -PathType Container)) { Stop-Play 'input-missing' "the release folder is missing ($ReleaseDir)" }
    $dir = [IO.Path]::GetFullPath($ReleaseDir)
    $authPath = Join-Path $dir 'play-authorization.json'
    $auth = Read-PlayJsonFile $authPath 'the authorization record (play-authorization.json)'
    $authorized = [string](Get-PlayProp $auth 'version')
    if ($authorized -cne $Version) { Stop-Play 'version' "the order authorizes $authorized, not $Version" }
    if ([string]::IsNullOrWhiteSpace([string](Get-PlayProp $auth 'ownerOrder'))) { Stop-Play 'no-order' 'the authorization carries no owner order for this exact release' }
    $sha = Get-PlayFileSha256 $authPath
    $state = Read-ShipState $dir $Version
    $played = (Get-ShipResult $state 'play') -eq 'done' -and (Get-PlayProp $state.channels['play'] 'authorizationSha256') -eq $sha
    $preflight = Read-PlayJsonFile (Join-Path $dir 'preflight.json') 'the written pre-flight verdict (preflight.json)'
    if ((Get-PlayProp $preflight 'version') -ne $Version -or (Get-PlayProp $preflight 'verdict') -cne 'PASS') { Stop-Play 'no-preflight-pass' "no written pre-flight PASS names $Version" }
    $plan = if ($played) {
        [pscustomobject]@{
            version = $Version; releaseDir = $dir; authorizationSha256 = $sha; orderedOn = [string](Get-PlayProp $auth 'orderedOn')
            artifacts = @(Get-PlayProp $auth 'artifacts'); applicationId = $script:PlayApplicationId
        }
    }
    else { Resolve-PlayRelease $dir }

    $order = Get-PlayProp $auth 'ship'
    if ($null -eq $order) { Stop-Play 'ship-order' 'the authorization has no "ship" object: the order covers no channel step' }
    $skip = @(@(Get-PlayProp $order 'skip') | Where-Object { $_ } | ForEach-Object { [string]$_ })
    foreach ($s in $skip) { if ($script:ShipSteps -cnotcontains $s) { Stop-Play 'ship-order' "ship.skip names an unknown step '$s' (one of $($script:ShipSteps -join ', '))" } }

    $apks = @(); $notes = $null
    if ($skip -cnotcontains 'github' -and -not (Test-ShipGitHubDone $state)) {
        $apks = @(Resolve-ShipApks $dir $Version $order)
        $notes = Join-Path $dir 'github-notes.md'
        if (-not (Test-FileDoPath -Path $notes -PathType Leaf) -or [string]::IsNullOrWhiteSpace((Read-FileDoText -Path $notes))) {
            Stop-Play 'input-missing' 'the GitHub Release notes are missing (github-notes.md)'
        }
    }
    if ($skip -cnotcontains 'changelog') { $null = Get-ShipChangelogState $Version }
    if ($skip -cnotcontains 'play' -and -not $played) {
        if (-not (Test-FileDoPath -Path $script:ShipKeyPath -PathType Leaf)) { Stop-Play 'key-missing' "the publisher key file is missing ($($script:ShipKeyPath))" }
        if (Test-PlayInsideRepository ([IO.Path]::GetFullPath($script:ShipKeyPath))) { Stop-Play 'key-location' 'the publisher key sits inside a repository' }
    }
    return [pscustomobject]@{ dir = $dir; plan = $plan; skip = $skip; apks = $apks; notes = $notes; state = $state }
}

# The listing of Plan mode: every step in order with what kind of write it is.
function Write-ShipPlan($Ship) {
    $v = $Ship.plan.version
    $batch = (@($Ship.plan.artifacts) | ForEach-Object { "$($_.family) $($_.versionCode) -> $($_.track) [$($_.status)]" }) -join '; '
    $rows = @(
        @('changelog', 'local edit', "move [Unreleased] under [$v] after the first channel succeeds"),
        @('github', 'ONE-WAY', "release v$v of $($script:ShipRepo) (existing tag): the phone and watch APKs and their .sha256 files"),
        @('play', 'ONE-WAY', "publish-play-release.ps1 Publish, then ReadBack: $batch"),
        @('ledger', 'append-only', 'release ledger rows of the steps that succeeded and the Play record section 5 and 8.2 rows'),
        @('sourceforge', 'OWNER STEP', "import v$v to $($script:ShipMirrorUrl)/, hash each APK against its .sha256, then re-run with -SourceForgeConfirmed"))
    Write-Host "SHIP PLAN $v (authorization sha256 $($Ship.plan.authorizationSha256))"
    $n = 0
    foreach ($row in $rows) {
        $n++
        $note = if ($Ship.skip -ccontains $row[0]) { ' - skipped by the order' }
        elseif ((Get-ShipResult $Ship.state $row[0]) -in 'created', 'present', 'done', 'moved', 'confirmed') { ' - already recorded in ship.json' }
        else { '' }
        Write-Host ('  {0}. {1,-11} [{2}] {3}{4}' -f $n, $row[0], $row[1], $row[2], $note)
    }
}

# --- the channel steps -----------------------------------------------------------------------------------------------

# Step 1, run after a channel succeeded: the entries of [Unreleased] go under the version; line endings are kept.
function Invoke-ShipChangelog($Ship) {
    if ($Ship.skip -ccontains 'changelog' -or (Get-ShipResult $Ship.state 'changelog') -in 'moved', 'present') { return }
    $result = Get-ShipChangelogState $Ship.plan.version
    if ($result -eq 'ready') {
        $text = Read-FileDoText -Path ($script:ShipChangelogPath)
        $m = [regex]::Match($text, '(?m)^## \[Unreleased\][ \t]*(\r?\n)')
        $nl = $m.Groups[1].Value
        $head = "$nl## [$($Ship.plan.version)] - $((Get-PlayNow).ToString('yyyy-MM-dd'))$nl"
        Write-FileDoText -Path $script:ShipChangelogPath -Text $text.Insert($m.Index + $m.Length, $head)
        $result = 'moved'
    }
    $Ship.state.channels['changelog'] = [ordered]@{ state = $result }
    Save-ShipState $Ship
    Write-Host "  changelog: $result"
}

# Step 2. An existing release is accepted only when it is published with exactly these four files; nothing is overwritten.
function Invoke-ShipGitHub($Ship) {
    $tag = "v$($Ship.plan.version)"
    $files = @($Ship.apks | ForEach-Object { $_.file; "$($_.file).sha256" })
    $view = & $script:ShipGh @('release', 'view', $tag, '-R', $script:ShipRepo, '--json', 'isDraft,url,assets')
    if ($view.Code -eq 0) {
        try { $release = $view.Output | ConvertFrom-Json } catch { Stop-Play 'github-unreadable' "gh release view $tag answered no JSON" }
        $assets = @(Get-PlayProp $release 'assets')
        $same = (Get-PlayProp $release 'isDraft') -ne $true -and $assets.Count -eq $files.Count
        foreach ($f in $files) {
            $asset = $assets | Where-Object { (Get-PlayProp $_ 'name') -ceq (Split-Path -Leaf $f) } | Select-Object -First 1
            $digest = [string](Get-PlayProp $asset 'digest')
            if ($null -eq $asset -or ($digest -and $digest -ne "sha256:$(Get-PlayFileSha256 $f)")) { $same = $false }
        }
        if (-not $same) { Stop-Play 'github-conflict' "release $tag exists and differs from the authorized files: reconcile it by hand" }
        $result = 'present'; $url = [string](Get-PlayProp $release 'url')
    }
    elseif ($view.Output -match 'release not found') {
        $body = (Read-FileDoText -Path $Ship.notes).TrimEnd()
        if ($body -notmatch 'signature-compatible') { $body += "`n`n$($script:ShipNote)" }
        $bodyPath = Join-Path $Ship.dir 'github-release-body.md'
        Write-FileDoText -Path $bodyPath -Text ($body + [Environment]::NewLine)
        $made = & $script:ShipGh (@('release', 'create', $tag) + $files + @('-R', $script:ShipRepo, '--verify-tag', '--title', "DeviceInfo $($Ship.plan.version)", '--notes-file', $bodyPath))
        if ($made.Code -ne 0) { Stop-Play 'github-refused' "gh release create $tag exited $($made.Code): $(([string]$made.Output).Trim())" }
        $result = 'created'; $url = "https://github.com/$($script:ShipRepo)/releases/tag/$tag"
    }
    else { Stop-Play 'github-unreadable' "gh release view $tag exited $($view.Code): $(([string]$view.Output).Trim())" }
    $Ship.state.channels['github'] = [ordered]@{ state = $result; url = $url }
    Save-ShipState $Ship
    Write-Host "  github: $result $url"
}

# Step 3. Publish runs at most once: a committed, indeterminate or interrupted publish goes to ReadBack alone.
# Returns 0, 1, 2 or 3 as the publisher does.
function Invoke-ShipPlay($Ship, [string] $Observation) {
    $recordPath = Join-Path $Ship.dir 'play-publish.json'
    $getOutcome = { if (Test-FileDoPath -Path $recordPath) { [string](Get-PlayProp (Read-PlayJsonFile $recordPath 'the publish record') 'outcome') } else { '' } }
    $sha = $Ship.plan.authorizationSha256
    $outcome = & $getOutcome
    $was = Get-ShipResult $Ship.state 'play'
    $set = { param($s) $Ship.state.channels['play'] = [ordered]@{ state = $s; authorizationSha256 = $sha; outcome = $outcome }; Save-ShipState $Ship }
    $savedKey = $env:SZA_PLAY_SERVICE_ACCOUNT_JSON
    try {
        $env:SZA_PLAY_SERVICE_ACCOUNT_JSON = $script:ShipKeyPath
        if ($outcome -notlike 'committed-*' -and $outcome -ne 'indeterminate' -and $was -notin 'publish-started', 'indeterminate', 'committed') {
            & $set 'publish-started'
            $code = & $script:ShipPlay 'Publish' $Ship.dir $sha $Observation
            $outcome = & $getOutcome
            # An exit code the publisher does not document (a killed process) proves nothing about the commit.
            if ($code -notin 0, 1, 2 -or $outcome -eq 'indeterminate') {
                & $set 'indeterminate'
                Write-Host '  play: INDETERMINATE commit; re-run ship to read it back, Publish is not repeated'
                return 3
            }
            if ($code -ne 0) { & $set 'failed'; Write-Host "  play: Publish exited $code"; return $code }
        }
        $back = & $script:ShipPlay 'ReadBack' $Ship.dir $sha ''
    }
    finally { $env:SZA_PLAY_SERVICE_ACCOUNT_JSON = $savedKey }
    if ($back -eq 0) { & $set 'done'; Write-Host '  play: done (read back)'; return 0 }
    if ($outcome -like 'committed-*') { & $set 'committed'; Write-Host "  play: committed, ReadBack exited $back; re-run ship to read it back again"; return 1 }
    & $set 'indeterminate'
    Write-Host "  play: the commit is not confirmed (ReadBack exited $back); reconcile in Publishing overview, Publish is not repeated"
    return 3
}

# One ledger event per channel key and release; a recorded key is never written twice.
function Add-ShipLedgerRow($Ship, [string] $Verb, [string] $Key, [string] $State, [string] $Ref, [string] $Url) {
    if ($Ship.state.ledger -ccontains $Key) { return 0 }
    $code = & $script:ShipLedger @($Verb, '-Key', $Key, '-Version', $Ship.plan.version, '-State', $State, '-Ref', $Ref, '-Url', $Url)
    if ($code -ne 0) { Write-Host "  ledger: $Key was not recorded (exit $code)"; return 1 }
    $Ship.state.ledger = @($Ship.state.ledger) + $Key
    Save-ShipState $Ship
    return 0
}

# The publisher's own row, appended to the section 8.2 table of the release record (the empty "- | -" row gives way).
function Add-ShipRecordRow($Ship) {
    if ((Get-ShipResult $Ship.state 'record') -eq 'done') { return }
    $publishPath = Join-Path $Ship.dir 'play-publish.json'
    $publish = if (Test-FileDoPath -Path $publishPath) { Read-PlayJsonFile $publishPath 'the publish record' }
    $seen = Get-PlayProp (Get-PlayProp $publish 'observationBeforeCommit') 'observedAt'
    if ($seen -is [datetime]) { $publish.observationBeforeCommit.observedAt = $seen.ToString('o') }
    $row = Format-PlayRecordRow $Ship.plan $publish (Read-PlayJsonFile (Join-Path $Ship.dir 'play-readback.json') 'the read-back record')
    $text = Read-FileDoText -Path ($script:PlayRecordPath)
    $nl = if ($text.Contains("`r`n")) { "`r`n" } else { "`n" }
    $lines = [System.Collections.Generic.List[string]]::new([string[]]($text -split "`r?`n"))
    $inSection = $false; $last = -1; $held = $false
    for ($i = 0; $i -lt $lines.Count; $i++) {
        if ($lines[$i] -match '^##') { $inSection = $lines[$i] -match '^###\s+8\.2\b'; continue }
        if (-not $inSection -or -not $lines[$i].StartsWith('|')) { continue }
        $last = $i
        if ($lines[$i].StartsWith("| ``$($Ship.plan.version)`` | $($Ship.plan.orderedOn) |")) { $held = $true }
    }
    if ($last -lt 0) { Write-Host "  record: section 8.2 table not found; add the row by hand: $row"; return }
    if (-not $held) {
        if ($lines[$last] -match '^\|(\s*-\s*\|)+\s*$') { $lines[$last] = $row } else { $lines.Insert($last + 1, $row) }
        Write-FileDoText -Path $script:PlayRecordPath -Text ($lines -join $nl)
    }
    $Ship.state.channels['record'] = [ordered]@{ state = 'done' }
    Save-ShipState $Ship
}

# One section 5 bundle row per artifact of a read-back release, facts from its bundle gate verdict
# (play-upload-<family>.json): the next release's reach and version-code gates take these rows as their baseline.
# Returns 1 when a row is still owed; a re-run tries it again.
function Add-ShipBundleRows($Ship) {
    if ((Get-ShipResult $Ship.state 'bundles') -eq 'done') { return 0 }
    $version = $Ship.plan.version
    $text = Read-FileDoText -Path ($script:PlayRecordPath)
    $nl = if ($text.Contains("`r`n")) { "`r`n" } else { "`n" }
    $lines = [System.Collections.Generic.List[string]]::new([string[]]($text -split "`r?`n"))
    $cell = { param($items) $all = @($items | Where-Object { $_ }); if ($all.Count) { ($all | ForEach-Object { "``$_``" }) -join ', ' } else { '(none)' } }
    $owed = 0; $added = 0
    foreach ($a in @($Ship.plan.artifacts)) {
        $inSection = $false; $last = -1; $held = $false
        for ($i = 0; $i -lt $lines.Count; $i++) {
            if ($lines[$i] -match '^##\s') { $inSection = $lines[$i] -match '^##\s+5\.'; continue }
            if (-not $inSection -or -not $lines[$i].StartsWith('|')) { continue }
            $last = $i
            if ($lines[$i].StartsWith("| ``$version`` | $($a.family) |")) { $held = $true }
        }
        if ($held) { continue }
        $path = Join-Path $Ship.dir "play-upload-$($a.family).json"
        $v = if (Test-FileDoPath -Path $path -PathType Leaf) { try { Read-FileDoText -Path $path | ConvertFrom-Json } catch { $null } }
        $sha = ([string]$a.sha256).ToUpperInvariant()
        $same = $sha.Length -eq 64 -and (Get-PlayProp $v 'verdict') -ceq 'PASS' -and (Get-PlayProp $v 'versionName') -eq $version -and
            [long](Get-PlayProp $v 'versionCode') -eq [long]$a.versionCode -and ([string](Get-PlayProp $v 'sha256')) -eq $sha
        if ($last -lt 0 -or -not $same) {
            Write-Host "  record: no section 5 row for the $($a.family) bundle $($a.versionCode) (play-upload-$($a.family).json or the table is missing or differs); add the row by hand"
            $owed = 1; continue
        }
        $fgs = Get-PlayProp (Get-PlayProp $v 'foregroundService') 'items'
        $row = "| ``$version`` | $($a.family) | ``$($a.versionCode)`` | ``$($a.track)`` | ``$($sha.Substring(0, 8))..$($sha.Substring(59))`` | " +
            "$(Get-PlayProp $v 'minSdk') | $(Get-PlayProp $v 'targetSdk') | $(& $cell (Get-PlayProp $v 'requiredFeatures')) | $(& $cell (Get-PlayProp $v 'abis')) | $(& $cell $fgs) |"
        $lines.Insert($last + 1, $row)
        $added++
    }
    if ($added) { Write-FileDoText -Path $script:PlayRecordPath -Text ($lines -join $nl) }
    if (-not $owed) {
        $Ship.state.channels['bundles'] = [ordered]@{ state = 'done' }
        Save-ShipState $Ship
    }
    return $owed
}

# Step 4: what succeeded is recorded, whatever else failed.
function Invoke-ShipLedger($Ship) {
    if ($Ship.skip -ccontains 'ledger') { return 0 }
    $v = $Ship.plan.version
    $failed = 0
    if (Test-ShipGitHubDone $Ship.state) {
        foreach ($family in 'phone', 'wear') { $failed += Add-ShipLedgerRow $Ship 'publish' "github-$family" 'live' "v$v" ([string](Get-PlayProp $Ship.state.channels['github'] 'url')) }
    }
    if ((Get-ShipResult $Ship.state 'play') -eq 'done') {
        foreach ($a in @($Ship.plan.artifacts)) {
            $track = ([string]$a.track) -replace '^wear:', ''
            if ($track -notin 'internal', 'production') { Write-Host "  ledger: no channel key for track $($a.track); record it by hand"; continue }
            $state = if ($a.status -eq 'draft') { 'pending' } else { 'submitted' }
            $failed += Add-ShipLedgerRow $Ship 'publish' "play-$($a.family)-$track" $state ([string]$a.versionCode) $script:ShipStoreUrl
        }
        $failed += Add-ShipBundleRows $Ship
        Add-ShipRecordRow $Ship
    }
    if ((Get-ShipResult $Ship.state 'sourceforge') -eq 'confirmed') {
        foreach ($family in 'phone', 'wear') { $failed += Add-ShipLedgerRow $Ship 'confirm' "sourceforge-$family" 'live' "v$v" "$($script:ShipMirrorUrl)/v$v/" }
    }
    return [int]($failed -gt 0)
}

# --- the whole run ---------------------------------------------------------------------------------------------------

# Exit code: 0 done, 1 a stop, a refusal or a failed step, 2 the run could not start, 3 an indeterminate commit.
function Invoke-ShipMode {
    param(
        [ValidateSet('Plan', 'Ship')][string] $Mode = 'Plan',
        [string] $Version,
        [string] $ReleaseDir,
        [string] $AuthorizationSha256,
        [string] $ConsoleObservation,
        [switch] $SourceForgeConfirmed,
        [switch] $Execute
    )
    if (-not $Version) { Write-Host "SHIP ${Mode}: NOT STARTED - pass -Version <versionName>"; return 2 }
    if (-not $ReleaseDir) { $ReleaseDir = Join-Path $script:ShipRoot "temp/release/$Version" }
    $ship = $null
    $exit = 0
    try {
        $ship = Resolve-ShipRelease $ReleaseDir $Version
        Write-ShipPlan $ship
        if ($Mode -eq 'Plan') { Write-Host 'SHIP PLAN: PASS (offline; no request sent)'; return 0 }

        if (-not $Execute) { Write-Host 'SHIP Ship: NOT STARTED - it publishes; add -Execute only on the owner''s order for this exact release'; return 2 }
        if ($env:CLAUDECODE -eq '1' -and $env:DEVICEINFO_TIER -ne 'Release') { Write-Host 'SHIP Ship: NOT STARTED - an agent shell runs it only with DEVICEINFO_TIER=Release on the owner''s order'; return 2 }
        if (-not $AuthorizationSha256 -or $AuthorizationSha256.ToLowerInvariant() -ne $ship.plan.authorizationSha256) {
            Write-Host 'SHIP Ship: NOT STARTED - -AuthorizationSha256 does not equal the hash of play-authorization.json'; return 2
        }
        $runPlay = $ship.skip -cnotcontains 'play' -and (Get-ShipResult $ship.state 'play') -ne 'done'
        # A stale or missing Console observation stops the run before the first write of any channel.
        $publishRecord = Join-Path $ship.dir 'play-publish.json'
        $sent = (Test-FileDoPath -Path $publishRecord) -and ([string](Get-PlayProp (Read-PlayJsonFile $publishRecord 'the publish record') 'outcome')) -match '^(committed-|indeterminate$)'
        if ($runPlay -and -not $sent -and (Get-ShipResult $ship.state 'play') -notin 'publish-started', 'indeterminate', 'committed') {
            if (-not $ConsoleObservation) { $ConsoleObservation = Join-Path $ship.dir 'console-observation.json' }
            $null = Test-PlayConsoleObservation $ConsoleObservation $ship.plan
        }

        if ($ship.skip -cnotcontains 'github') {
            if (-not (Test-ShipGitHubDone $ship.state)) { Invoke-ShipGitHub $ship }
            Invoke-ShipChangelog $ship
        }
        if ($ship.skip -cnotcontains 'play') {
            if ($runPlay) { $exit = Invoke-ShipPlay $ship $ConsoleObservation }
            if ((Get-ShipResult $ship.state 'play') -in 'done', 'committed') { Invoke-ShipChangelog $ship }
        }
        if ($ship.skip -cnotcontains 'sourceforge' -and $SourceForgeConfirmed) {
            $ship.state.channels['sourceforge'] = [ordered]@{ state = 'confirmed' }
            Save-ShipState $ship
        }
    }
    catch [System.InvalidOperationException] {
        if ($_.Exception.Message -notmatch '^STOP ') { throw }
        Write-Host "SHIP ${Mode}: $($_.Exception.Message)"
        $exit = 1
        if ($null -eq $ship -or $Mode -eq 'Plan') { return 1 }
    }
    $ledger = Invoke-ShipLedger $ship
    if (-not $exit) { $exit = $ledger }
    if ($ship.skip -cnotcontains 'sourceforge' -and (Get-ShipResult $ship.state 'sourceforge') -ne 'confirmed') {
        Write-Host "  OWNER STEP sourceforge: import v$Version to $($script:ShipMirrorUrl)/, hash each APK against its .sha256, then re-run with -SourceForgeConfirmed"
    }
    Write-Host "SHIP Ship: $(if ($exit -eq 0) { 'DONE' } else { "NOT COMPLETE (exit $exit)" }) - record ship.json"
    return $exit
}
