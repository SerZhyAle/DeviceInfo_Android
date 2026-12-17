# The guarded Play Developer API publisher of DeviceInfo (DEVINF-0063) for the one application id com.sza.deviceinfo,
# phone and watch. Dot-sourced by publish-play-release.ps1 (the entry) and test-play-publisher.ps1 (the self-test);
# never run directly. It carries out the canon's store-publish Google Play reference section 7 under GOOGLE-PLAY 0.4:
#   rule 18  the automatic commit first, the held commit only after the refusal that names its parameter, never a retry;
#   rule 19  one work session per application id (an operating-system lock), an edit-deleted answer is an invalidation;
#   rule 20  read-back by an edit read and by the lifecycle GET, kept apart from review, claims and public serving;
#   rule 22  (8C) no upload without an accepted prior artifact of the family and a PASS of the bundle gate;
#   rule 26  release notes in en-US, ru-RU and uk, each within 500 characters;
#   rule 28  one release, one edit, one successful commit: phone and watch together;
#   rule 29  (8D) changesInReviewBehavior=ERROR_IF_IN_REVIEW on the automatic and the held commit.
# Every stop is an exception whose message starts with `STOP <code>:`. Nothing here reads the key or opens a connection
# unless a live mode runs. Seams for the self-test: $script:PlayTransport (replaces the HTTP client), $script:PlayNow
# (a fixed clock), $script:PlayLockDir, $script:PlayRecordPath and $script:PlayRepoRoot.

$script:PlayApplicationId = 'com.sza.deviceinfo'
$script:PlayApiRoot = 'https://androidpublisher.googleapis.com/androidpublisher/v3/applications'
$script:PlayUploadRoot = 'https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications'
$script:PlayScope = 'https://www.googleapis.com/auth/androidpublisher'
$script:PlayGuard = 'changesInReviewBehavior=ERROR_IF_IN_REVIEW'
$script:PlayNoteLanguages = @('en-US', 'ru-RU', 'uk')
$script:PlayFamilyTracks = [ordered]@{
    phone = @('internal', 'alpha', 'beta', 'production')
    wear  = @('wear:internal', 'wear:alpha', 'wear:beta', 'wear:production')
}
$script:PlayObservationMaxMinutes = 15
if (-not $script:PlayRepoRoot) { $script:PlayRepoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot) }
. (Join-Path $script:PlayRepoRoot 'scripts/filedo-cli.ps1')
if (-not $script:PlayRecordPath) { $script:PlayRecordPath = Join-Path $script:PlayRepoRoot 'publishing/play/listing/PLAY_RELEASE_RECORD.md' }

# --- small helpers ---------------------------------------------------------------------------------------------------

function Stop-Play([string] $Code, [string] $Message) {
    throw [System.InvalidOperationException]::new("STOP ${Code}: $Message")
}

function Get-PlayNow {
    if ($script:PlayNow) { return [datetimeoffset]$script:PlayNow }
    return [datetimeoffset]::Now
}

function Get-PlayProp($Object, [string] $Name) {
    if ($null -eq $Object) { return $null }
    if ($Object -is [System.Collections.IDictionary]) { return $Object[$Name] }
    $p = $Object.PSObject.Properties[$Name]
    if ($p) { return $p.Value }
    return $null
}

function Read-PlayJsonFile([string] $Path, [string] $What) {
    if (-not $Path -or -not (Test-Path -LiteralPath $Path -PathType Leaf)) { Stop-Play 'input-missing' "$What is missing ($Path)" }
    try { return (Get-Content -LiteralPath $Path -Raw -Encoding utf8 | ConvertFrom-Json) }
    catch { Stop-Play 'input-invalid' "$What is not valid JSON ($Path)" }
}

function Get-PlayFileSha256([string] $Path, [hashtable] $DirHashMap = $null) {
    $full = [IO.Path]::GetFullPath($Path)
    if ($null -ne $DirHashMap -and $DirHashMap.ContainsKey($full)) { return $DirHashMap[$full] }
    return (Get-FileDoSha256 -Path $full)
}

# A file the authorization names: a plain name or a relative path that stays inside the release folder.
function Resolve-PlayReleaseFile([string] $ReleaseDir, [string] $Relative, [string] $What) {
    if ([string]::IsNullOrWhiteSpace($Relative) -or [IO.Path]::IsPathRooted($Relative)) {
        Stop-Play 'authorization-invalid' "$What must be a path inside the release folder, got '$Relative'"
    }
    $full = [IO.Path]::GetFullPath((Join-Path $ReleaseDir $Relative))
    $root = [IO.Path]::GetFullPath($ReleaseDir).TrimEnd('\', '/') + [IO.Path]::DirectorySeparatorChar
    if (-not $full.StartsWith($root, [StringComparison]::OrdinalIgnoreCase)) {
        Stop-Play 'authorization-invalid' "$What leaves the release folder ('$Relative')"
    }
    return $full
}

function Test-PlayInsideRepository([string] $Path) {
    $repo = [IO.Path]::GetFullPath($script:PlayRepoRoot).TrimEnd('\', '/') + [IO.Path]::DirectorySeparatorChar
    if ($Path.StartsWith($repo, [StringComparison]::OrdinalIgnoreCase)) { return $true }
    $dir = Split-Path -Parent $Path
    while ($dir) {
        if (Test-Path -LiteralPath (Join-Path $dir '.git')) { return $true }
        $parent = Split-Path -Parent $dir
        if ($parent -eq $dir) { break }
        $dir = $parent
    }
    return $false
}

# --- the release record: accepted prior artifacts (section 5) --------------------------------------------------------

# Every bundle row of section 5 whose track cell names a track: the evidence of an accepted prior artifact (8C).
function Read-PlayPriorArtifacts([string] $RecordPath) {
    if (-not (Test-Path -LiteralPath $RecordPath -PathType Leaf)) { Stop-Play 'input-missing' "the release record is missing ($RecordPath)" }
    $inSection = $false
    $rows = [System.Collections.Generic.List[object]]::new()
    foreach ($line in Get-Content -LiteralPath $RecordPath -Encoding utf8) {
        if ($line -match '^##\s+(\d+)\.') { $inSection = ($Matches[1] -eq '5'); continue }
        if (-not $inSection -or $line -notmatch '^\s*\|') { continue }
        $cells = @($line.Trim().Trim('|') -split '\|' | ForEach-Object { $_.Trim() -replace '`', '' })
        if ($cells.Count -lt 4 -or $cells[2] -notmatch '^\d+$') { continue }
        $tracks = @($cells[3] -split ',' | ForEach-Object { $_.Trim() } | Where-Object { $_ -and $_ -ne '-' })
        if (-not $tracks.Count) { continue }
        $rows.Add([pscustomobject]@{ versionName = $cells[0]; family = $cells[1].ToLowerInvariant(); versionCode = [long]$cells[2]; tracks = $tracks })
    }
    return $rows.ToArray()
}

# PACKAGE-VERSIONING, Android profile (scripts/release/VersionStamp.ps1): the code divided by ten is the first eight digits
# of the version name's instant, and its last digit sits in the family's band (phone 0..5, watch 6..9).
function Test-PlayVersionCode([string] $VersionName, [string] $Family, [long] $Code) {
    if ($VersionName -notmatch '^(\d)\.(\d{2})\.(\d{4})\.(\d{3})$') { return $false }
    $instant = $Matches[1] + $Matches[2] + $Matches[3] + $Matches[4]
    if ([long][math]::Floor($Code / 10) -ne [long]$instant.Substring(0, 8)) { return $false }
    $digit = $Code % 10
    if ($Family -eq 'phone') { return ($digit -ge 0 -and $digit -le 5) }
    return ($digit -ge 6 -and $digit -le 9)
}

# --- the release binding ---------------------------------------------------------------------------------------------

# Judges every written input of one release and returns the batch, or stops. Opens no connection and reads no key.
# The release folder holds: play-authorization.json (the owner's order), preflight.json (the written pre-flight PASS),
# play-upload-<family>.json (check-play-upload.ps1 -VerdictOut), the release notes and the AABs it names.
function Resolve-PlayRelease([string] $ReleaseDir) {
    if (-not $ReleaseDir -or -not (Test-Path -LiteralPath $ReleaseDir -PathType Container)) { Stop-Play 'input-missing' "the release folder is missing ($ReleaseDir)" }
    $ReleaseDir = [IO.Path]::GetFullPath($ReleaseDir)
    $releaseHashes = Get-FileDoDirSha256Map -Path $ReleaseDir
    $authPath = Join-Path $ReleaseDir 'play-authorization.json'
    $auth = Read-PlayJsonFile $authPath 'the authorization record (play-authorization.json)'
    $authSha = Get-PlayFileSha256 $authPath $releaseHashes

    if ((Get-PlayProp $auth 'applicationId') -cne $script:PlayApplicationId) { Stop-Play 'authorization-invalid' "the authorization names '$(Get-PlayProp $auth 'applicationId')', not $($script:PlayApplicationId)" }
    $version = [string](Get-PlayProp $auth 'version')
    if ($version -notmatch '^\d\.\d{2}\.\d{4}\.\d{3}$') { Stop-Play 'authorization-invalid' "'$version' is not a DeviceInfo version name" }
    if ([string]::IsNullOrWhiteSpace([string](Get-PlayProp $auth 'ownerOrder'))) { Stop-Play 'no-order' 'the authorization carries no owner order for this exact release' }
    $orderedOn = [datetime]::MinValue
    if (-not [datetime]::TryParseExact([string](Get-PlayProp $auth 'orderedOn'), 'yyyy-MM-dd', [cultureinfo]::InvariantCulture, 'None', [ref]$orderedOn)) {
        Stop-Play 'no-order' 'the authorization carries no order date (orderedOn, yyyy-MM-dd)'
    }
    $writes = @(Get-PlayProp $auth 'authorizedWrites')
    foreach ($w in 'upload', 'commit') {
        if ($writes -notcontains $w) { Stop-Play 'authorization-invalid' "the order does not authorize '$w' (authorizedWrites)" }
    }
    $pending = Get-PlayProp $auth 'expectedPendingChanges'
    if ($pending -isnot [int] -and $pending -isnot [long] -or $pending -lt 0) { Stop-Play 'authorization-invalid' 'expectedPendingChanges must be a count of the unsent Console changes the order includes' }

    $preflight = Read-PlayJsonFile (Join-Path $ReleaseDir 'preflight.json') 'the written pre-flight verdict (preflight.json)'
    if ((Get-PlayProp $preflight 'version') -ne $version -or (Get-PlayProp $preflight 'verdict') -cne 'PASS') {
        Stop-Play 'no-preflight-pass' "no written pre-flight PASS names $version"
    }

    $notesPath = Resolve-PlayReleaseFile $ReleaseDir ([string](Get-PlayProp $auth 'notes')) 'notes'
    if (-not (Test-Path -LiteralPath $notesPath -PathType Leaf) -or (Get-PlayFileSha256 $notesPath $releaseHashes) -ne ([string](Get-PlayProp $auth 'notesSha256')).ToLowerInvariant()) {
        Stop-Play 'notes' 'the release notes are missing or differ from the authorized hash (notesSha256)'
    }
    $notesDoc = Read-PlayJsonFile $notesPath 'the release notes'
    $languages = @($notesDoc.PSObject.Properties.Name | Sort-Object)
    if (($languages -join ',') -cne (($script:PlayNoteLanguages | Sort-Object) -join ',')) {
        Stop-Play 'notes' "the notes need exactly $($script:PlayNoteLanguages -join ', ') (uk, never uk-UA; rule 26), got $($languages -join ', ')"
    }
    $notes = @(foreach ($lang in $script:PlayNoteLanguages) {
            $text = [string]$notesDoc.$lang
            if ([string]::IsNullOrWhiteSpace($text) -or $text.Length -gt 500) { Stop-Play 'notes' "the $lang note is empty or longer than 500 characters (rule 26)" }
            [pscustomobject]@{ language = $lang; text = $text }
        })

    $prior = @(Read-PlayPriorArtifacts $script:PlayRecordPath)
    $usedCodes = @($prior | ForEach-Object { $_.versionCode })
    $maxUsed = if ($usedCodes.Count) { ($usedCodes | Measure-Object -Maximum).Maximum } else { 0 }

    $artifacts = @(foreach ($a in @(@(Get-PlayProp $auth 'artifacts') | Where-Object { $null -ne $_ })) {
            $family = [string](Get-PlayProp $a 'family')
            if (-not $script:PlayFamilyTracks.Contains($family)) { Stop-Play 'authorization-invalid' "unknown family '$family' (phone or wear)" }
            $file = Resolve-PlayReleaseFile $ReleaseDir ([string](Get-PlayProp $a 'file')) "the $family bundle"
            if (-not (Test-Path -LiteralPath $file -PathType Leaf)) { Stop-Play 'artifact-missing' "the $family bundle is not in the release folder ($(Get-PlayProp $a 'file'))" }
            $sha = Get-PlayFileSha256 $file $releaseHashes
            if ($sha -ne ([string](Get-PlayProp $a 'sha256')).ToLowerInvariant()) { Stop-Play 'artifact-mismatch' "the $family bundle bytes differ from the authorized SHA-256" }
            $code = [long](Get-PlayProp $a 'versionCode')
            if (-not (Test-PlayVersionCode $version $family $code)) { Stop-Play 'version-code' "$code is not the $family code of $version (PACKAGE-VERSIONING bands)" }
            if ($code -le $maxUsed) { Stop-Play 'version-code' "$code is not above every code the app has used ($maxUsed; rule 6)" }
            $track = [string](Get-PlayProp $a 'track')
            if ($script:PlayFamilyTracks[$family] -cnotcontains $track) { Stop-Play 'track' "a $family bundle goes to $($script:PlayFamilyTracks[$family] -join ', '), not '$track' (rule 12)" }
            $status = [string](Get-PlayProp $a 'status')
            if ($status -cnotin @('completed', 'draft')) { Stop-Play 'authorization-invalid' "the $family release status must be completed or draft, not '$status' (a staged rollout is its own decision)" }
            $priorRows = @($prior | Where-Object { $_.family -eq $family })
            if (-not $priorRows.Count) { Stop-Play 'first-aab' "the release record holds no accepted prior $family artifact: stop before upload (GOOGLE-PLAY 0.4 section 8C)" }

            $verdictPath = Join-Path $ReleaseDir "play-upload-$family.json"
            $v = Read-PlayJsonFile $verdictPath "the $family bundle gate verdict (check-play-upload.ps1 -VerdictOut)"
            $same = (Get-PlayProp $v 'tool') -eq 'check-play-upload' -and (Get-PlayProp $v 'family') -eq $family -and
                ([string](Get-PlayProp $v 'sha256')).ToLowerInvariant() -eq $sha -and [long](Get-PlayProp $v 'versionCode') -eq $code -and
                (Get-PlayProp $v 'versionName') -eq $version -and (Get-PlayProp $v 'applicationId') -ceq $script:PlayApplicationId
            if (-not $same) { Stop-Play 'upload-check' "the $family bundle gate verdict judged other bytes, another code or another version" }
            if ((Get-PlayProp $v 'verdict') -cne 'PASS' -or (Get-PlayProp $v 'allowSameBaseline') -ne $false) { Stop-Play 'upload-check' "the $family bundle gate verdict is not a PASS against the previous baseline" }
            $fgs = Get-PlayProp $v 'foregroundService'
            [pscustomobject]@{
                family = $family; file = $file; name = (Split-Path -Leaf $file); sha256 = $sha; versionCode = $code; track = $track; status = $status
                priorCode = ($priorRows | Sort-Object versionCode -Descending | Select-Object -First 1).versionCode
                newForegroundService = @(Get-PlayProp $fgs 'new'); declaredForegroundService = @(Get-PlayProp $fgs 'declared')
            }
        })
    if (-not $artifacts.Count) { Stop-Play 'authorization-invalid' 'the authorization lists no artifact' }
    if (@($artifacts.family | Select-Object -Unique).Count -ne $artifacts.Count) { Stop-Play 'authorization-invalid' 'the authorization lists a family twice: one release carries at most one phone and one watch bundle' }

    return [pscustomobject]@{
        applicationId = $script:PlayApplicationId; version = $version; releaseDir = $ReleaseDir
        authorizationSha256 = $authSha; ownerOrder = [string](Get-PlayProp $auth 'ownerOrder'); orderedOn = $orderedOn.ToString('yyyy-MM-dd')
        expectedPendingChanges = [int]$pending; notes = $notes; artifacts = $artifacts
    }
}

# The key file named by SZA_PLAY_SERVICE_ACCOUNT_JSON: present, and outside this repository and every other one.
# Only its existence and location are judged here; its content is read by Get-PlayAccessToken alone.
function Get-PlayKeyPath {
    $path = $env:SZA_PLAY_SERVICE_ACCOUNT_JSON
    if ([string]::IsNullOrWhiteSpace($path)) { Stop-Play 'key-missing' 'SZA_PLAY_SERVICE_ACCOUNT_JSON is not set' }
    if (-not (Test-Path -LiteralPath $path -PathType Leaf)) { Stop-Play 'key-missing' 'SZA_PLAY_SERVICE_ACCOUNT_JSON names no file' }
    $full = [IO.Path]::GetFullPath($path)
    if (Test-PlayInsideRepository $full) { Stop-Play 'key-location' 'the service account key sits inside a repository; move it outside every repository' }
    return $full
}

# --- serialization, rule 19 -------------------------------------------------------------------------------------------

# One publisher run or release-ledger probe per application id at a time, across every tool on this machine. The
# operating system holds the lock while the stream is open, so a crashed run leaves none behind. Console writes stay
# serialized by the release flow.
function Enter-PlayLock {
    $dir = if ($script:PlayLockDir) {
        $script:PlayLockDir
    }
    elseif (-not [string]::IsNullOrWhiteSpace($env:LOCALAPPDATA)) {
        Join-Path $env:LOCALAPPDATA 'sza\play-publishing'
    }
    else {
        Join-Path $HOME '.local/state/sza/play-publishing'
    }
    New-FileDoDirectory -Path $dir
    $path = Join-Path $dir "$($script:PlayApplicationId).lock"
    try { $stream = [IO.File]::Open($path, [IO.FileMode]::OpenOrCreate, [IO.FileAccess]::ReadWrite, [IO.FileShare]::None) }
    catch [System.IO.IOException] { Stop-Play 'serialization' "another publisher run holds the work session of $($script:PlayApplicationId) ($path)" }
    $text = [Text.Encoding]::UTF8.GetBytes("pid $PID since $((Get-PlayNow).ToString('o'))")
    $stream.SetLength(0); $stream.Write($text, 0, $text.Length); $stream.Flush()
    return $stream
}

# --- Publishing overview, attested by the owner (rule 20: the API cannot see review state) ----------------------------

function Test-PlayConsoleObservation([string] $Path, $Plan) {
    $o = Read-PlayJsonFile $Path 'the Console observation (Publishing overview)'
    if ((Get-PlayProp $o 'applicationId') -cne $Plan.applicationId) { Stop-Play 'review-unknown' 'the Console observation names another application id' }
    $at = [datetimeoffset]::MinValue
    if (-not [datetimeoffset]::TryParse([string](Get-PlayProp $o 'observedAt'), [cultureinfo]::InvariantCulture, [Globalization.DateTimeStyles]::None, [ref]$at)) {
        Stop-Play 'review-unknown' 'the Console observation carries no time (observedAt)'
    }
    $age = ((Get-PlayNow) - $at).TotalMinutes
    if ($age -gt $script:PlayObservationMaxMinutes -or $age -lt -2) { Stop-Play 'observation-stale' "the Console observation is $([math]::Round($age, 1)) minutes old (at most $($script:PlayObservationMaxMinutes)); read Publishing overview again" }
    $inReview = Get-PlayProp $o 'inReview'
    if ($inReview -isnot [bool]) { Stop-Play 'review-unknown' 'the Console observation does not state inReview as true or false' }
    if ($inReview) { Stop-Play 'review-active' 'a submission of the app is in review: nothing is committed (rule 29)' }
    if ((Get-PlayProp $o 'consoleWritesQuiet') -ne $true) { Stop-Play 'console-write' 'no attestation that every Console write of the app has stopped (rule 19)' }
    $pending = Get-PlayProp $o 'pendingChanges'
    if ($pending -isnot [int] -and $pending -isnot [long]) { Stop-Play 'pending-unknown' 'the unsent Console changes are not counted (pendingChanges)' }
    if ([int]$pending -ne $Plan.expectedPendingChanges) { Stop-Play 'pending-mismatch' "Publishing overview holds $pending unsent changes, the order expects $($Plan.expectedPendingChanges): an automatic commit would send a batch the owner did not order" }
    return [pscustomobject]@{ observedAt = $at.ToString('o'); ageMinutes = [math]::Round($age, 1); inReview = $false; pendingChanges = [int]$pending }
}

# --- HTTP ----------------------------------------------------------------------------------------------------------

function Send-PlayHttpRequest([string] $Method, [string] $Uri, $Body, [string] $FilePath, [string] $Token, $Form) {
    $client = [System.Net.Http.HttpClient]::new()
    $client.Timeout = [TimeSpan]::FromMinutes(15)
    $message = [System.Net.Http.HttpRequestMessage]::new([System.Net.Http.HttpMethod]::new($Method), $Uri)
    $file = $null
    try {
        if ($Token) { $message.Headers.Authorization = [System.Net.Http.Headers.AuthenticationHeaderValue]::new('Bearer', $Token) }
        if ($FilePath) {
            $file = [IO.File]::OpenRead($FilePath)
            $message.Content = [System.Net.Http.StreamContent]::new($file)
            $message.Content.Headers.ContentType = [System.Net.Http.Headers.MediaTypeHeaderValue]::new('application/octet-stream')
        }
        elseif ($Form) {
            $pairs = [System.Collections.Generic.Dictionary[string, string]]::new()
            foreach ($k in $Form.Keys) { $pairs[[string]$k] = [string]$Form[$k] }
            $message.Content = [System.Net.Http.FormUrlEncodedContent]::new($pairs)
        }
        elseif ($null -ne $Body) {
            $message.Content = [System.Net.Http.StringContent]::new(($Body | ConvertTo-Json -Depth 8 -Compress), [Text.Encoding]::UTF8, 'application/json')
        }
        elseif ($Method -eq 'POST') {
            # validate and commit carry no body; Google answers 411 to a POST without Content-Length.
            $message.Content = [System.Net.Http.StringContent]::new('', [Text.Encoding]::UTF8, 'application/json')
        }
        $response = $client.SendAsync($message).GetAwaiter().GetResult()
        $text = $response.Content.ReadAsStringAsync().GetAwaiter().GetResult()
        return [pscustomobject]@{ Status = [int]$response.StatusCode; Body = $text }
    }
    catch { return [pscustomobject]@{ Status = 0; Body = "no response: $($_.Exception.GetType().Name)" } }
    finally {
        if ($file) { $file.Dispose() }
        $message.Dispose(); $client.Dispose()
    }
}

# Every request goes through here; a thrown transport is a lost response, never a refusal.
function Invoke-PlayRequest([string] $Method, [string] $Uri, $Body = $null, [string] $FilePath = '', [string] $Token = '', $Form = $null) {
    try {
        $raw = if ($script:PlayTransport) { & $script:PlayTransport $Method $Uri $Body $FilePath $Token $Form }
        else { Send-PlayHttpRequest $Method $Uri $Body $FilePath $Token $Form }
    }
    catch { $raw = [pscustomobject]@{ Status = 0; Body = "no response: $($_.Exception.GetType().Name)" } }
    $text = [string](Get-PlayProp $raw 'Body')
    $json = $null
    if ($text -and $text.TrimStart().StartsWith('{')) { try { $json = $text | ConvertFrom-Json } catch { $json = $null } }
    return [pscustomobject]@{ Status = [int](Get-PlayProp $raw 'Status'); Text = $text; Json = $json }
}

# What a failed answer means. A lost response, a timeout and a server error are indeterminate: the request may have
# taken effect (rule 18, S2346 of FastMediaSorter Android).
function Get-PlayAnswerKind($Response) {
    $s = $Response.Status; $t = [string]$Response.Text
    if ($s -ge 200 -and $s -lt 300) { return 'ok' }
    if ($s -eq 0 -or $s -eq 408 -or $s -ge 500) { return 'indeterminate' }
    if ($t -match 'CHANGES_ALREADY_IN_REVIEW') { return 'already-in-review' }
    if ($t -match '(?i)edit has been deleted') { return 'edit-deleted' }
    if ($s -eq 400 -and $t -match 'changesNotSentForReview') { return 'held-required' }
    return 'refused'
}

function ConvertTo-PlayBase64Url([byte[]] $Bytes) {
    return [Convert]::ToBase64String($Bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}

# The service-account JWT bearer grant. The key content stays in this function: never printed, never written.
function Get-PlayAccessToken([string] $KeyPath) {
    try { $key = Get-Content -LiteralPath $KeyPath -Raw -Encoding utf8 | ConvertFrom-Json }
    catch { Stop-Play 'key-invalid' 'the service account key file is not JSON' }
    $email = [string](Get-PlayProp $key 'client_email')
    $pem = [string](Get-PlayProp $key 'private_key')
    if (-not $email -or -not $pem) { Stop-Play 'key-invalid' 'the service account key file lacks client_email or private_key' }
    $audience = [string](Get-PlayProp $key 'token_uri')
    if (-not $audience) { $audience = 'https://oauth2.googleapis.com/token' }
    $now = (Get-PlayNow).ToUnixTimeSeconds()
    $header = ConvertTo-PlayBase64Url ([Text.Encoding]::UTF8.GetBytes('{"alg":"RS256","typ":"JWT"}'))
    $claims = [ordered]@{ iss = $email; scope = $script:PlayScope; aud = $audience; iat = $now; exp = $now + 3000 }
    $payload = ConvertTo-PlayBase64Url ([Text.Encoding]::UTF8.GetBytes(($claims | ConvertTo-Json -Compress)))
    $rsa = [System.Security.Cryptography.RSA]::Create()
    try {
        try { $rsa.ImportFromPem($pem) } catch { Stop-Play 'key-invalid' 'the private key of the service account could not be read' }
        $signature = $rsa.SignData([Text.Encoding]::ASCII.GetBytes("$header.$payload"), [System.Security.Cryptography.HashAlgorithmName]::SHA256,
            [System.Security.Cryptography.RSASignaturePadding]::Pkcs1)
    }
    finally { $rsa.Dispose() }
    $form = [ordered]@{ grant_type = 'urn:ietf:params:oauth:grant-type:jwt-bearer'; assertion = "$header.$payload.$(ConvertTo-PlayBase64Url $signature)" }
    $r = Invoke-PlayRequest 'POST' $audience -Form $form
    $token = [string](Get-PlayProp $r.Json 'access_token')
    if ($r.Status -ne 200 -or -not $token) { Stop-Play 'auth-failed' "the token request answered HTTP $($r.Status)" }
    return $token
}

# --- API operations ------------------------------------------------------------------------------------------------

function Get-PlayEditUri([string] $EditId) { return "$($script:PlayApiRoot)/$($script:PlayApplicationId)/edits/$EditId" }

function New-PlayEdit([string] $Token) {
    $r = Invoke-PlayRequest 'POST' "$($script:PlayApiRoot)/$($script:PlayApplicationId)/edits" @{} -Token $Token
    $id = [string](Get-PlayProp $r.Json 'id')
    if ((Get-PlayAnswerKind $r) -ne 'ok' -or -not $id) { Stop-Play 'edit-refused' "edits.insert answered HTTP $($r.Status)" }
    return $id
}

function Remove-PlayEdit([string] $EditId, [string] $Token) {
    return (Invoke-PlayRequest 'DELETE' (Get-PlayEditUri $EditId) -Token $Token).Status
}

# applications.tracks.releases.list: a GET that opens no edit (rule 20 as amended in 8B). It can add a stop and never
# clears one: its availability for this account is Unverified, and an absent entry proves nothing.
function Get-PlayLifecycle([string] $Track, [string] $Token) {
    $r = Invoke-PlayRequest 'GET' "$($script:PlayApiRoot)/$($script:PlayApplicationId)/tracks/$([uri]::EscapeDataString($Track))/releases" -Token $Token
    $releases = @(@(Get-PlayProp $r.Json 'releases') | Where-Object { $null -ne $_ } | ForEach-Object {
            [pscustomobject]@{
                name = Get-PlayProp $_ 'releaseName'; state = [string](Get-PlayProp $_ 'releaseLifecycleState')
                versionCodes = @(@(Get-PlayProp $_ 'activeArtifacts') | Where-Object { $null -ne $_ } | ForEach-Object { [string](Get-PlayProp $_ 'versionCode') })
            }
        })
    $availability = if ($r.Status -eq 200) { 'read' } elseif ($r.Status -eq 404) { 'absent' } else { 'unavailable' }
    return [pscustomobject]@{ track = $Track; observedAt = (Get-PlayNow).ToString('o'); availability = $availability; httpStatus = $r.Status; releases = $releases }
}

# The lifecycle of every track of both families; a release in review anywhere in the app is a stop (rule 29).
function Test-PlayNoReviewByLifecycle([string] $Token) {
    $seen = @(foreach ($family in $script:PlayFamilyTracks.Keys) { foreach ($t in $script:PlayFamilyTracks[$family]) { Get-PlayLifecycle $t $Token } })
    $inReview = @($seen | Where-Object { @($_.releases | Where-Object { $_.state -eq 'RELEASE_LIFECYCLE_STATE_IN_REVIEW' }).Count })
    if ($inReview.Count) { Stop-Play 'review-active' "the release lifecycle shows a release in review on $(@($inReview.track) -join ', '): nothing is committed (rule 29)" }
    return $seen
}

# One upload into the open edit. A version code Play already holds is used only when the stored bytes are these bytes.
function Send-PlayBundle($Artifact, [string] $EditId, [string] $Token) {
    $r = Invoke-PlayRequest 'POST' "$($script:PlayUploadRoot)/$($script:PlayApplicationId)/edits/$EditId/bundles?uploadType=media" -FilePath $Artifact.file -Token $Token
    $kind = Get-PlayAnswerKind $r
    if ($kind -eq 'ok') {
        if ([long](Get-PlayProp $r.Json 'versionCode') -ne $Artifact.versionCode -or ([string](Get-PlayProp $r.Json 'sha256')).ToLowerInvariant() -ne $Artifact.sha256) {
            Stop-Play 'upload-mismatch' "Play stored the $($Artifact.family) upload as code $(Get-PlayProp $r.Json 'versionCode'), not the authorized bytes and code"
        }
        return 'uploaded'
    }
    if ($kind -eq 'edit-deleted') { Stop-Play 'edit-invalidated' 'the edit was deleted during the upload: another edit user or a Console write changed the app (rule 19); reconcile before anything else' }
    if ($kind -eq 'refused' -and $r.Text -match '(?i)already been used') {
        $list = Invoke-PlayRequest 'GET' "$(Get-PlayEditUri $EditId)/bundles" -Token $Token
        $held = @(@(Get-PlayProp $list.Json 'bundles') | Where-Object { $null -ne $_ -and [long](Get-PlayProp $_ 'versionCode') -eq $Artifact.versionCode })
        if ($held.Count -eq 1 -and ([string](Get-PlayProp $held[0] 'sha256')).ToLowerInvariant() -eq $Artifact.sha256) { return 'present' }
        Stop-Play 'version-code-present' "Play already holds code $($Artifact.versionCode) with other bytes, or cannot show them"
    }
    Stop-Play 'upload-refused' "the $($Artifact.family) upload answered HTTP $($r.Status) ($kind)"
}

function Set-PlayTrack($Plan, $Artifact, [string] $EditId, [string] $Token) {
    $body = [ordered]@{
        track    = $Artifact.track
        releases = @([ordered]@{
                name         = $Plan.version
                versionCodes = @([string]$Artifact.versionCode)
                status       = $Artifact.status
                releaseNotes = @($Plan.notes | ForEach-Object { [ordered]@{ language = $_.language; text = $_.text } })
            })
    }
    $r = Invoke-PlayRequest 'PUT' "$(Get-PlayEditUri $EditId)/tracks/$([uri]::EscapeDataString($Artifact.track))" $body -Token $Token
    $kind = Get-PlayAnswerKind $r
    if ($kind -eq 'edit-deleted') { Stop-Play 'edit-invalidated' 'the edit was deleted while the tracks were set (rule 19); reconcile before anything else' }
    if ($kind -ne 'ok') { Stop-Play 'track-refused' "setting $($Artifact.track) answered HTTP $($r.Status) ($kind)" }
}

# One commit of one edit (rule 28). The guard rides on both modes (8D); the held mode follows only the refusal that
# names its parameter (rule 18); no request is ever repeated. Returns the outcome and every request sent.
function Invoke-PlayCommit([string] $EditId, [string] $Token) {
    $base = "$(Get-PlayEditUri $EditId):commit"
    $requests = [System.Collections.Generic.List[object]]::new()
    $attempts = [System.Collections.Generic.List[object]]::new()
    $attempts.Add([pscustomobject]@{ mode = 'automatic'; query = $script:PlayGuard })
    $outcome = $null
    for ($i = 0; $i -lt $attempts.Count; $i++) {
        $a = $attempts[$i]
        $r = Invoke-PlayRequest 'POST' "${base}?$($a.query)" -Token $Token
        $kind = Get-PlayAnswerKind $r
        $answer = ([string]$r.Text) -replace '\s+', ' '
        if ($answer.Length -gt 300) { $answer = $answer.Substring(0, 300) }
        $requests.Add([pscustomobject]@{ mode = $a.mode; query = $a.query; guard = ($a.query -match [regex]::Escape($script:PlayGuard)); httpStatus = $r.Status; kind = $kind; answer = $answer })
        if ($kind -eq 'ok') { $outcome = "committed-$($a.mode)"; break }
        if ($kind -eq 'held-required' -and $a.mode -eq 'automatic') {
            $attempts.Add([pscustomobject]@{ mode = 'held'; query = "changesNotSentForReview=true&$($script:PlayGuard)" })
            continue
        }
        $outcome = switch ($kind) {
            'indeterminate' { 'indeterminate' }
            'already-in-review' { 'stopped-already-in-review' }
            'edit-deleted' { 'stopped-edit-invalidated' }
            default { 'stopped-refused' }
        }
        break
    }
    return [pscustomobject]@{ outcome = $outcome; requests = $requests.ToArray() }
}

function Write-PlayRecordFile([string] $ReleaseDir, [string] $Name, $Record) {
    $path = Join-Path $ReleaseDir $Name
    $Record | ConvertTo-Json -Depth 10 | Set-Content -LiteralPath $path -Encoding utf8NoBOM
    return $path
}

# --- the live modes --------------------------------------------------------------------------------------------------

# The guarded publication of the whole batch: one edit, every artifact, one commit. Returns the record; the outcome is
# committed-automatic, committed-held, indeterminate or stopped-*.
function Invoke-PlayPublish($Plan, [string] $ObservationPath, [string] $Token) {
    $record = [ordered]@{
        release = $Plan.version; applicationId = $Plan.applicationId; authorizationSha256 = $Plan.authorizationSha256
        startedAt = (Get-PlayNow).ToString('o'); serialization = "lock $($script:PlayApplicationId).lock held by pid $PID"
        observationAtStart = $null; lifecycleAtStart = @(); editId = $null; uploads = @(); tracks = @(); validate = $null
        observationBeforeCommit = $null; lifecycleBeforeCommit = @(); commit = $null; outcome = $null; stop = $null; editDeleted = $null
    }
    $commitSent = $false
    try {
        $record.observationAtStart = Test-PlayConsoleObservation $ObservationPath $Plan
        $record.lifecycleAtStart = @(Test-PlayNoReviewByLifecycle $Token)
        $record.editId = New-PlayEdit $Token
        $record.uploads = @(foreach ($a in $Plan.artifacts) { [pscustomobject]@{ family = $a.family; versionCode = $a.versionCode; sha256 = $a.sha256; result = (Send-PlayBundle $a $record.editId $Token) } })
        $record.tracks = @(foreach ($a in $Plan.artifacts) { Set-PlayTrack $Plan $a $record.editId $Token; [pscustomobject]@{ track = $a.track; versionCode = $a.versionCode; status = $a.status; notes = @($Plan.notes.language) } })
        $v = Invoke-PlayRequest 'POST' "$(Get-PlayEditUri $record.editId):validate" -Token $Token
        $vk = Get-PlayAnswerKind $v
        $record.validate = [pscustomobject]@{ httpStatus = $v.Status; kind = $vk }
        if ($vk -eq 'edit-deleted') { Stop-Play 'edit-invalidated' 'the edit was deleted before validation (rule 19); reconcile before anything else' }
        if ($vk -ne 'ok') { Stop-Play 'validate-refused' "edits.validate answered HTTP $($v.Status) ($vk)" }
        # Immediately before the commit: Publishing overview again, and the lifecycle of every track.
        $record.observationBeforeCommit = Test-PlayConsoleObservation $ObservationPath $Plan
        $record.lifecycleBeforeCommit = @(Test-PlayNoReviewByLifecycle $Token)
        $commitSent = $true
        $record.commit = Invoke-PlayCommit $record.editId $Token
        $record.outcome = $record.commit.outcome
        if ($record.outcome -like 'stopped-*' -and $record.outcome -ne 'stopped-edit-invalidated') {
            $record.editDeleted = Remove-PlayEdit $record.editId $Token
        }
    }
    catch {
        # A failure after the commit request left is never read as a refusal: the commit may have landed.
        $record.outcome = if ($commitSent) { 'indeterminate' } else { 'stopped' }
        $record.stop = $_.Exception.Message
        if ($record.editId -and -not $commitSent -and $record.stop -notmatch '^STOP edit-invalidated') {
            $record.editDeleted = Remove-PlayEdit $record.editId $Token
        }
    }
    $record.endedAt = (Get-PlayNow).ToString('o')
    $null = Write-PlayRecordFile $Plan.releaseDir 'play-publish.json' $record
    return [pscustomobject]$record
}

# After the publishing edit has ended: the configured tracks through a transient read edit, deleted at once, then the
# lifecycle GET of each track. Review, claims, declarations and public serving are not established here (rule 20).
function Invoke-PlayReadBack($Plan, [string] $Token) {
    $record = [ordered]@{ release = $Plan.version; applicationId = $Plan.applicationId; startedAt = (Get-PlayNow).ToString('o'); readEditId = $null; tracks = @(); lifecycle = @(); match = $false; readEditDeleted = $null }
    $readings = [System.Collections.Generic.List[object]]::new()
    $record.readEditId = New-PlayEdit $Token
    try {
        foreach ($a in $Plan.artifacts) {
            $r = Invoke-PlayRequest 'GET' "$(Get-PlayEditUri $record.readEditId)/tracks/$([uri]::EscapeDataString($a.track))" -Token $Token
            $release = @(@(Get-PlayProp $r.Json 'releases') | Where-Object { $null -ne $_ -and @(Get-PlayProp $_ 'versionCodes') -contains [string]$a.versionCode }) | Select-Object -First 1
            $langs = @(@(Get-PlayProp $release 'releaseNotes') | Where-Object { $null -ne $_ } | ForEach-Object { [string](Get-PlayProp $_ 'language') } | Sort-Object)
            $ok = $null -ne $release -and (Get-PlayProp $release 'status') -eq $a.status -and ($langs -join ',') -ceq (($script:PlayNoteLanguages | Sort-Object) -join ',')
            $readings.Add([pscustomobject]@{
                    track = $a.track; expectedCode = $a.versionCode; httpStatus = $r.Status; found = ($null -ne $release)
                    status = Get-PlayProp $release 'status'; userFraction = Get-PlayProp $release 'userFraction'; notes = $langs; match = $ok
                })
        }
    }
    finally { $record.readEditDeleted = Remove-PlayEdit $record.readEditId $Token }
    $record.tracks = $readings.ToArray()
    $record.lifecycle = @(foreach ($a in $Plan.artifacts) { Get-PlayLifecycle $a.track $Token })
    $record.match = (@($readings | Where-Object { -not $_.match }).Count -eq 0)
    $record.notEstablishedHere = 'review verdict and batch (Publishing overview), Policy status and App content (Console), public serving (scripts/release/read-play-public.ps1)'
    $record.endedAt = (Get-PlayNow).ToString('o')
    $null = Write-PlayRecordFile $Plan.releaseDir 'play-readback.json' $record
    return [pscustomobject]$record
}

# The section 8.2 row of publishing/play/listing/PLAY_RELEASE_RECORD.md, filled from the records this run wrote.
function Format-PlayRecordRow($Plan, $Publish, $ReadBack) {
    $batch = ($Plan.artifacts | ForEach-Object { "$($_.family) ``$($_.versionCode)`` -> ``$($_.track)`` ($($_.status))" }) -join '; '
    $overview = if ($Publish -and $Publish.observationBeforeCommit) { "not in review, $($Publish.observationBeforeCommit.pendingChanges) pending, observed $($Publish.observationBeforeCommit.observedAt)" } else { '-' }
    $commit = if ($Publish -and $Publish.commit) { ((@($Publish.commit.requests) | ForEach-Object { "$($_.mode) guard=$($_.guard) HTTP $($_.httpStatus) $($_.kind)" }) -join '; ') + " -> $($Publish.outcome)" } elseif ($Publish) { [string]$Publish.outcome } else { '-' }
    $edit = if ($Publish -and $Publish.editId) { "edit ``$($Publish.editId)``, publisher lock" } else { '-' }
    $back = if ($ReadBack) { (@($ReadBack.tracks) | ForEach-Object { "$($_.track) ``$($_.expectedCode)`` $($_.status) notes $($_.notes -join '/') $(if ($_.match) { 'match' } else { 'MISMATCH' })" }) -join '; ' } else { '-' }
    return "| ``$($Plan.version)`` | $($Plan.orderedOn) | ``preflight.json`` PASS, ``play-upload-*.json`` PASS | $edit | $batch | $overview | $commit | $back | ``read-play-public.ps1`` (separate) |"
}

# The whole run of one mode; returns the exit code. 0 done, 1 a stop, a refusal or a read-back mismatch, 2 the run could
# not start, 3 an indeterminate commit: reconcile by ReadBack before any other release action, never Publish again.
function Invoke-PlayPublisherMode {
    param(
        [ValidateSet('Plan', 'Publish', 'ReadBack')][string] $Mode = 'Plan',
        [string] $ReleaseDir,
        [string] $AuthorizationSha256,
        [string] $ConsoleObservation,
        [switch] $Execute
    )
    try {
        $plan = Resolve-PlayRelease $ReleaseDir
        Write-Host "PLAY PLAN $($plan.applicationId) $($plan.version) (authorization sha256 $($plan.authorizationSha256))"
        Write-Host "  order of $($plan.orderedOn); one edit, one commit; $($plan.expectedPendingChanges) expected pending Console change(s)"
        foreach ($a in $plan.artifacts) {
            $fgs = if ($a.newForegroundService.Count) { "; new foreground-service items declared: $($a.declaredForegroundService -join ', ')" } else { '' }
            Write-Host "  $($a.family) $($a.name) code $($a.versionCode) sha256 $($a.sha256.Substring(0, 12)).. -> $($a.track) [$($a.status)]; prior accepted $($a.family) code $($a.priorCode)$fgs"
        }
        Write-Host "  notes: $(($plan.notes | ForEach-Object { "$($_.language) $($_.text.Length) chars" }) -join ', ')"
        $keyPath = Get-PlayKeyPath
        Write-Host '  key: SZA_PLAY_SERVICE_ACCOUNT_JSON names a file outside every repository (content not read)'
        if ($Mode -eq 'Plan') {
            Write-Host 'PLAY PLAN: PASS (offline; no request sent)'
            return 0
        }

        if (-not $Execute) { Write-Host "PLAY ${Mode}: NOT STARTED - it sends requests to Google Play; add -Execute only on the owner's order for this exact release"; return 2 }
        if ($env:CLAUDECODE -eq '1' -and $env:DEVICEINFO_TIER -ne 'Release') { Write-Host "PLAY ${Mode}: NOT STARTED - an agent shell runs it only with DEVICEINFO_TIER=Release on the owner's order"; return 2 }
        if (-not $AuthorizationSha256 -or $AuthorizationSha256.ToLowerInvariant() -ne $plan.authorizationSha256) {
            Write-Host "PLAY ${Mode}: NOT STARTED - -AuthorizationSha256 does not equal the hash of play-authorization.json"
            return 2
        }
        if ($Mode -eq 'Publish') {
            $prior = Join-Path $plan.releaseDir 'play-publish.json'
            if (Test-Path -LiteralPath $prior) {
                $was = [string](Get-PlayProp (Read-PlayJsonFile $prior 'the earlier publish record') 'outcome')
                if ($was -like 'committed-*' -or $was -eq 'indeterminate') { Stop-Play 'already-run' "this release already ran Publish with outcome '$was': a commit is never repeated; run ReadBack" }
            }
            if (-not $ConsoleObservation) { $ConsoleObservation = Join-Path $plan.releaseDir 'console-observation.json' }
            # Judged before the key is read or any request is sent; Invoke-PlayPublish judges it again.
            $null = Test-PlayConsoleObservation $ConsoleObservation $plan
        }

        $lock = Enter-PlayLock
        try {
            $token = Get-PlayAccessToken $keyPath
            if ($Mode -eq 'Publish') {
                $p = Invoke-PlayPublish $plan $ConsoleObservation $token
                foreach ($c in @($p.commit.requests)) { Write-Host "  commit $($c.mode) ($($c.query)): HTTP $($c.httpStatus) $($c.kind)" }
                Write-Host "  record: play-publish.json; section 8.2 row:"
                Write-Host "  $(Format-PlayRecordRow $plan $p $null)"
                switch -Wildcard ($p.outcome) {
                    'committed-*' { Write-Host "PLAY PUBLISH: $($p.outcome) (edit $($p.editId)); run ReadBack, then read-play-public.ps1 after approval"; return 0 }
                    'indeterminate' { Write-Host 'PLAY PUBLISH: INDETERMINATE - the commit answer was lost; never repeat it, reconcile with ReadBack first'; return 3 }
                    'stopped' { Write-Host "PLAY PUBLISH: $($p.stop)"; return 1 }
                    default { Write-Host "PLAY PUBLISH: $($p.outcome) - nothing more is sent"; return 1 }
                }
            }
            $rb = Invoke-PlayReadBack $plan $token
            foreach ($t in $rb.tracks) { Write-Host "  $($t.track): code $($t.expectedCode) $(if ($t.found) { "found, $($t.status), notes $($t.notes -join '/')" } else { 'not found' }) -> $(if ($t.match) { 'match' } else { 'MISMATCH' })" }
            foreach ($l in $rb.lifecycle) { Write-Host "  lifecycle $($l.track): $($l.availability) $(($l.releases | ForEach-Object { "$($_.name) $($_.state)" }) -join '; ')" }
            Write-Host "  not established here: $($rb.notEstablishedHere)"
            Write-Host "  $(Format-PlayRecordRow $plan $null $rb)"
            if ($rb.match) { Write-Host 'PLAY READBACK: PASS (configured tracks match the authorized batch)'; return 0 }
            Write-Host 'PLAY READBACK: MISMATCH'
            return 1
        }
        finally { $lock.Dispose() }
    }
    catch [System.InvalidOperationException] {
        if ($_.Exception.Message -notmatch '^STOP ') { throw }
        Write-Host "PLAY ${Mode}: $($_.Exception.Message)"
        return 1
    }
}
