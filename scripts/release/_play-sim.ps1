# Shared fixtures of the release self-tests (test-play-publisher.ps1, test-ship.ps1): a release folder and record, a
# throwaway service account key and the simulated Play Developer API. Dot-sourced after PlayPublisher.ps1 by a script
# that has set $work, $repoRoot, $baseNow and $script:PlayRecordPath; never run directly. No request leaves the machine.

# The producer of the bundle gate verdict, taken from check-play-upload.ps1 itself.
$gateAst = [System.Management.Automation.Language.Parser]::ParseFile((Join-Path $PSScriptRoot 'check-play-upload.ps1'), [ref]$null, [ref]$null)
$gateFn = $gateAst.FindAll({ param($n) $n -is [System.Management.Automation.Language.FunctionDefinitionAst] -and $n.Name -eq 'New-PlayUploadVerdict' }, $true)
foreach ($fn in $gateFn) { Invoke-Expression $fn.Extent.Text }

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
    Write-FileDoText -Path $script:PlayRecordPath -Text (($rows -join [Environment]::NewLine) + [Environment]::NewLine)
}

function Get-Codes([string] $Version) {
    $instant = $Version -replace '\.', ''
    return @{ phone = (Convert-InstantToStamp -Instant $instant -Family 'phone').Code; wear = (Convert-InstantToStamp -Instant $instant -Family 'wear').Code }
}

function Write-Json([string] $Path, $Object) { Write-FileDoText -Path $Path -Text (($Object | ConvertTo-Json -Depth 8) + [Environment]::NewLine) }

# One release folder; $Edit changes the inputs before they are written.
function New-Release([string] $Name, [string] $Version = '2.61.1201.120', [scriptblock] $Edit, [switch] $PhoneOnly) {
    $dir = Join-Path $work $Name
    New-FileDoDirectory -Path $dir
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

    foreach ($fam in 'phone', 'wear') { Write-FileDoText -Path ((Join-Path $dir "$fam-bytes.bin")) -Text ($f.bytes[$fam]) }
    foreach ($a in $f.artifacts) {
        $file = Join-Path $dir $a.file
        if (-not (Test-FileDoPath -Path $file) -and $a.file -notmatch '\.\.') { Write-FileDoText -Path ($file) -Text ($f.bytes[$a.family]) }
    }
    Write-Json (Join-Path $dir 'release-notes.json') $f.notes
    $dirHashes = Get-FileDoDirSha256Map -Path $dir
    $authArtifacts = foreach ($a in $f.artifacts) {
        $file = [IO.Path]::GetFullPath((Join-Path $dir $a.file))
        $sha = if ($dirHashes.ContainsKey($file)) { $dirHashes[$file] }
               elseif (Test-FileDoPath -Path $file -PathType Leaf) { Get-FileDoSha256 -Path $file }
               else { '00' }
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
    $notesFull = [IO.Path]::GetFullPath((Join-Path $dir 'release-notes.json'))
    $f.auth.notesSha256 = if ($dirHashes.ContainsKey($notesFull)) { $dirHashes[$notesFull].ToUpperInvariant() } else { Get-FileDoSha256 -Path $notesFull -Upper }
    $f.auth.artifacts = @($authArtifacts)
    Write-Json (Join-Path $dir 'play-authorization.json') $f.auth
    Write-Json (Join-Path $dir 'preflight.json') $f.preflight
    Write-Json (Join-Path $dir 'console-observation.json') $f.observation
    return $dir
}

function Get-AuthSha([string] $Dir) { return (Get-FileDoSha256 -Path (Join-Path $Dir 'play-authorization.json')) }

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
            $sha = Get-FileDoSha256 -Path $FilePath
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

# A throwaway service account key outside every repository.
$keyDir = Join-Path $work 'key'
New-FileDoDirectory -Path $keyDir
$rsa = [System.Security.Cryptography.RSA]::Create(2048)
$pem = $rsa.ExportPkcs8PrivateKeyPem(); $rsa.Dispose()
$keyFile = Join-Path $keyDir 'sa.json'
Write-Json $keyFile ([ordered]@{ type = 'service_account'; client_email = 'publisher@test.iam.gserviceaccount.com'; private_key = $pem; token_uri = 'https://oauth2.googleapis.com/token' })
$garbageKey = Join-Path $keyDir 'garbage.json'
Write-FileDoText -Path $garbageKey -Text ('this is not a key' + [Environment]::NewLine)
