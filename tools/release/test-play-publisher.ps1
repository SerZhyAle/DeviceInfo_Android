#requires -Version 7.0
<#
.SYNOPSIS
    Self-test of the guarded Play publisher (DEVINF-0063): tools/release/PlayPublisher.ps1 against a simulated Play
    Developer API. Fast tier; it never sends a request and never reads the real service account key.

.DESCRIPTION
    Builds release folders and a release record in the system temp folder, generates a throwaway RSA key there, replaces
    the HTTP client with a scripted transport and judges the Plan, Publish and ReadBack modes: the dry-run sends nothing,
    one edit carries both bundles and is committed once, the review guard rides on the automatic and the held commit,
    the held commit follows only the refusal that names its parameter, nothing is retried, and every input refusal stops
    before the first request. The bundle gate verdicts are written by check-play-upload.ps1's own New-PlayUploadVerdict,
    so the producer and the consumer are held to one shape.
    Exit codes: 0 PASS, 1 FAIL.
#>
$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$work = Join-Path ([IO.Path]::GetTempPath()) ('deviceinfo-play-test-' + [guid]::NewGuid().ToString('N').Substring(0, 8))
New-Item -ItemType Directory -Force -Path $work | Out-Null

$savedEnv = @{ key = $env:SZA_PLAY_SERVICE_ACCOUNT_JSON; tier = $env:DEVICEINFO_TIER; claude = $env:CLAUDECODE }
$script:PlayRepoRoot = $repoRoot
$script:PlayRecordPath = Join-Path $work 'record.md'
$script:PlayLockDir = Join-Path $work 'lock'
$baseNow = [datetimeoffset]::new(2026, 12, 1, 10, 0, 0, [TimeSpan]::FromHours(2))
$script:PlayNow = $baseNow
. (Join-Path $PSScriptRoot 'PlayPublisher.ps1')
. (Join-Path $PSScriptRoot 'VersionStamp.ps1')

# The producer of the bundle gate verdict, taken from check-play-upload.ps1 itself.
$gateAst = [System.Management.Automation.Language.Parser]::ParseFile((Join-Path $PSScriptRoot 'check-play-upload.ps1'), [ref]$null, [ref]$null)
$gateFn = $gateAst.FindAll({ param($n) $n -is [System.Management.Automation.Language.FunctionDefinitionAst] -and $n.Name -eq 'New-PlayUploadVerdict' }, $true)
foreach ($fn in $gateFn) { Invoke-Expression $fn.Extent.Text }

$passed = 0; $failed = 0
function Assert-Case([string] $Name, [bool] $Condition) {
    if ($Condition) { $script:passed++ } else { $script:failed++; Write-Host "  FAIL $Name" -ForegroundColor Red }
}

# --- fixtures ---------------------------------------------------------------------------------------------------------

function Write-Record([switch] $NoWear) {
    $rows = @(
        '# Google Play release record - test fixture', '',
        '## 5. Released bundles and reach baselines (rules 5, 6, 9 and 22)', '',
        '| Version name | Family | versionCode | Track(s) | Bundle SHA-256 | minSdk | targetSdk | Required features (`uses-feature:`) | ABIs (`native-code`) | FGS permissions / types |',
        '| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |',
        '| `2.61.1151.340` | phone | `261115134` | `internal`, `production` | `578B..` | 26 | 36 | `android.hardware.faketouch` | (none) | (none) |')
    if (-not $NoWear) { $rows += '| `2.61.1151.340` | wear | `261115138` | `wear:internal`, `wear:production` | `3A9C..` | 28 | 36 | `android.hardware.type.watch` | `arm64-v8a` | (none) |' }
    $rows += @('', '## 6. Review batches (rule 16)', '', '| Batch | Date sent |', '| --- | --- |', '| 1 | 2026-11-15 |')
    Set-Content -LiteralPath $script:PlayRecordPath -Value $rows -Encoding utf8NoBOM
}

function Get-Codes([string] $Version) {
    $instant = $Version -replace '\.', ''
    return @{ phone = (Convert-InstantToStamp -Instant $instant -Family 'phone').Code; wear = (Convert-InstantToStamp -Instant $instant -Family 'wear').Code }
}

function Write-Json([string] $Path, $Object) { $Object | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath $Path -Encoding utf8NoBOM }

# One release folder; $Edit changes the inputs before they are written.
function New-Release([string] $Name, [string] $Version = '2.61.1201.120', [scriptblock] $Edit, [switch] $PhoneOnly) {
    $dir = Join-Path $work $Name
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    $codes = Get-Codes $Version
    $f = [ordered]@{
        bytes       = @{ phone = "phone bundle $Name"; wear = "wear bundle $Name" }
        notes       = [ordered]@{ 'en-US' = 'Fixes and improvements.'; 'ru-RU' = 'Исправления и улучшения.'; 'uk' = 'Виправлення та покращення.' }
        preflight   = [ordered]@{ version = $Version; verdict = 'PASS'; writtenAt = $baseNow.ToString('o'); sweep = 'test fixture' }
        observation = [ordered]@{ applicationId = 'com.sza.deviceinfo'; observedAt = $baseNow.AddMinutes(-5).ToString('o'); inReview = $false; pendingChanges = 0; consoleWritesQuiet = $true; observedBy = 'test' }
        artifacts   = [System.Collections.Generic.List[object]]::new()
        verdict     = @{ phone = @{}; wear = @{} }
        skipVerdict = @()
        auth        = [ordered]@{
            applicationId = 'com.sza.deviceinfo'; version = $Version; ownerOrder = "Publish $Version to production (test)"; orderedOn = '2026-12-01'
            authorizedWrites = @('upload', 'commit'); expectedPendingChanges = 0; notes = 'release-notes.json'
        }
    }
    $f.artifacts.Add([ordered]@{ family = 'phone'; file = 'phone-store-release.aab'; versionCode = [long]$codes.phone; track = 'production'; status = 'completed' })
    if (-not $PhoneOnly) { $f.artifacts.Add([ordered]@{ family = 'wear'; file = 'wear-release.aab'; versionCode = [long]$codes.wear; track = 'wear:production'; status = 'completed' }) }
    if ($Edit) { & $Edit $f }

    foreach ($fam in 'phone', 'wear') { [IO.File]::WriteAllText((Join-Path $dir "$fam-bytes.bin"), $f.bytes[$fam]) }
    $authArtifacts = foreach ($a in $f.artifacts) {
        $file = Join-Path $dir $a.file
        if (-not (Test-Path -LiteralPath $file) -and $a.file -notmatch '\.\.') { [IO.File]::WriteAllText($file, $f.bytes[$a.family]) }
        $sha = if (Test-Path -LiteralPath $file) { (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash.ToLowerInvariant() } else { '00' }
        if ($f.skipVerdict -notcontains $a.family) {
            $v = New-PlayUploadVerdict -Family $a.family -BundleName $a.file -Sha256 $sha -Package 'com.sza.deviceinfo' -VersionName $Version `
                -VersionCode $a.versionCode -MinSdk 26 -TargetSdk 36 -BaselineCode 261115134 -AllowSameBaseline $false -Failures @()
            foreach ($k in $f.verdict[$a.family].Keys) { $v[$k] = $f.verdict[$a.family][$k] }
            Write-Json (Join-Path $dir "play-upload-$($a.family).json") $v
        }
        $row = [ordered]@{}; foreach ($k in $a.Keys) { $row[$k] = $a[$k] }
        if (-not $row.Contains('sha256')) { $row.sha256 = $sha }
        $row
    }
    Write-Json (Join-Path $dir 'release-notes.json') $f.notes
    $f.auth.notesSha256 = (Get-FileHash -LiteralPath (Join-Path $dir 'release-notes.json') -Algorithm SHA256).Hash
    $f.auth.artifacts = @($authArtifacts)
    Write-Json (Join-Path $dir 'play-authorization.json') $f.auth
    Write-Json (Join-Path $dir 'preflight.json') $f.preflight
    Write-Json (Join-Path $dir 'console-observation.json') $f.observation
    return $dir
}

function Get-AuthSha([string] $Dir) { return (Get-FileHash -LiteralPath (Join-Path $Dir 'play-authorization.json') -Algorithm SHA256).Hash.ToLowerInvariant() }

# --- the simulated Play Developer API -----------------------------------------------------------------------------------

$script:Calls = [System.Collections.Generic.List[object]]::new()
$script:Handlers = @{}
$script:TrackState = @{}

function New-Answer([int] $Status, $Object) {
    $body = if ($null -eq $Object) { '' } elseif ($Object -is [string]) { $Object } else { $Object | ConvertTo-Json -Depth 10 -Compress }
    return [pscustomobject]@{ Status = $Status; Body = $body }
}

function Get-Op([string] $Method, [string] $Uri) {
    if ($Uri -match 'oauth2') { return 'token' }
    if ($Uri -match '/upload/') { return 'upload' }
    if ($Method -eq 'DELETE') { return 'delete' }
    if ($Uri -match ':validate$') { return 'validate' }
    if ($Uri -match ':commit\?') { return 'commit' }
    if ($Method -eq 'POST' -and $Uri -match '/edits$') { return 'insert' }
    if ($Method -eq 'PUT') { return 'track-put' }
    if ($Method -eq 'GET' -and $Uri -match '/edits/[^/]+/bundles$') { return 'bundles-list' }
    if ($Method -eq 'GET' -and $Uri -match '/edits/[^/]+/tracks/') { return 'track-get' }
    if ($Method -eq 'GET' -and $Uri -match '/applications/com\.sza\.deviceinfo/tracks/[^/]+/releases$') { return 'lifecycle' }
    return 'unknown'
}

$script:PlayTransport = {
    param($Method, $Uri, $Body, $FilePath, $Token, $Form)
    $op = Get-Op $Method $Uri
    $script:Calls.Add([pscustomobject]@{ Op = $op; Method = $Method; Uri = $Uri; Body = $Body; FilePath = $FilePath; Token = $Token; Form = $Form })
    if ($script:Handlers.ContainsKey($op)) {
        $h = $script:Handlers[$op]
        $answer = & $h $Method $Uri $Body $FilePath
        if ($null -ne $answer) { return $answer }
    }
    switch ($op) {
        'token' { return New-Answer 200 @{ access_token = 'test-token'; expires_in = 3599 } }
        'insert' { return New-Answer 200 @{ id = 'edit-1' } }
        'upload' {
            $sha = (Get-FileHash -LiteralPath $FilePath -Algorithm SHA256).Hash.ToLowerInvariant()
            $code = if ((Split-Path -Leaf $FilePath) -like 'phone*') { $script:CurrentCodes.phone } else { $script:CurrentCodes.wear }
            return New-Answer 200 @{ versionCode = $code; sha256 = $sha; sha1 = 'x' }
        }
        'track-put' { $t = [uri]::UnescapeDataString(($Uri -split '/tracks/')[1]); $script:TrackState[$t] = ($Body | ConvertTo-Json -Depth 10 | ConvertFrom-Json); return New-Answer 200 $Body }
        'track-get' { $t = [uri]::UnescapeDataString(($Uri -split '/tracks/')[1]); if ($script:TrackState.ContainsKey($t)) { return New-Answer 200 $script:TrackState[$t] }; return New-Answer 200 @{ track = $t; releases = @() } }
        'validate' { return New-Answer 200 @{ id = 'edit-1' } }
        'commit' { return New-Answer 200 @{ id = 'edit-1' } }
        'delete' { return New-Answer 204 $null }
        'bundles-list' { return New-Answer 200 @{ bundles = @() } }
        'lifecycle' { return New-Answer 200 @{ releases = @(@{ releaseName = '2.61.1151.340'; releaseLifecycleState = 'RELEASE_LIFECYCLE_STATE_PUBLISHED'; activeArtifacts = @(@{ versionCode = '261115134' }) }) } }
        default { return New-Answer 418 'unexpected request' }
    }
}

function Reset-Sim([string] $Version = '2.61.1201.120') {
    $script:Calls.Clear(); $script:Handlers = @{}; $script:TrackState = @{}
    $script:PlayNow = $baseNow
    $script:CurrentCodes = Get-Codes $Version
    $env:DEVICEINFO_TIER = 'Release'
}

function Invoke-Mode([string] $Mode, [string] $Dir, [switch] $Execute, [string] $Sha, [string] $Observation) {
    $script:Calls.Clear()
    $all =@(Invoke-PlayPublisherMode -Mode $Mode -ReleaseDir $Dir -AuthorizationSha256 $Sha -ConsoleObservation $Observation -Execute:$Execute 6>&1)
    $code = @($all | Where-Object { $_ -is [int] }) | Select-Object -Last 1
    $text = (@($all | Where-Object { $_ -isnot [int] }) | ForEach-Object { "$_" }) -join "`n"
    return [pscustomobject]@{ Code = $code; Out = $text; Calls = @($script:Calls.ToArray()) }
}

function Count-Op($Run, [string] $Op) { return @($Run.Calls | Where-Object { $_.Op -eq $Op }).Count }

# A throwaway service account key outside every repository.
$keyDir = Join-Path $work 'key'
New-Item -ItemType Directory -Force -Path $keyDir | Out-Null
$rsa = [System.Security.Cryptography.RSA]::Create(2048)
$pem = $rsa.ExportPkcs8PrivateKeyPem(); $rsa.Dispose()
$keyFile = Join-Path $keyDir 'sa.json'
Write-Json $keyFile ([ordered]@{ type = 'service_account'; client_email = 'publisher@test.iam.gserviceaccount.com'; private_key = $pem; token_uri = 'https://oauth2.googleapis.com/token' })
$garbageKey = Join-Path $keyDir 'garbage.json'
Set-Content -LiteralPath $garbageKey -Value 'this is not a key' -Encoding utf8NoBOM

try {
    $env:CLAUDECODE = '1'
    $env:SZA_PLAY_SERVICE_ACCOUNT_JSON = $keyFile
    Write-Record

    # --- Plan: the dry-run ----------------------------------------------------------------------------------------------
    Reset-Sim
    $d = New-Release 'plan-ok'
    $r = Invoke-Mode Plan $d
    Assert-Case 'plan passes' ($r.Code -eq 0 -and $r.Out -match 'PLAY PLAN: PASS')
    Assert-Case 'plan sends no request' ($r.Calls.Count -eq 0)
    Assert-Case 'plan names both families' ($r.Out -match 'phone phone-store-release\.aab code 261120112' -and $r.Out -match 'wear wear-release\.aab code 261120117 .* -> wear:production')

    $env:SZA_PLAY_SERVICE_ACCOUNT_JSON = $garbageKey
    $r = Invoke-Mode Plan $d
    Assert-Case 'plan reads no key content' ($r.Code -eq 0 -and $r.Calls.Count -eq 0)
    $env:SZA_PLAY_SERVICE_ACCOUNT_JSON = $null
    $r = Invoke-Mode Plan $d
    Assert-Case 'stop: key variable unset' ($r.Code -eq 1 -and $r.Out -match 'STOP key-missing')
    $env:SZA_PLAY_SERVICE_ACCOUNT_JSON = Join-Path $repoRoot 'tools/release/PlayPublisher.ps1'
    $r = Invoke-Mode Plan $d
    Assert-Case 'stop: key inside a repository' ($r.Code -eq 1 -and $r.Out -match 'STOP key-location')
    $env:SZA_PLAY_SERVICE_ACCOUNT_JSON = $keyFile

    $d = New-Release 'plan-phone-only' -PhoneOnly
    $r = Invoke-Mode Plan $d
    Assert-Case 'plan accepts a phone-only release (rule 31)' ($r.Code -eq 0 -and $r.Out -notmatch 'wear-release')

    $cases = @(
        @{ n = 'stop: no authorization record'; c = 'input-missing'; post = { param($dir) Remove-Item (Join-Path $dir 'play-authorization.json') } }
        @{ n = 'stop: no owner order'; c = 'no-order'; e = { param($f) $f.auth.ownerOrder = ' ' } }
        @{ n = 'stop: commit not authorized'; c = 'authorization-invalid'; e = { param($f) $f.auth.authorizedWrites = @('upload') } }
        @{ n = 'stop: another application id'; c = 'authorization-invalid'; e = { param($f) $f.auth.applicationId = 'com.sza.other' } }
        @{ n = 'stop: pre-flight FAIL'; c = 'no-preflight-pass'; e = { param($f) $f.preflight.verdict = 'FAIL' } }
        @{ n = 'stop: pre-flight of another version'; c = 'no-preflight-pass'; e = { param($f) $f.preflight.version = '2.61.1151.340' } }
        @{ n = 'stop: pre-flight missing'; c = 'input-missing'; post = { param($dir) Remove-Item (Join-Path $dir 'preflight.json') } }
        @{ n = 'stop: bundle gate verdict missing'; c = 'input-missing'; e = { param($f) $f.skipVerdict = @('wear') } }
        @{ n = 'stop: bundle gate FAIL'; c = 'upload-check'; e = { param($f) $f.verdict.wear = @{ verdict = 'FAIL' } } }
        @{ n = 'stop: bundle gate judged other bytes'; c = 'upload-check'; e = { param($f) $f.verdict.phone = @{ sha256 = ('0' * 64) } } }
        @{ n = 'stop: bundle gate against the same baseline'; c = 'upload-check'; e = { param($f) $f.verdict.phone = @{ allowSameBaseline = $true } } }
        @{ n = 'stop: bundle gate of another version'; c = 'upload-check'; e = { param($f) $f.verdict.wear = @{ versionName = '2.61.1201.110' } } }
        @{ n = 'stop: code outside the family band'; c = 'version-code'; e = { param($f) $f.artifacts[0].versionCode = [long]261120117 } }
        @{ n = 'stop: watch bundle on a phone track'; c = 'track'; e = { param($f) $f.artifacts[1].track = 'production' } }
        @{ n = 'stop: phone bundle on a watch track'; c = 'track'; e = { param($f) $f.artifacts[0].track = 'wear:internal' } }
        @{ n = 'stop: uk-UA notes'; c = 'notes'; e = { param($f) $f.notes.Remove('uk'); $f.notes['uk-UA'] = 'x' } }
        @{ n = 'stop: notes over 500 characters'; c = 'notes'; e = { param($f) $f.notes['ru-RU'] = 'я' * 501 } }
        @{ n = 'stop: notes changed after the order'; c = 'notes'; post = { param($dir) Add-Content (Join-Path $dir 'release-notes.json') ' ' } }
        @{ n = 'stop: staged rollout'; c = 'authorization-invalid'; e = { param($f) $f.artifacts[0].status = 'inProgress' } }
        @{ n = 'stop: bytes differ from the order'; c = 'artifact-mismatch'; e = { param($f) $f.artifacts[0].sha256 = ('a' * 64) } }
        @{ n = 'stop: two phone bundles'; c = 'authorization-invalid'; e = { param($f) $f.artifacts[1].family = 'phone'; $f.artifacts[1].versionCode = [long]261120112; $f.artifacts[1].track = 'internal' } }
        @{ n = 'stop: bundle outside the release folder'; c = 'authorization-invalid'; e = { param($f) $f.artifacts[0].file = '..\phone.aab' } }
        @{ n = 'stop: bundle missing'; c = 'artifact-missing'; post = { param($dir) Remove-Item (Join-Path $dir 'phone-store-release.aab') } }
    )
    $i = 0
    foreach ($c in $cases) {
        $i++
        Reset-Sim
        $d = New-Release "plan-stop-$i" -Edit $c.e
        if ($c.post) { & $c.post $d }
        $r = Invoke-Mode Plan $d
        Assert-Case $c.n ($r.Code -eq 1 -and $r.Out -match "STOP $($c.c):" -and $r.Calls.Count -eq 0)
    }

    Reset-Sim '2.61.1151.300'
    $d = New-Release 'plan-old-code' -Version '2.61.1151.300'
    $r = Invoke-Mode Plan $d
    Assert-Case 'stop: code not above every used code' ($r.Code -eq 1 -and $r.Out -match 'STOP version-code:.*not above')

    Write-Record -NoWear
    Reset-Sim
    $d = New-Release 'plan-first-wear'
    $r = Invoke-Mode Plan $d
    Assert-Case 'stop: no accepted prior watch artifact (8C)' ($r.Code -eq 1 -and $r.Out -match 'STOP first-aab:' -and $r.Calls.Count -eq 0)
    Write-Record

    # --- refusals before any request --------------------------------------------------------------------------------------
    Reset-Sim
    $d = New-Release 'live-start'
    $sha = Get-AuthSha $d
    $r = Invoke-Mode Publish $d -Sha $sha
    Assert-Case 'not started without -Execute' ($r.Code -eq 2 -and $r.Calls.Count -eq 0)
    $r = Invoke-Mode Publish $d -Execute -Sha ('b' * 64)
    Assert-Case 'not started on another authorization hash' ($r.Code -eq 2 -and $r.Calls.Count -eq 0)
    $env:DEVICEINFO_TIER = $null
    $r = Invoke-Mode Publish $d -Execute -Sha $sha
    Assert-Case 'not started in an agent shell without the release tier' ($r.Code -eq 2 -and $r.Calls.Count -eq 0)
    $env:DEVICEINFO_TIER = 'Release'
    $r = Invoke-Mode ReadBack $d -Sha $sha
    Assert-Case 'read-back not started without -Execute' ($r.Code -eq 2 -and $r.Calls.Count -eq 0)

    $obsCases = @(
        @{ n = 'stop: Console observation missing'; c = 'input-missing'; post = { param($dir) Remove-Item (Join-Path $dir 'console-observation.json') } }
        @{ n = 'stop: Console observation stale'; c = 'observation-stale'; e = { param($f) $f.observation.observedAt = $baseNow.AddMinutes(-20).ToString('o') } }
        @{ n = 'stop: review in progress'; c = 'review-active'; e = { param($f) $f.observation.inReview = $true } }
        @{ n = 'stop: review state unknown'; c = 'review-unknown'; e = { param($f) $f.observation.Remove('inReview') } }
        @{ n = 'stop: unsent Console changes beyond the order'; c = 'pending-mismatch'; e = { param($f) $f.observation.pendingChanges = 2 } }
        @{ n = 'stop: Console writes not attested quiet'; c = 'console-write'; e = { param($f) $f.observation.consoleWritesQuiet = $false } }
    )
    $i = 0
    foreach ($c in $obsCases) {
        $i++
        Reset-Sim
        $d = New-Release "obs-stop-$i" -Edit $c.e
        if ($c.post) { & $c.post $d }
        $r = Invoke-Mode Publish $d -Execute -Sha (Get-AuthSha $d)
        Assert-Case $c.n ($r.Code -eq 1 -and $r.Out -match "STOP $($c.c):" -and $r.Calls.Count -eq 0)
    }

    Reset-Sim
    $d = New-Release 'lock-held'
    $held = Enter-PlayLock
    try { $r = Invoke-Mode Publish $d -Execute -Sha (Get-AuthSha $d) } finally { $held.Dispose() }
    Assert-Case 'stop: another run holds the application id (rule 19)' ($r.Code -eq 1 -and $r.Out -match 'STOP serialization:' -and $r.Calls.Count -eq 0)

    # --- Publish ------------------------------------------------------------------------------------------------------------
    Reset-Sim
    $d = New-Release 'pub-ok'
    $sha = Get-AuthSha $d
    $r = Invoke-Mode Publish $d -Execute -Sha $sha
    $rec = Get-Content -LiteralPath (Join-Path $d 'play-publish.json') -Raw | ConvertFrom-Json
    $commits = @($r.Calls | Where-Object { $_.Op -eq 'commit' })
    Assert-Case 'publish commits once' ($r.Code -eq 0 -and $commits.Count -eq 1 -and $rec.outcome -eq 'committed-automatic')
    Assert-Case 'one edit for phone and watch (rule 28)' ((Count-Op $r 'insert') -eq 1 -and (Count-Op $r 'upload') -eq 2 -and (Count-Op $r 'track-put') -eq 2 -and (Count-Op $r 'validate') -eq 1)
    Assert-Case 'the automatic commit carries the guard (8D)' ($commits[0].Uri -match '\?changesInReviewBehavior=ERROR_IF_IN_REVIEW$' -and $commits[0].Uri -notmatch 'changesNotSentForReview')
    Assert-Case 'the edit is not deleted after a commit' ((Count-Op $r 'delete') -eq 0)
    $ops = @($r.Calls.Op)
    Assert-Case 'the order of the calls' ($ops[0] -eq 'token' -and [array]::IndexOf($ops, 'insert') -gt [array]::IndexOf($ops, 'lifecycle') -and [array]::IndexOf($ops, 'commit') -eq ($ops.Count - 1) -and [array]::IndexOf($ops, 'validate') -gt [array]::LastIndexOf($ops, 'track-put'))
    Assert-Case 'lifecycle of every track before the edit and before the commit' ((Count-Op $r 'lifecycle') -eq 16)
    $put = $script:TrackState['wear:production']
    Assert-Case 'the watch track gets the code, status and three notes' ($put.releases[0].versionCodes[0] -eq '261120117' -and $put.releases[0].status -eq 'completed' -and (@($put.releases[0].releaseNotes.language) -join ',') -eq 'en-US,ru-RU,uk')
    $tokenCall = @($r.Calls | Where-Object { $_.Op -eq 'token' })[0]
    Assert-Case 'the token is a JWT bearer grant' ($tokenCall.Form.grant_type -eq 'urn:ietf:params:oauth:grant-type:jwt-bearer' -and ($tokenCall.Form.assertion -split '\.').Count -eq 3)
    Assert-Case 'API calls carry the bearer token' (@($r.Calls | Where-Object { $_.Op -ne 'token' -and $_.Token -ne 'test-token' }).Count -eq 0)
    $recText = Get-Content -LiteralPath (Join-Path $d 'play-publish.json') -Raw
    Assert-Case 'the key never reaches the output or the record' ($r.Out -notmatch 'PRIVATE KEY' -and $recText -notmatch 'PRIVATE KEY' -and $r.Out -notmatch [regex]::Escape($tokenCall.Form.assertion))
    Assert-Case 'the record names the guard, mode and both observations' ($rec.commit.requests[0].guard -eq $true -and $rec.observationAtStart.inReview -eq $false -and $null -ne $rec.observationBeforeCommit)
    Assert-Case 'the section 8.2 row is printed' ($r.Out -match '\| `2\.61\.1201\.120` \| 2026-12-01 \|.*automatic guard=True HTTP 200 ok -> committed-automatic')

    $r2 = Invoke-Mode Publish $d -Execute -Sha $sha
    Assert-Case 'a committed release is never published again' ($r2.Code -eq 1 -and $r2.Out -match 'STOP already-run' -and $r2.Calls.Count -eq 0)

    # ReadBack after the commit
    $script:Calls.Clear()
    $r = Invoke-Mode ReadBack $d -Execute -Sha $sha
    $ops = @($r.Calls.Op)
    $rb = Get-Content -LiteralPath (Join-Path $d 'play-readback.json') -Raw | ConvertFrom-Json
    Assert-Case 'read-back matches' ($r.Code -eq 0 -and $rb.match -eq $true -and $r.Out -match 'PLAY READBACK: PASS')
    Assert-Case 'read-back commits nothing and deletes its read edit' ((Count-Op $r 'commit') -eq 0 -and (Count-Op $r 'delete') -eq 1 -and (Count-Op $r 'track-get') -eq 2)
    Assert-Case 'the lifecycle is read after the read edit ended' ([array]::IndexOf($ops, 'lifecycle') -gt [array]::IndexOf($ops, 'delete') -and (Count-Op $r 'lifecycle') -eq 2)
    Assert-Case 'read-back names what it does not establish' ($r.Out -match 'not established here: review verdict')

    $script:TrackState['production'].releases[0].versionCodes = @('261115134')
    $r = Invoke-Mode ReadBack $d -Execute -Sha $sha
    Assert-Case 'read-back reports a mismatch and still deletes its edit' ($r.Code -eq 1 -and $r.Out -match 'MISMATCH' -and (Count-Op $r 'delete') -eq 1)

    # The held fallback, rule 18
    Reset-Sim
    $d = New-Release 'pub-held'
    $script:Handlers['commit'] = { param($m, $u) if ($u -notmatch 'changesNotSentForReview') { New-Answer 400 @{ error = @{ code = 400; message = 'Changes cannot be sent for review automatically. Please set the query parameter changesNotSentForReview to true.' } } } }
    $r = Invoke-Mode Publish $d -Execute -Sha (Get-AuthSha $d)
    $commits = @($r.Calls | Where-Object { $_.Op -eq 'commit' })
    Assert-Case 'held fallback after the naming refusal' ($r.Code -eq 0 -and $commits.Count -eq 2 -and $r.Out -match 'committed-held')
    Assert-Case 'the held commit carries the guard (8D)' ($commits[1].Uri -match 'changesNotSentForReview=true' -and $commits[1].Uri -match 'changesInReviewBehavior=ERROR_IF_IN_REVIEW')

    Reset-Sim
    $d = New-Release 'pub-held-refused'
    $script:Handlers['commit'] = { param($m, $u) if ($u -notmatch 'changesNotSentForReview') { New-Answer 400 'changesNotSentForReview must be set' } else { New-Answer 400 'Invalid request' } }
    $r = Invoke-Mode Publish $d -Execute -Sha (Get-AuthSha $d)
    Assert-Case 'no third commit after a refused held commit' ($r.Code -eq 1 -and (Count-Op $r 'commit') -eq 2 -and (Count-Op $r 'delete') -eq 1)

    Reset-Sim
    $d = New-Release 'pub-other-refusal'
    $script:Handlers['commit'] = { New-Answer 403 'The caller does not have permission' }
    $r = Invoke-Mode Publish $d -Execute -Sha (Get-AuthSha $d)
    Assert-Case 'no held commit after a refusal that does not name it' ($r.Code -eq 1 -and (Count-Op $r 'commit') -eq 1)

    Reset-Sim
    $d = New-Release 'pub-in-review'
    $script:Handlers['commit'] = { New-Answer 400 @{ error = @{ code = 400; message = 'Changes are already in review'; details = @(@{ reason = 'CHANGES_ALREADY_IN_REVIEW' }) } } }
    $r = Invoke-Mode Publish $d -Execute -Sha (Get-AuthSha $d)
    $rec = Get-Content -LiteralPath (Join-Path $d 'play-publish.json') -Raw | ConvertFrom-Json
    Assert-Case 'CHANGES_ALREADY_IN_REVIEW stops the commit path' ($r.Code -eq 1 -and (Count-Op $r 'commit') -eq 1 -and $rec.outcome -eq 'stopped-already-in-review')

    Reset-Sim
    $d = New-Release 'pub-lost'
    $script:Handlers['commit'] = { throw [System.Net.Http.HttpRequestException]::new('connection reset') }
    $r = Invoke-Mode Publish $d -Execute -Sha (Get-AuthSha $d)
    $rec = Get-Content -LiteralPath (Join-Path $d 'play-publish.json') -Raw | ConvertFrom-Json
    Assert-Case 'a lost commit answer is indeterminate, exit 3' ($r.Code -eq 3 -and $rec.outcome -eq 'indeterminate' -and $r.Out -match 'INDETERMINATE')
    Assert-Case 'a lost commit is never retried and its edit kept' ((Count-Op $r 'commit') -eq 1 -and (Count-Op $r 'delete') -eq 0)
    $r2 = Invoke-Mode Publish $d -Execute -Sha (Get-AuthSha $d)
    Assert-Case 'an indeterminate release is never published again' ($r2.Code -eq 1 -and $r2.Out -match 'STOP already-run' -and $r2.Calls.Count -eq 0)

    Reset-Sim
    $d = New-Release 'pub-503'
    $script:Handlers['commit'] = { New-Answer 503 'Service Unavailable' }
    $r = Invoke-Mode Publish $d -Execute -Sha (Get-AuthSha $d)
    Assert-Case 'a server error at commit is indeterminate' ($r.Code -eq 3 -and (Count-Op $r 'commit') -eq 1)

    Reset-Sim
    $d = New-Release 'pub-edit-deleted'
    $script:Handlers['upload'] = { New-Answer 400 @{ error = @{ code = 400; message = 'This Edit has been deleted.' } } }
    $r = Invoke-Mode Publish $d -Execute -Sha (Get-AuthSha $d)
    Assert-Case 'an edit-deleted answer is an invalidation (rule 19)' ($r.Code -eq 1 -and $r.Out -match 'edit-invalidated' -and (Count-Op $r 'commit') -eq 0 -and (Count-Op $r 'delete') -eq 0)

    Reset-Sim
    $d = New-Release 'pub-lifecycle-review'
    $script:Handlers['lifecycle'] = { param($m, $u) if ($u -match 'wear%3Aproduction') { New-Answer 200 @{ releases = @(@{ releaseName = 'x'; releaseLifecycleState = 'RELEASE_LIFECYCLE_STATE_IN_REVIEW' }) } } }
    $r = Invoke-Mode Publish $d -Execute -Sha (Get-AuthSha $d)
    Assert-Case 'a release in review on any track stops before the edit' ($r.Code -eq 1 -and $r.Out -match 'review-active' -and (Count-Op $r 'insert') -eq 0)

    Reset-Sim
    $d = New-Release 'pub-lifecycle-unavailable'
    $script:Handlers['lifecycle'] = { New-Answer 403 'forbidden' }
    $r = Invoke-Mode Publish $d -Execute -Sha (Get-AuthSha $d)
    Assert-Case 'an unavailable lifecycle neither stops nor clears (the observation governs)' ($r.Code -eq 0 -and (Count-Op $r 'commit') -eq 1)

    Reset-Sim
    $d = New-Release 'pub-stale-before-commit'
    $script:Handlers['validate'] = { $script:PlayNow = $baseNow.AddMinutes(20); $null }
    $r = Invoke-Mode Publish $d -Execute -Sha (Get-AuthSha $d)
    Assert-Case 'the observation is read again before the commit' ($r.Code -eq 1 -and $r.Out -match 'observation-stale' -and (Count-Op $r 'commit') -eq 0 -and (Count-Op $r 'delete') -eq 1)

    Reset-Sim
    $d = New-Release 'pub-upload-mismatch'
    $script:Handlers['upload'] = { New-Answer 200 @{ versionCode = 261120112; sha256 = ('c' * 64) } }
    $r = Invoke-Mode Publish $d -Execute -Sha (Get-AuthSha $d)
    Assert-Case 'stored bytes that differ stop the release and abandon the edit' ($r.Code -eq 1 -and $r.Out -match 'upload-mismatch' -and (Count-Op $r 'commit') -eq 0 -and (Count-Op $r 'delete') -eq 1)

    Reset-Sim
    $d = New-Release 'pub-present-same'
    $phoneSha = (Get-FileHash -LiteralPath (Join-Path $d 'phone-store-release.aab') -Algorithm SHA256).Hash.ToLowerInvariant()
    $script:Handlers['upload'] = { param($m, $u, $b, $fp) if ((Split-Path -Leaf $fp) -like 'phone*') { New-Answer 403 'APK specifies a version code that has already been used.' } }
    $script:Handlers['bundles-list'] = { New-Answer 200 @{ bundles = @(@{ versionCode = 261120112; sha256 = $phoneSha }) } }
    $r = Invoke-Mode Publish $d -Execute -Sha (Get-AuthSha $d)
    $rec = Get-Content -LiteralPath (Join-Path $d 'play-publish.json') -Raw | ConvertFrom-Json
    Assert-Case 'a held code with the same bytes is used' ($r.Code -eq 0 -and @($rec.uploads | Where-Object { $_.result -eq 'present' }).Count -eq 1)

    Reset-Sim
    $d = New-Release 'pub-present-other'
    $script:Handlers['upload'] = { param($m, $u, $b, $fp) if ((Split-Path -Leaf $fp) -like 'phone*') { New-Answer 403 'APK specifies a version code that has already been used.' } }
    $script:Handlers['bundles-list'] = { New-Answer 200 @{ bundles = @(@{ versionCode = 261120112; sha256 = ('d' * 64) }) } }
    $r = Invoke-Mode Publish $d -Execute -Sha (Get-AuthSha $d)
    Assert-Case 'a held code with other bytes stops' ($r.Code -eq 1 -and $r.Out -match 'version-code-present' -and (Count-Op $r 'commit') -eq 0)

    Reset-Sim
    $d = New-Release 'pub-phone-only' -PhoneOnly
    $r = Invoke-Mode Publish $d -Execute -Sha (Get-AuthSha $d)
    Assert-Case 'a phone-only release: one upload, one track, one commit' ($r.Code -eq 0 -and (Count-Op $r 'upload') -eq 1 -and (Count-Op $r 'track-put') -eq 1 -and (Count-Op $r 'commit') -eq 1)

    Reset-Sim
    $d = New-Release 'pub-bad-key'
    $env:SZA_PLAY_SERVICE_ACCOUNT_JSON = $garbageKey
    $r = Invoke-Mode Publish $d -Execute -Sha (Get-AuthSha $d)
    $env:SZA_PLAY_SERVICE_ACCOUNT_JSON = $keyFile
    Assert-Case 'an unreadable key stops before any request' ($r.Code -eq 1 -and $r.Out -match 'STOP key-invalid' -and $r.Calls.Count -eq 0)
}
finally {
    $env:SZA_PLAY_SERVICE_ACCOUNT_JSON = $savedEnv.key
    $env:DEVICEINFO_TIER = $savedEnv.tier
    $env:CLAUDECODE = $savedEnv.claude
    Remove-Item -LiteralPath $work -Recurse -Force -ErrorAction SilentlyContinue
}

if ($failed -gt 0) {
    Write-Host "test-play-publisher: FAIL ($passed passed, $failed failed)" -ForegroundColor Red
    exit 1
}
Write-Host "test-play-publisher: PASS ($passed expectations)" -ForegroundColor Green
exit 0
