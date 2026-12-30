#requires -Version 7.0
<#
.SYNOPSIS
    Self-test of the ship step (DEVINF-0128): scripts/release/ShipRelease.ps1 against a simulated GitHub, the simulated
    Play Developer API of the publisher's self-test and a simulated release ledger. Fast tier; no request leaves the
    machine and the real publisher key is never read.

.DESCRIPTION
    Judges Plan (offline, every refusal) and Ship (the order of the channel steps, what is recorded, a re-run, a lost or
    interrupted Play commit that is never repeated, a refused channel). Release folders, the release record and the
    changelog are fixtures in the system temp folder.
    Exit codes: 0 PASS, 1 FAIL.
#>
$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$work = Join-Path ([IO.Path]::GetTempPath()) ('deviceinfo-ship-test-' + [guid]::NewGuid().ToString('N').Substring(0, 8))
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'filedo-cli.ps1')
New-FileDoDirectory -Path $work

$savedEnv = @{ key = $env:SZA_PLAY_SERVICE_ACCOUNT_JSON; tier = $env:DEVICEINFO_TIER; claude = $env:CLAUDECODE }
$script:PlayRepoRoot = $repoRoot
$script:PlayRecordPath = Join-Path $work 'record.md'
$script:PlayLockDir = Join-Path $work 'lock'
$script:ShipRoot = $work
$script:ShipChangelogPath = Join-Path $work 'CHANGELOG.md'
$baseNow = [datetimeoffset]::new(2026, 12, 1, 10, 0, 0, [TimeSpan]::FromHours(2))
$script:PlayNow = $baseNow
. (Join-Path $PSScriptRoot 'ShipRelease.ps1')
. (Join-Path $PSScriptRoot 'VersionStamp.ps1')
. (Join-Path $PSScriptRoot '_play-sim.ps1')
$script:ShipKeyPath = $keyFile
$version = '2.61.1201.120'

$passed = 0; $failed = 0
function Assert-Case([string] $Name, [bool] $Condition) {
    if ($Condition) { $script:passed++ } else { $script:failed++; Write-Host "  FAIL $Name" -ForegroundColor Red }
}

# --- the simulated GitHub, publisher call and release ledger ----------------------------------------------------------

$script:ShipGh = {
    param([string[]] $GhArgs)
    $script:Gh.Add($GhArgs)
    if ($GhArgs[1] -eq 'view') {
        if ($script:GhView) { return $script:GhView }
        if ($null -eq $script:GhRelease) { return [pscustomobject]@{ Code = 1; Output = 'release not found' } }
        return [pscustomobject]@{ Code = 0; Output = ($script:GhRelease | ConvertTo-Json -Depth 5) }
    }
    if ($script:GhCreateCode) { return [pscustomobject]@{ Code = $script:GhCreateCode; Output = 'tag v.. does not exist' } }
    $script:GhRelease = @{ isDraft = $false; url = 'https://github.test/release'; assets = @($GhArgs | Where-Object { $_ -match '\.apk(\.sha256)?$' } |
                ForEach-Object { @{ name = (Split-Path -Leaf $_); digest = "sha256:$(Get-FileDoSha256 -Path $_)" } }) }
    return [pscustomobject]@{ Code = 0; Output = 'created' }
}
$script:ShipPlay = {
    param([string] $Mode, [string] $Dir, [string] $Sha, [string] $Observation)
    $script:PlayRuns.Add([pscustomobject]@{ Mode = $Mode; Key = $env:SZA_PLAY_SERVICE_ACCOUNT_JSON; GhCalls = $script:Gh.Count })
    $all = @(Invoke-PlayPublisherMode -Mode $Mode -ReleaseDir $Dir -AuthorizationSha256 $Sha -ConsoleObservation $Observation -Execute 6>&1)
    return @($all | Where-Object { $_ -is [int] })[-1]
}
$script:ShipLedger = { param([string[]] $LedgerArgs) $script:Ledger.Add("$($LedgerArgs[0]) $($LedgerArgs[2]) $($LedgerArgs[6])"); return 0 }

function Reset-Ship {
    Reset-Sim $version
    $script:Gh = [System.Collections.Generic.List[object]]::new()
    $script:GhRelease = $null; $script:GhView = $null; $script:GhCreateCode = 0
    $script:PlayRuns = [System.Collections.Generic.List[object]]::new()
    $script:Ledger = [System.Collections.Generic.List[string]]::new()
    Write-Record
    Write-FileDoText -Path $script:PlayRecordPath -Text ((Read-FileDoText -Path $script:PlayRecordPath) + (@('', '### 8.2 Per-release record', '', '| Release | Order |', '| --- | --- |', '| - | - |') -join [Environment]::NewLine) + [Environment]::NewLine)
    Write-FileDoText -Path ($script:ShipChangelogPath) -Text ("# Changelog`r`n`r`n## [Unreleased]`r`n`r`n### Added`r`n- A thing.`r`n`r`n## [2.61.1151.340] - 2026-11-15`r`n- First.`r`n")
}

# A publisher release folder plus the APKs, their sums, the GitHub notes and the "ship" object of the order.
function New-ShipRelease([string] $Name, [scriptblock] $Edit, [string[]] $Skip = @(), [scriptblock] $PlayEdit) {
    $dir = New-Release $Name -Edit $PlayEdit
    $apks = @(foreach ($family in 'phone', 'wear') {
            $file = Join-Path $dir "DeviceInfo_${family}_$version.apk"
            Write-FileDoText -Path ($file) -Text ("$family apk $Name")
            $sha = Get-FileDoSha256 -Path $file
            Write-FileDoText -Path ("$file.sha256") -Text ("$sha  $(Split-Path -Leaf $file)")
            [ordered]@{ family = $family; file = (Split-Path -Leaf $file); sha256 = $sha }
        })
    Write-FileDoText -Path ((Join-Path $dir 'github-notes.md')) -Text ("Changes.`n")
    $authPath = Join-Path $dir 'play-authorization.json'
    $auth = Read-FileDoText -Path $authPath | ConvertFrom-Json -AsHashtable
    $auth.ship = [ordered]@{ apks = $apks; skip = $Skip }
    if ($Edit) { & $Edit $auth $dir }
    Write-Json $authPath $auth
    return $dir
}

function Invoke-Ship([string] $Dir, [string] $Mode = 'Ship', [switch] $NoExecute, [string] $Sha, [switch] $SourceForge, [string] $Ver = $version) {
    $script:Gh.Clear(); $script:PlayRuns.Clear(); $script:Ledger.Clear(); $script:Calls.Clear()
    if (-not $Sha) { $Sha = Get-FileDoSha256 -Path (Join-Path $Dir 'play-authorization.json') -Upper }
    $all = @(Invoke-ShipMode -Mode $Mode -Version $Ver -ReleaseDir $Dir -AuthorizationSha256 $Sha -SourceForgeConfirmed:$SourceForge -Execute:(-not $NoExecute) 6>&1)
    return [pscustomobject]@{
        Code = @($all | Where-Object { $_ -is [int] })[-1]
        Out = (@($all | Where-Object { $_ -isnot [int] }) | ForEach-Object { "$_" }) -join "`n"
        Commits = @($script:Calls | Where-Object { $_.Op -eq 'commit' }).Count
    }
}
function Get-Writes { return $script:Gh.Count + $script:Calls.Count + $script:Ledger.Count }
function Get-Changelog { return (Read-FileDoText -Path ($script:ShipChangelogPath)) }
function Get-Record($Dir) { return Read-FileDoText -Path (Join-Path $Dir 'ship.json') | ConvertFrom-Json }

try {
    $env:CLAUDECODE = '1'
    $env:SZA_PLAY_SERVICE_ACCOUNT_JSON = 'untouched'

    # --- Plan ---------------------------------------------------------------------------------------------------------
    Reset-Ship
    $d = New-ShipRelease 'plan'
    $before = Get-Changelog
    $r = Invoke-Ship $d Plan
    Assert-Case 'plan passes and sends nothing' ($r.Code -eq 0 -and $r.Out -match 'SHIP PLAN: PASS' -and (Get-Writes) -eq 0 -and (Get-Changelog) -ceq $before -and -not (Test-FileDoPath -Path (Join-Path $d 'ship.json')))
    Assert-Case 'plan lists every step with its one-way marker' ($r.Out -match 'changelog\s+\[local edit\]' -and $r.Out -match 'github\s+\[ONE-WAY\]' -and $r.Out -match 'play\s+\[ONE-WAY\]' -and $r.Out -match 'ledger\s+\[append-only\]' -and $r.Out -match 'sourceforge\s+\[OWNER STEP\]')
    $r = Invoke-Ship $d Plan -Ver ''
    Assert-Case 'not started without -Version' ($r.Code -eq 2)
    $r = Invoke-Ship $d Plan -Ver '2.61.1201.130'
    Assert-Case 'stop: another version than the authorized one' ($r.Code -eq 1 -and $r.Out -match 'STOP version:')

    $cases = @(
        @{ n = 'stop: no owner order'; c = 'no-order'; e = { param($a) $a.ownerOrder = '' } }
        @{ n = 'stop: the order covers no channel step'; c = 'ship-order'; e = { param($a) $a.Remove('ship') } }
        @{ n = 'stop: unknown skip name'; c = 'ship-order'; e = { param($a) $a.ship.skip = @('youtube') } }
        @{ n = 'stop: APK not listed'; c = 'ship-order'; e = { param($a) $a.ship.apks = @($a.ship.apks[0]) } }
        @{ n = 'stop: APK bytes differ from the order'; c = 'artifact-mismatch'; e = { param($a) $a.ship.apks[0].sha256 = 'a' * 64 } }
        @{ n = 'stop: .sha256 holds another hash'; c = 'artifact-mismatch'; e = { param($a, $dir) Write-FileDoText -Path (Join-Path $dir "DeviceInfo_wear_$version.apk.sha256") -Text (('b' * 64) + [Environment]::NewLine) } }
        @{ n = 'stop: no GitHub notes'; c = 'input-missing'; e = { param($a, $dir) Write-FileDoText -Path (Join-Path $dir 'github-notes.md') -Text ([Environment]::NewLine) } }
        @{ n = 'stop: pre-flight FAIL'; c = 'no-preflight-pass'; p = { param($f) $f.preflight.verdict = 'FAIL' } }
        @{ n = 'stop: bundle verdict of other bytes'; c = 'upload-check'; p = { param($f) $f.verdict.phone = @{ sha256 = ('0' * 64) } } }
    )
    $i = 0
    foreach ($c in $cases) {
        $i++
        Reset-Ship
        $d = New-ShipRelease "stop-$i" -Edit $c.e -PlayEdit $c.p
        $r = Invoke-Ship $d Plan
        Assert-Case $c.n ($r.Code -eq 1 -and $r.Out -match "STOP $($c.c):" -and (Get-Writes) -eq 0)
    }
    Reset-Ship
    $d = New-ShipRelease 'stop-log'
    Write-FileDoText -Path ($script:ShipChangelogPath) -Text ("## [Unreleased]`n`n## [1] - x`n- old`n")
    $r = Invoke-Ship $d Plan
    Assert-Case 'stop: nothing under [Unreleased]' ($r.Code -eq 1 -and $r.Out -match 'STOP changelog:')
    $script:ShipKeyPath = Join-Path $work 'no-key.json'
    Reset-Ship
    $r = Invoke-Ship $d Plan
    Assert-Case 'stop: no publisher key file' ($r.Code -eq 1 -and $r.Out -match 'STOP key-missing:')
    $script:ShipKeyPath = $keyFile

    # --- refusals of Ship ---------------------------------------------------------------------------------------------
    Reset-Ship
    $d = New-ShipRelease 'gate'
    $r = Invoke-Ship $d -NoExecute
    Assert-Case 'not started without -Execute' ($r.Code -eq 2 -and (Get-Writes) -eq 0)
    $r = Invoke-Ship $d -Sha ('b' * 64)
    Assert-Case 'not started on another authorization hash' ($r.Code -eq 2 -and (Get-Writes) -eq 0)
    $env:DEVICEINFO_TIER = $null
    $r = Invoke-Ship $d
    Assert-Case 'not started in an agent shell without the release tier' ($r.Code -eq 2 -and (Get-Writes) -eq 0)
    $env:DEVICEINFO_TIER = 'Release'
    $script:PlayNow = $baseNow.AddMinutes(30)
    $r = Invoke-Ship $d
    Assert-Case 'a stale Console observation stops before the first write' ($r.Code -eq 1 -and $r.Out -match 'STOP observation-stale:' -and (Get-Writes) -eq 0)

    # --- a whole release, then re-runs --------------------------------------------------------------------------------
    Reset-Ship
    $d = New-ShipRelease 'ok' -PlayEdit { param($f) $f.verdict.wear = @{ requiredFeatures = @('android.hardware.type.watch', 'android.hardware.wifi'); abis = @('arm64-v8a', 'x86_64') } }
    $r = Invoke-Ship $d
    $create = @($script:Gh | Where-Object { $_[1] -eq 'create' })
    Assert-Case 'ship succeeds with one Play commit' ($r.Code -eq 0 -and $r.Commits -eq 1 -and $r.Out -match 'SHIP Ship: DONE')
    Assert-Case 'one release of the existing tag with four files' ($create.Count -eq 1 -and $create[0][2] -eq "v$version" -and $create[0] -contains '--verify-tag' -and @($create[0] | Where-Object { $_ -match '\.apk(\.sha256)?$' }).Count -eq 4)
    Assert-Case 'the notes say the APKs are not signature-compatible' ((Read-FileDoText -Path ((Join-Path $d 'github-release-body.md'))) -match 'not signature-compatible with the Google Play install')
    Assert-Case 'GitHub before Play; Publish then ReadBack' (($script:PlayRuns.Mode -join ',') -eq 'Publish,ReadBack' -and $script:PlayRuns[0].GhCalls -eq 2)
    Assert-Case 'the publisher key is set for the Play run only' ($script:PlayRuns[0].Key -eq $keyFile -and $env:SZA_PLAY_SERVICE_ACCOUNT_JSON -eq 'untouched')
    Assert-Case 'the changelog heading moved, line endings kept' ((Get-Changelog).Contains("## [Unreleased]`r`n`r`n## [$version] - 2026-12-01`r`n`r`n### Added") -and (Get-Changelog) -notmatch "(?<!`r)`n")
    Assert-Case 'four ledger rows' (($script:Ledger -join ';') -eq 'publish github-phone live;publish github-wear live;publish play-phone-production submitted;publish play-wear-production submitted')
    $rec = (Read-FileDoText -Path ($script:PlayRecordPath))
    Assert-Case 'the section 8.2 row replaces the empty one' ($rec -match "\| ``$version`` \| 2026-12-01 \|.*committed-automatic.*match" -and $rec -notmatch '(?m)^\| - \| - \|')
    $codes = Get-Codes $version
    $sha = Get-FileDoSha256 -Path (Join-Path $d 'wear-release.aab') -Upper
    $wearRow = "| ``$version`` | wear | ``$($codes.wear)`` | ``wear:production`` | ``$($sha.Substring(0, 8))..$($sha.Substring(59))`` | 26 | 36 | ``android.hardware.type.watch``, ``android.hardware.wifi`` | ``arm64-v8a``, ``x86_64`` | (none) |"
    Assert-Case 'section 5 gets one row per bundle with the gate facts' ($rec.Contains($wearRow) -and $rec -match "\| ``$version`` \| phone \| ``$($codes.phone)`` \| ``production`` \|.*\| 26 \| 36 \| \(none\) \| \(none\) \| \(none\) \|")
    Assert-Case 'the new rows are the next release baseline, inside section 5' (@(Read-PlayPriorArtifacts $script:PlayRecordPath | Where-Object { $_.versionName -eq $version }).Count -eq 2)
    $s = Get-Record $d
    Assert-Case 'ship.json holds every result' ($s.channels.github.state -eq 'created' -and $s.channels.play.state -eq 'done' -and $s.channels.changelog.state -eq 'moved' -and $s.channels.record.state -eq 'done' -and $s.channels.bundles.state -eq 'done')
    Assert-Case 'SourceForge is left to the owner' ($r.Out -match 'OWNER STEP sourceforge')

    $r = Invoke-Ship $d
    Assert-Case 'a re-run repeats nothing' ($r.Code -eq 0 -and (Get-Writes) -eq 0 -and $script:PlayRuns.Count -eq 0)
    $r = Invoke-Ship $d -SourceForge
    Assert-Case 'the SourceForge confirmation records two rows after the codes entered the record' ($r.Code -eq 0 -and $script:PlayRuns.Count -eq 0 -and $script:Gh.Count -eq 0 -and ($script:Ledger -join ';') -eq 'confirm sourceforge-phone live;confirm sourceforge-wear live')

    Reset-Ship
    $d = New-ShipRelease 'no-verdict'
    $real = $script:ShipPlay
    $script:ShipPlay = {
        param([string] $Mode, [string] $Dir, [string] $Sha, [string] $Observation)
        $code = & $real $Mode $Dir $Sha $Observation
        if ($Mode -eq 'ReadBack') { Move-FileDoItem -Source (Join-Path $Dir 'play-upload-wear.json') -Destination (Join-Path $Dir 'kept.json') -Permanent }
        return $code
    }
    $r = Invoke-Ship $d
    Assert-Case 'a bundle row without its verdict fails the run and names the gap' ($r.Code -eq 1 -and $r.Out -match 'no section 5 row for the wear bundle' -and @(Read-PlayPriorArtifacts $script:PlayRecordPath | Where-Object { $_.versionName -eq $version }).family -join ',' -eq 'phone')
    $script:ShipPlay = $real
    Move-FileDoItem -Source (Join-Path $d 'kept.json') -Destination (Join-Path $d 'play-upload-wear.json') -Permanent
    $r = Invoke-Ship $d
    Assert-Case 'the re-run adds only the owed row' ($r.Code -eq 0 -and $r.Commits -eq 0 -and (@(Read-PlayPriorArtifacts $script:PlayRecordPath | Where-Object { $_.versionName -eq $version }).family -join ',') -eq 'phone,wear')

    # --- a lost or interrupted commit is never repeated -----------------------------------------------------------------
    Reset-Ship
    $d = New-ShipRelease 'lost'
    $script:Handlers['commit'] = { throw [System.Net.Http.HttpRequestException]::new('connection reset') }
    $r = Invoke-Ship $d
    Assert-Case 'a lost commit answer exits 3 and records GitHub only' ($r.Code -eq 3 -and $r.Commits -eq 1 -and ($script:Ledger -join ';') -eq 'publish github-phone live;publish github-wear live')
    $script:Handlers = @{}
    $r = Invoke-Ship $d
    Assert-Case 'the re-run reads back without a commit' ($r.Code -eq 0 -and $r.Commits -eq 0 -and ($script:PlayRuns.Mode -join ',') -eq 'ReadBack' -and $script:Ledger.Count -eq 2)

    Reset-Ship
    $d = New-ShipRelease 'interrupted'
    Write-Json (Join-Path $d 'ship.json') @{ version = $version; channels = @{ play = @{ state = 'publish-started' } }; ledger = @() }
    $r = Invoke-Ship $d
    Assert-Case 'an interrupted publish is only read back' ($r.Code -eq 3 -and $r.Commits -eq 0 -and ($script:PlayRuns.Mode -join ',') -eq 'ReadBack')

    Reset-Ship
    $d = New-ShipRelease 'killed'
    $real = $script:ShipPlay
    $script:ShipPlay = { param([string] $Mode) $script:PlayRuns.Add([pscustomobject]@{ Mode = $Mode }); return -1 }
    $r = Invoke-Ship $d
    Assert-Case 'an undocumented publisher exit is indeterminate' ($r.Code -eq 3 -and (Get-Record $d).channels.play.state -eq 'indeterminate')
    $script:ShipPlay = $real

    # --- refused channels and skips -------------------------------------------------------------------------------------
    Reset-Ship
    $d = New-ShipRelease 'play-refused'
    $script:Handlers['commit'] = { New-Answer 403 'The caller does not have permission' }
    $r = Invoke-Ship $d
    Assert-Case 'a refused Play step keeps the GitHub result' ($r.Code -eq 1 -and (Get-Record $d).channels.play.state -eq 'failed' -and $script:Ledger.Count -eq 2 -and (Get-Changelog) -match "## \[$version\]")
    $script:PlayNow = $baseNow.AddMinutes(30)
    $r = Invoke-Ship $d
    Assert-Case 'a retry after a refusal judges the observation first' ($r.Code -eq 1 -and $r.Out -match 'STOP observation-stale:' -and $script:PlayRuns.Count -eq 0)

    Reset-Ship
    $d = New-ShipRelease 'no-tag'
    $script:GhCreateCode = 1
    $before = Get-Changelog
    $r = Invoke-Ship $d
    Assert-Case 'a refused GitHub step stops before Play and leaves the changelog' ($r.Code -eq 1 -and $r.Out -match 'STOP github-refused:' -and $script:PlayRuns.Count -eq 0 -and $script:Ledger.Count -eq 0 -and (Get-Changelog) -ceq $before)

    Reset-Ship
    $d = New-ShipRelease 'conflict'
    $script:GhRelease = @{ isDraft = $false; url = 'x'; assets = @() }
    $r = Invoke-Ship $d
    Assert-Case 'another release under the tag stops' ($r.Code -eq 1 -and $r.Out -match 'STOP github-conflict:' -and $script:Gh.Count -eq 1 -and $script:PlayRuns.Count -eq 0)
    $script:GhView = [pscustomobject]@{ Code = 1; Output = 'HTTP 502' }
    $r = Invoke-Ship $d
    Assert-Case 'an unreadable GitHub answer creates nothing' ($r.Code -eq 1 -and $r.Out -match 'STOP github-unreadable:' -and $script:Gh.Count -eq 1)

    Reset-Ship
    $d = New-ShipRelease 'play-only' -Skip 'github', 'changelog', 'ledger', 'sourceforge'
    $before = Get-Changelog
    $r = Invoke-Ship $d
    Assert-Case 'skipped steps do nothing' ($r.Code -eq 0 -and $r.Commits -eq 1 -and $script:Gh.Count -eq 0 -and $script:Ledger.Count -eq 0 -and (Get-Changelog) -ceq $before -and $r.Out -notmatch 'OWNER STEP sourceforge')
}
finally {
    $env:SZA_PLAY_SERVICE_ACCOUNT_JSON = $savedEnv.key
    $env:DEVICEINFO_TIER = $savedEnv.tier
    $env:CLAUDECODE = $savedEnv.claude
    Remove-FileDoItem -Path $work -Permanent -IgnoreErrors
}

if ($failed -gt 0) {
    Write-Host "test-ship: FAIL ($passed passed, $failed failed)" -ForegroundColor Red
    exit 1
}
Write-Host "test-ship: PASS ($passed expectations)" -ForegroundColor Green
exit 0
