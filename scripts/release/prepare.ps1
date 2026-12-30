#requires -Version 7.0
<#
.SYNOPSIS
    Runs every release step before the one-way ship step without further input, writes preflight.json, and reuses
    the proof of a step whose inputs did not change (DEVINF-0127, parts 2 and 3 of DEVINF-0123).

.DESCRIPTION
    Release tier: it builds, tests and drives devices, so it starts only at a release start or when the owner names
    the run. In an agent shell (CLAUDECODE=1) it refuses (exit 6) unless DEVICEINFO_TIER=Release is set; -Plan is
    the exception, it only reads.

    Steps, in order (docs/RELEASE.md "The release run" step numbers in brackets):
      gates        every fast gate and canon gate of step 1
      contracts    the contract catch-up report (contract-lag.ps1 -EmitSpec), a report: its lag goes to the verdict
      tests        buildSrc, phone (both flavors) and wear unit tests [2]
      pin          the version pin for this instant [3]; kept across re-runs, -NewPin cuts a new one
      dependencies the release runtime classpaths, every group id checked against THIRD-PARTY-NOTICES.txt [4]
      bundles      :phone:bundleRelease :wear:bundleRelease and the release APKs with the pin [5]
      package      read-package-info.ps1 and check-play-upload.ps1 on both bundles [6]
      dex          the canon's check-play-dex-coverage.ps1 on both bundles
      screenshots  the stale help and Play slices: drafted attestations, attested slices (-CarrySlice), recapture of
                   the rest on the devices, then both capture gates with -Require -ExpectVersion [3a, 3b]
      walk         the minified build installed clean, every screen of walk-recipe.json opened, the crash buffer read [7]
      update       the published build (-PriorPhoneApk / -PriorWearApk) installed, the new one over it, crash buffer [8]
      notes        release-notes.json drafted from CHANGELOG.md [Unreleased] and the listing

    Proof reuse: each step records in <release dir>/prepare-state.json the SHA-256 of its inputs (the files it
    reads, the pin, its arguments and, for device steps, the serials) and its exit code. On a re-run a step whose
    recorded input hash is unchanged and which passed is reported as "reused", not run again; -Force <step> reruns it.
    A failed step always runs again. No step is dropped: the verdict is PASS only when every step passed or was
    reused from a pass.

    Output: <release dir> = temp/release/<versionName> (or -ReleaseDir): prepare-state.json, preflight.json
    (`version`, `verdict` PASS|FAIL, `writtenAt`, `sweep`), logs/<step>.log, the copied .aab files, the bundle gate
    verdicts play-upload-<family>.json, carry-forward-draft-help.json, carry-forward-draft-store.json,
    release-notes.json.

    Exit codes: 0 PASS; 1 FAIL (the verdict names every failed step); 2 bad invocation; 6 refused in an agent shell.

.EXAMPLE
    $env:DEVICEINFO_TIER = 'Release'
    pwsh -NoProfile -File scripts/release/prepare.ps1 -BundletoolJar C:\tools\bundletool.jar `
        -PhoneSerial emulator-5554 -WearSerial emulator-5556 `
        -PriorPhoneApk temp/release/2.61.2030.023/phone.apk -PriorWearApk temp/release/2.61.2030.023/wear.apk
#>
[CmdletBinding()]
param(
    [string] $Root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path,
    [string] $BundletoolJar = '',
    [string] $PhoneSerial = '',
    [string] $WearSerial = '',
    [string] $PriorPhoneApk = '',
    [string] $PriorWearApk = '',
    [string] $ReleaseDir = '',
    [string[]] $Only = @(),
    [string[]] $Force = @(),
    [string[]] $CarrySlice = @(),
    [string] $CarryReason = '',
    [string] $Adb = 'adb',
    [switch] $NewPin,
    [switch] $Plan
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$StepIds = @('gates', 'contracts', 'tests', 'pin', 'dependencies', 'bundles', 'package', 'dex', 'screenshots', 'walk', 'update', 'notes')
foreach ($s in @($Only + $Force)) { if ($s -notin $StepIds) { Write-Host "prepare: unknown step '$s' (steps: $($StepIds -join ', '))"; exit 2 } }
if ($CarrySlice.Count -gt 0 -and -not $CarryReason) { Write-Host 'prepare: -CarrySlice needs -CarryReason (why nothing visible changed)'; exit 2 }

if (-not $Plan -and $env:CLAUDECODE -eq '1' -and $env:DEVICEINFO_TIER -ne 'Release') {
    Write-Host 'prepare: a release-tier run (builds, tests, devices); in an agent shell set DEVICEINFO_TIER=Release for a release run or a run the owner named.' -ForegroundColor Yellow
    exit 6
}

# ------------------------------------------------------------------------------------------------ helpers
. (Join-Path $PSScriptRoot '..\filedo-cli.ps1')

function Get-CanonRoot {
    if ($env:SZA_HARNESS_ROOT) { return (Split-Path (Split-Path $env:SZA_HARNESS_ROOT -Parent) -Parent) }
    $cache = Join-Path $HOME '.claude/plugins/cache/sza-unified-rules/sza'
    $dir = Get-FileDoList -Path $cache -Directories -Depth 1 |
        Sort-Object { try { [version]$_.Name } catch { [version]'0.0' } } -Descending | Select-Object -First 1
    if ($null -eq $dir) { throw 'The sza plugin is not installed; the canon tools cannot be found' }
    $dir.FullName
}

function Get-TextSha256 { param([string] $Text)
    [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes($Text))).ToLowerInvariant()
}

# Hash of the tracked and untracked (not ignored) files under the paths, line endings normalized, plus extra text.
function Get-InputHash {
    param([string[]] $Paths = @(), [string] $Extra = '')
    $sb = [Text.StringBuilder]::new()
    [void]$sb.Append($Extra).Append("`n")
    if ($Paths.Count -gt 0) {
        $files = @(& git -C $Root ls-files -co --exclude-standard -- @Paths | Where-Object { $_ -notmatch '^temp/' } | Sort-Object -CaseSensitive)
        foreach ($rel in $files) {
            $full = Join-Path $Root $rel
            if (-not (Test-FileDoPath -Path $full -PathType Leaf)) { continue }
            $bytes = Read-FileDoBytes -Path $full
            $bytes = [byte[]]@($bytes | Where-Object { $_ -ne 13 })
            [void]$sb.Append($rel).Append('|').Append([Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($bytes))).Append("`n")
        }
    }
    Get-TextSha256 $sb.ToString()
}

function Get-FileHashes { param([string[]] $Files)
    (@($Files | ForEach-Object { if ($_ -and (Test-FileDoPath -Path $_)) { "$_|$(Get-FileDoSha256 -Path $_ -Upper)" } else { "$_|missing" } }) -join "`n")
}

$script:CurrentLog = $null
# One message block of a step: shown live and appended to its log in one FileDO call.
function Write-StepLog {
    param([Parameter(ValueFromPipeline)][AllowEmptyString()][string[]] $Line)
    begin { $buf = [System.Collections.Generic.List[string]]::new() }
    process {
        foreach ($item in @($Line)) {
            $buf.Add($item)
            $item | Out-Host
        }
    }
    end {
        if ($buf.Count -gt 0) { Add-FileDoLines -Path $script:CurrentLog -Lines $buf.ToArray() }
    }
    # The callers read no exit code after a log line; one read after it would be FileDO's.
}
function Invoke-Logged {
    param([string] $Exe, [string[]] $Arguments)
    Add-FileDoLines -Path $script:CurrentLog -Lines "> $Exe $($Arguments -join ' ')"
    $code = Invoke-FileDoRun -FilePath $Exe -Arguments $Arguments -LogPath $script:CurrentLog -Append -Echo -KeepDescendants
    Add-FileDoLines -Path $script:CurrentLog -Lines "< exit $code"
    $code
}
function Invoke-Pwsh { param([string] $Script, [string[]] $Arguments = @())
    Invoke-Logged 'pwsh' (@('-NoProfile', '-File', $Script) + $Arguments)
}
# `pwsh -File` cannot carry an array ("a,b" arrives as one string), so calls with list parameters go through -Command.
function Invoke-PwshList { param([string] $Script, [System.Collections.Specialized.OrderedDictionary] $Params)
    $quote = { param($v) "'" + ([string]$v -replace "'", "''") + "'" }
    $command = "& $(& $quote $Script)"
    foreach ($k in $Params.Keys) { $command += " -$k " + (@($Params[$k] | ForEach-Object { & $quote $_ }) -join ',') }
    Invoke-Logged 'pwsh' @('-NoProfile', '-Command', "$command; exit `$LASTEXITCODE")
}

# ------------------------------------------------------------------------------------------------ the pin
$currentPinPath = Join-Path $Root 'temp/release/prepare-current.json'
$pin = $null
if (-not $NewPin -and (Test-FileDoPath -Path $currentPinPath)) { $pin = Read-FileDoText -Path $currentPinPath | ConvertFrom-Json -AsHashtable }
if ($null -eq $pin) {
    if ($Plan) { Write-Host 'prepare: no pin yet; the first run cuts one (step pin).'; exit 0 }
    $out = (& pwsh -NoProfile -File (Join-Path $Root 'scripts/release/new-version-pin.ps1') 2>&1 | Out-String)
    if ($LASTEXITCODE -ne 0 -or $out -notmatch 'versionName=(\S+) -Pdeviceinfo\.pin\.versionCode\.phone=(\d+) -Pdeviceinfo\.pin\.versionCode\.wear=(\d+)') {
        Write-Host "prepare: new-version-pin.ps1 failed:`n$out"; exit 1
    }
    $pin = @{ versionName = $Matches[1]; phoneCode = $Matches[2]; wearCode = $Matches[3]; cutAt = (Get-Date).ToString('o') }
    New-FileDoDirectory -Path (Split-Path $currentPinPath)
    Write-FileDoText -Path $currentPinPath -Text (($pin | ConvertTo-Json) + [Environment]::NewLine)
}
$version = [string]$pin.versionName
$pinArgs = "-Pdeviceinfo.pin.versionName=$version -Pdeviceinfo.pin.versionCode.phone=$($pin.phoneCode) -Pdeviceinfo.pin.versionCode.wear=$($pin.wearCode)"
if (-not $ReleaseDir) { $ReleaseDir = Join-Path $Root "temp/release/$version" }
$logDir = Join-Path $ReleaseDir 'logs'
New-FileDoDirectory -Path $logDir
$statePath = Join-Path $ReleaseDir 'prepare-state.json'
$state = if (Test-FileDoPath -Path $statePath) { Read-FileDoText -Path $statePath | ConvertFrom-Json -AsHashtable } else { @{} }
if (-not $state.ContainsKey('steps')) { $state = @{ version = $version; steps = @{} } }

$phoneAab = Join-Path $Root 'phone/build/outputs/bundle/storeRelease/phone-store-release.aab'
$wearAab = Join-Path $Root 'wear/build/outputs/bundle/release/wear-release.aab'
function Get-ReleaseApk { param([string] $Dir)
    $d = Join-Path $Root $Dir
    # the comma keeps a one-file result an array: a bare string has no Count in strict mode, and [0] is its first letter
    , @(Get-FileDoList -Path $d -Name '*.apk' -Depth 1 | Where-Object { $_.Name -notmatch 'unsigned|unaligned' } | Select-Object -First 1 | ForEach-Object FullName)
}
$codePaths = @('phone', 'wear', 'buildSrc', 'gradle', 'build.gradle.kts', 'settings.gradle.kts', 'gradle.properties')
$canon = $null

# ------------------------------------------------------------------------------------------------ step bodies
# Each body returns its exit code (0 pass). Inputs: a scriptblock returning the input hash.
$steps = [ordered]@{
    gates = @{
        Inputs = { Get-InputHash -Paths @('.') -Extra "gates|$version" }
        Run = {
            $canonTools = Join-Path (Get-CanonRoot) 'tools'
            $list = @(
                @('scripts/harness.ps1', 'spec_catalog/validate'), @('scripts/harness.ps1', 'spec_catalog/release-queue', '-Validate'),
                @('scripts/port-ledger/check-drift.ps1'), @('scripts/port-ledger/check-scope.ps1'),
                @('scripts/port-ledger/check-local-divergence.ps1', '-RequireClassified'),
                @('scripts/docs/check-surfaces.ps1', '-Release'), @('scripts/docs/check-docs.ps1'), @('scripts/identity/build-identity.ps1', '-Check'),
                @('scripts/parity/check-matrix.ps1'), @('scripts/design/check-tokens.ps1'), @('scripts/contracts/check-pointers.ps1'),
                @('scripts/release/check-version-parity.ps1'), @('scripts/harness.ps1', 'releases/release-ledger', 'show'),
                @('scripts/release/test-ship.ps1'), @('scripts/release/test-play-publisher.ps1'),
                @('scripts/harness.ps1', 'releases/release-ledger', 'probe'),
                @((Join-Path $canonTools 'check-wear-listing-surfaces.ps1'), '-RepoRoot', $Root),
                @((Join-Path $canonTools 'check-compliance.ps1'))
            )
            $failed = 0
            foreach ($g in $list) { if ((Invoke-Pwsh $g[0] @($g | Select-Object -Skip 1)) -ne 0) { $failed++ } }
            foreach ($j in @(
                    @('phone/src/test/java/com/sza/deviceinfo/ui/PhoneUiSizingResources.java'),
                    @('wear/src/test/java/com/sza/deviceinfo/wear/ui/WearUiSizingResources.java'),
                    @('phone/src/test/java/com/sza/deviceinfo/service/WearPayloadParity.java',
                        'phone/src/main/kotlin/com/sza/deviceinfo/domain/model/WearSystemInfoReportPayload.kt',
                        'wear/src/main/kotlin/com/sza/deviceinfo/wear/data/wear/WearSystemInfoReportPayload.kt'))) {
                if ((Invoke-Logged 'java' $j) -ne 0) { $failed++ }
            }
            [int]($failed -gt 0)
        }
    }
    contracts = @{
        Inputs = { Get-InputHash -Paths @('dev/contracts') -Extra "contracts|$(Get-Date -Format 'yyyy-MM-dd')" }
        Run = {
            $lag = Join-Path (Get-CanonRoot) 'tools/contract-lag.ps1'
            $out = Join-Path $ReleaseDir 'contract-catchup.md'
            $code = Invoke-Pwsh $lag @('-Product', 'deviceinfo-mob', '-EmitSpec', '-OutFile', $out)
            if ($code -ne 0) { return $code }
            Invoke-Pwsh $lag @('-Product', 'deviceinfo-mob', '-FailOnLag')
        }
    }
    tests = @{
        Inputs = { Get-InputHash -Paths $codePaths -Extra 'tests' }
        Run = {
            $rg = Join-Path $Root 'scripts/build/run-gradle.ps1'
            $a = Invoke-Pwsh $rg @('-Tasks', 'test', '-GradleArgs', '--project-dir buildSrc', '-Reason', 'prepare tests')
            $b = Invoke-Pwsh $rg @('-Tasks', ':phone:testStoreDebugUnitTest :phone:testRestrictedDebugUnitTest :wear:testDebugUnitTest', '-Reason', 'prepare tests')
            [int](($a -ne 0) -or ($b -ne 0))
        }
    }
    pin = @{
        Inputs = { Get-TextSha256 "pin|$pinArgs" }
        Run = { Add-FileDoLines -Path $script:CurrentLog -Lines "pin $pinArgs (cut $($pin.cutAt))"; 0 }
    }
    dependencies = @{
        Inputs = { Get-InputHash -Paths @('phone/build.gradle.kts', 'wear/build.gradle.kts', 'gradle', 'buildSrc', 'phone/src/main/assets/THIRD-PARTY-NOTICES.txt') -Extra 'deps' }
        Run = {
            $rg = Join-Path $Root 'scripts/build/run-gradle.ps1'
            $code = Invoke-Pwsh $rg @('-Tasks', ':phone:dependencies :wear:dependencies', '-GradleArgs', '--configuration releaseRuntimeClasspath --configuration storeReleaseRuntimeClasspath', '-Reason', 'prepare dependencies')
            if ($code -ne 0) {
                $code = (Invoke-Pwsh $rg @('-Tasks', ':phone:dependencies', '-GradleArgs', '--configuration storeReleaseRuntimeClasspath', '-Reason', 'prepare dependencies')) +
                    (Invoke-Pwsh $rg @('-Tasks', ':wear:dependencies', '-GradleArgs', '--configuration releaseRuntimeClasspath', '-Reason', 'prepare dependencies'))
                if ($code -ne 0) { return 1 }
            }
            $notices = Read-FileDoText -Path (Join-Path $Root 'phone/src/main/assets/THIRD-PARTY-NOTICES.txt')
            $groups = @(Read-FileDoLines -Path $script:CurrentLog | Select-String -Pattern '--- ([A-Za-z0-9_.\-]+):' -AllMatches |
                    ForEach-Object { $_.Matches } | ForEach-Object { $_.Groups[1].Value } | Sort-Object -Unique)
            $missing = @($groups | Where-Object { $notices -notmatch [regex]::Escape($_) })
            $tracking = @($groups | Where-Object { $_ -match 'analytics|firebase\.crashlytics|admob|ads|appsflyer|adjust|mixpanel|amplitude|segment' })
            $depLines = [System.Collections.Generic.List[string]]::new()
            foreach ($m in $missing) { $depLines.Add("notices: group $m is not named in THIRD-PARTY-NOTICES.txt") }
            foreach ($t in $tracking) { $depLines.Add("telemetry: group $t looks like an analytics, advertising or tracking library") }
            $depLines.Add("dependencies: $($groups.Count) group ids, $($missing.Count) not in notices, $($tracking.Count) suspected tracking")
            $depLines | Write-StepLog
            [int](($groups.Count -eq 0) -or $missing.Count -gt 0 -or $tracking.Count -gt 0)
        }
    }
    bundles = @{
        Inputs = { Get-InputHash -Paths $codePaths -Extra "bundles|$pinArgs" }
        Run = {
            $code = Invoke-Pwsh (Join-Path $Root 'scripts/build/run-gradle.ps1') @('-Tasks', ':phone:bundleRelease :wear:bundleRelease :phone:assembleStoreRelease :wear:assembleRelease', '-GradleArgs', $pinArgs, '-Reason', 'prepare bundles')
            if ($code -ne 0) { return $code }
            foreach ($p in @(@($phoneAab, "phone-$($pin.phoneCode).aab"), @($wearAab, "wear-$($pin.wearCode).aab"))) {
                if (-not (Test-FileDoPath -Path $p[0])) { Add-FileDoLines -Path $script:CurrentLog -Lines "missing bundle $($p[0])"; return 1 }
                Copy-FileDoItem -Source $p[0] -Destination (Join-Path $ReleaseDir $p[1]) -Replace -Permanent
            }
            0
        }
    }
    package = @{
        Inputs = { Get-TextSha256 ("package|$version|$BundletoolJar`n" + (Get-FileHashes @($phoneAab, $wearAab)) + "`n" + (Get-InputHash -Paths @('publishing/play/listing/PLAY_RELEASE_RECORD.md', 'scripts/release'))) }
        Run = {
            if (-not $BundletoolJar -or -not (Test-FileDoPath -Path $BundletoolJar)) { 'package: -BundletoolJar <path> is required' | Write-StepLog; return 2 }
            $rp = Join-Path $Root 'scripts/release/read-package-info.ps1'
            $cu = Join-Path $Root 'scripts/release/check-play-upload.ps1'
            $failed = 0
            foreach ($f in @(@('phone', $phoneAab, $pin.phoneCode, 'ACCESS_NETWORK_STATE,POST_NOTIFICATIONS'), @('wear', $wearAab, $pin.wearCode, 'ACCESS_WIFI_STATE'))) {
                if ((Invoke-Pwsh $rp @($f[1], '-ExpectedName', $version, '-ExpectedCode', [string]$f[2], '-AllowedPermissions', $f[3], '-BundletoolJar', $BundletoolJar)) -ne 0) { $failed++ }
                if ((Invoke-Pwsh $cu @('-Bundle', $f[1], '-Family', $f[0], '-BundletoolJar', $BundletoolJar, '-VerdictOut', (Join-Path $ReleaseDir "play-upload-$($f[0]).json"))) -ne 0) { $failed++ }
            }
            [int]($failed -gt 0)
        }
    }
    dex = @{
        Inputs = { Get-TextSha256 ("dex`n" + (Get-FileHashes @($phoneAab, $wearAab))) }
        Run = { Invoke-Pwsh (Join-Path (Get-CanonRoot) 'tools/check-play-dex-coverage.ps1') @('-Bundle', $phoneAab, $wearAab, '-Kind', 'app') }
    }
    screenshots = @{
        Inputs = { Get-InputHash -Paths @('phone/src/main/res', 'wear/src/main/res', 'phone/src/main/kotlin', 'wear/src/main/kotlin', 'scripts/help', 'scripts/store') -Extra "shots|$version|$PhoneSerial|$WearSerial|$($CarrySlice -join ',')|$CarryReason" }
        Run = { Invoke-ScreenshotStep }
    }
    walk = @{
        Inputs = { Get-TextSha256 ("walk|$PhoneSerial|$WearSerial`n" + (Get-FileHashes @((Get-ReleaseApk 'phone/build/outputs/apk/store/release') + (Get-ReleaseApk 'wear/build/outputs/apk/release') + @(Join-Path $Root 'scripts/release/walk-recipe.json')))) }
        Run = { Invoke-WalkStep }
    }
    update = @{
        Inputs = { Get-TextSha256 ("update|$PhoneSerial|$WearSerial`n" + (Get-FileHashes (@($PriorPhoneApk, $PriorWearApk) + (Get-ReleaseApk 'phone/build/outputs/apk/store/release') + (Get-ReleaseApk 'wear/build/outputs/apk/release')))) }
        Run = { Invoke-UpdateStep }
    }
    notes = @{
        Inputs = { Get-InputHash -Paths @('CHANGELOG.md', 'publishing/play/listing/PLAY_LISTING.md') -Extra "notes|$version" }
        Run = { Invoke-NotesStep }
    }
}

# ------------------------------------------------------------------------------------------------ screenshots
function Invoke-ScreenshotStep {
    $json = & pwsh -NoProfile -File (Join-Path $Root 'scripts/release/_prepare-slices.ps1') -TargetVersion $version -Root $Root 2>&1 | Out-String
    if ($LASTEXITCODE -ne 0) { Add-FileDoLines -Path $script:CurrentLog -Lines "slices: $json"; return 1 }
    $slices = $json | ConvertFrom-Json -AsHashtable
    foreach ($kind in 'help', 'store') {
        Write-FileDoText -Path (Join-Path $ReleaseDir "carry-forward-draft-$kind.json") -Text (([ordered]@{ schemaVersion = 1; attestations = @($slices[$kind].drafts) } | ConvertTo-Json -Depth 6) + [Environment]::NewLine)
    }
    # Promote the slices the release session judged invisible (-CarrySlice) into the real attestation files.
    $shotLines = [System.Collections.Generic.List[string]]::new()
    foreach ($kind in 'help', 'store') {
        $chosen = @($slices[$kind].drafts | Where-Object { $_.slice -in $CarrySlice })
        if ($chosen.Count -eq 0) { continue }
        $file = Join-Path $Root "scripts/$kind/captures/carry-forward.json"
        $doc = if (Test-FileDoPath -Path $file) { Read-FileDoText -Path $file | ConvertFrom-Json -AsHashtable } else { @{ schemaVersion = 1; attestations = @() } }
        $kept = @($doc.attestations | Where-Object { $_.slice -notin $CarrySlice -or $_.targetVersion -ne $version })
        foreach ($c in $chosen) { $c.reason = $CarryReason; $kept += $c; $shotLines.Add("carried: $kind $($c.slice) -> $version") }
        Write-FileDoText -Path $file -Text (([ordered]@{ schemaVersion = 1; attestations = $kept } | ConvertTo-Json -Depth 6) + [Environment]::NewLine)
    }
    $helpStale = @($slices.help.stale | Where-Object { $_ -notin $CarrySlice })
    $storeStale = @($slices.store.stale | Where-Object { $_ -notin $CarrySlice })
    $shotLines.Add("stale help slices: $($helpStale -join ', '); stale Play slices: $($storeStale -join ', ')")
    $shotLines | Write-StepLog
    if (($helpStale.Count + $storeStale.Count) -gt 0) {
        if (-not $PhoneSerial -or -not $WearSerial) { 'screenshots: stale slices need -PhoneSerial and -WearSerial for the recapture' | Write-StepLog; return 1 }
        if ($helpStale.Count -gt 0) {
            $pages = @($helpStale | ForEach-Object { ($_ -split '/')[0] } | Sort-Object -Unique)
            $locales = @($helpStale | ForEach-Object { ($_ -split '/')[1] } | Sort-Object -Unique)
            $code = Invoke-PwshList (Join-Path $Root 'scripts/help/capture-help.ps1') ([ordered]@{ PhoneSerial = $PhoneSerial; WearSerial = $WearSerial; ProductVersion = $version; Page = $pages; Locale = $locales })
            if ($code -ne 0) { return $code }
            if ((Invoke-Pwsh (Join-Path $Root 'scripts/help/render-help.ps1')) -ne 0) { return 1 }
        }
        if ($storeStale.Count -gt 0) {
            $code = Invoke-PwshList (Join-Path $Root 'scripts/store/capture-play-screenshots.ps1') ([ordered]@{ PhoneSerial = $PhoneSerial; WearSerial = $WearSerial; ProductVersion = $version; ListingLocale = $storeStale })
            if ($code -ne 0) { return $code }
        }
    }
    $a = Invoke-Pwsh (Join-Path $Root 'scripts/help/check-help-captures.ps1') @('-Require', '-ExpectVersion', $version)
    $b = Invoke-Pwsh (Join-Path $Root 'scripts/help/check-help-map.ps1')
    $c = Invoke-Pwsh (Join-Path $Root 'scripts/store/check-play-screenshots.ps1') @('-Require', '-ExpectVersion', $version)
    [int](($a -ne 0) -or ($b -ne 0) -or ($c -ne 0))
}

# ------------------------------------------------------------------------------------------------ device steps
function Invoke-AdbText { param([string] $Serial, [string[]] $A) (& $Adb -s $Serial @A 2>&1 | Out-String) }

function Get-EnglishString { param([string] $Module, [string] $Key)
    $node = $null
    foreach ($file in @(Get-FileDoList -Path (Join-Path $Root "$Module/src/main/res/values") -Name '*.xml' -Depth 1)) {
        $xml = [xml](Read-FileDoText -Path $file.FullName)
        if ($null -eq $xml.resources -or $null -eq $xml.resources.PSObject.Properties['string']) { continue }
        $node = @($xml.resources.string) | Where-Object { $_.name -eq $Key } | Select-Object -First 1
        if ($null -ne $node) { break }
    }
    if ($null -eq $node) { throw "string '$Key' is not in $Module/src/main/res/values/*.xml" }
    ([string]$node.InnerText).Replace("\'", "'")
}

function Find-NodeCenter { param([string] $Serial, [string] $Attr, [string] $Value)
    [void](Invoke-AdbText $Serial @('shell', 'uiautomator', 'dump', '/sdcard/prepare-ui.xml'))
    $dump = Invoke-AdbText $Serial @('exec-out', 'cat', '/sdcard/prepare-ui.xml')
    $m = [regex]::Match($dump, "<node[^>]*$Attr=`"$([regex]::Escape([Security.SecurityElement]::Escape($Value)))`"[^>]*bounds=`"\[(\d+),(\d+)\]\[(\d+),(\d+)\]`"")
    if (-not $m.Success) { return $null }
    @([int](([int]$m.Groups[1].Value + [int]$m.Groups[3].Value) / 2), [int](([int]$m.Groups[2].Value + [int]$m.Groups[4].Value) / 2))
}

function Test-CrashBuffer { param([string] $Serial, [string] $Package, [string] $Label)
    $crash = Invoke-AdbText $Serial @('logcat', '-b', 'crash', '-d')
    $hits = @($crash -split "`n" | Where-Object { $_ -match [regex]::Escape($Package) })
    "${Label}: crash buffer $($hits.Count) line(s) naming $Package" | Write-StepLog
    Add-FileDoLines -Path $script:CurrentLog -Lines $hits
    $hits.Count -eq 0
}

function Invoke-Walk { param([string] $Serial, [string] $Module, [hashtable] $Family, [string] $Label)
    [void](Invoke-AdbText $Serial @('logcat', '-b', 'crash', '-c'))
    [void](Invoke-AdbText $Serial @('shell', 'am', 'start', '-W', '-n', "$($Family.package)/$($Family.activity)"))
    $ok = $true
    foreach ($screen in @($Family.screens)) {
        foreach ($step in @($screen.steps)) {
            if ($step.ContainsKey('wait')) { Wait-FileDoDuration -Duration "$([int]$step.wait)s" }
            elseif ($step.ContainsKey('back')) { [void](Invoke-AdbText $Serial @('shell', 'input', 'keyevent', 'KEYCODE_BACK')); Wait-FileDoDuration -Duration '800ms' }
            elseif ($step.ContainsKey('swipeUp')) { 1..([int]$step.swipeUp) | ForEach-Object { [void](Invoke-AdbText $Serial @('shell', 'input', 'swipe', '200', '380', '200', '80', '300')) } }
            else {
                $pt = if ($step.ContainsKey('tapText')) { Find-NodeCenter $Serial 'text' (Get-EnglishString $Module $step.tapText) } else { Find-NodeCenter $Serial 'content-desc' $step.tapDesc }
                if ($null -eq $pt) { "${Label}: screen $($screen.id): no node for $($step | ConvertTo-Json -Compress)" | Write-StepLog; $ok = $false; break }
                [void](Invoke-AdbText $Serial @('shell', 'input', 'tap', [string]$pt[0], [string]$pt[1])); Wait-FileDoDuration -Duration '800ms'
            }
        }
        $pid0 = (Invoke-AdbText $Serial @('shell', 'pidof', $Family.package)).Trim()
        "${Label}: screen $($screen.id) opened, process $(if ($pid0) { 'alive' } else { 'GONE' })" | Write-StepLog
        if (-not $pid0) { $ok = $false }
    }
    (Test-CrashBuffer $Serial $Family.package $Label) -and $ok
}

function Invoke-WalkStep {
    if (-not $PhoneSerial -or -not $WearSerial) { 'walk: -PhoneSerial and -WearSerial are required' | Write-StepLog; return 2 }
    $recipe = Read-FileDoText -Path (Join-Path $Root 'scripts/release/walk-recipe.json') | ConvertFrom-Json -AsHashtable
    $ok = $true
    foreach ($f in @(@($PhoneSerial, 'phone', 'phone/build/outputs/apk/store/release'), @($WearSerial, 'wear', 'wear/build/outputs/apk/release'))) {
        $apk = Get-ReleaseApk $f[2]
        if ($apk.Count -eq 0) { Add-FileDoLines -Path $script:CurrentLog -Lines "walk: no release APK under $($f[2])"; return 1 }
        $family = $recipe[$f[1]]
        # Clean first launch: the release build replaces whatever is installed, its data cleared.
        [void](Invoke-AdbText $f[0] @('uninstall', $family.package))
        if ((Invoke-Logged $Adb @('-s', $f[0], 'install', $apk[0])) -ne 0) { return 1 }
        if (-not (Invoke-Walk $f[0] $f[1] $family "walk $($f[1])")) { $ok = $false }
    }
    [int](-not $ok)
}

function Invoke-UpdateStep {
    if (-not $PhoneSerial -or -not $WearSerial -or -not $PriorPhoneApk -or -not $PriorWearApk) {
        'update: -PhoneSerial, -WearSerial, -PriorPhoneApk and -PriorWearApk (the published build) are required' | Write-StepLog; return 2
    }
    $recipe = Read-FileDoText -Path (Join-Path $Root 'scripts/release/walk-recipe.json') | ConvertFrom-Json -AsHashtable
    $ok = $true
    foreach ($f in @(@($PhoneSerial, 'phone', $PriorPhoneApk, 'phone/build/outputs/apk/store/release'), @($WearSerial, 'wear', $PriorWearApk, 'wear/build/outputs/apk/release'))) {
        $family = $recipe[$f[1]]
        [void](Invoke-AdbText $f[0] @('uninstall', $family.package))
        if ((Invoke-Logged $Adb @('-s', $f[0], 'install', $f[2])) -ne 0) { return 1 }
        [void](Invoke-AdbText $f[0] @('shell', 'am', 'start', '-W', '-n', "$($family.package)/$($family.activity)")); Wait-FileDoDuration -Duration '3s'
        if ((Invoke-Logged $Adb @('-s', $f[0], 'install', '-r', (Get-ReleaseApk $f[3])[0])) -ne 0) { return 1 }
        [void](Invoke-AdbText $f[0] @('logcat', '-b', 'crash', '-c'))
        [void](Invoke-AdbText $f[0] @('shell', 'am', 'start', '-W', '-n', "$($family.package)/$($family.activity)")); Wait-FileDoDuration -Duration '4s'
        $alive = (Invoke-AdbText $f[0] @('shell', 'pidof', $family.package)).Trim()
        "update $($f[1]): installed over the published build, process $(if ($alive) { 'alive' } else { 'GONE' })" | Write-StepLog
        if (-not $alive -or -not (Test-CrashBuffer $f[0] $family.package "update $($f[1])")) { $ok = $false }
    }
    [int](-not $ok)
}

# ------------------------------------------------------------------------------------------------ notes
function Invoke-NotesStep {
    $changelog = Read-FileDoText -Path (Join-Path $Root 'CHANGELOG.md')
    $m = [regex]::Match($changelog, '(?ms)^## \[Unreleased\][^\n]*\n(.*?)(?=^## \[)')
    $bullets = if ($m.Success) { @($m.Groups[1].Value -split "`n" | Where-Object { $_ -match '^\s*[-*] ' } | ForEach-Object { ($_ -replace '^\s*[-*] ', '- ').Trim() }) } else { @() }
    $en = ''
    foreach ($b in $bullets) { if (($en.Length + $b.Length + 1) -le 500) { $en += ($(if ($en) { "`n" } else { '' }) + $b) } }
    $notes = [ordered]@{ 'en-US' = $en; 'ru-RU' = ''; 'uk' = ''; draft = $true; source = 'CHANGELOG.md [Unreleased]'; todo = 'translate ru-RU and uk (<= 500 characters each), then remove draft and todo' }
    Write-FileDoText -Path (Join-Path $ReleaseDir 'release-notes.json') -Text (($notes | ConvertTo-Json) + [Environment]::NewLine)
    "notes: en-US draft $($en.Length) characters from $($bullets.Count) bullet(s); ru-RU and uk owed" | Write-StepLog
    [int]($en.Length -eq 0)
}

# ------------------------------------------------------------------------------------------------ the run
$sweep = [System.Collections.Generic.List[object]]::new()
$failedSteps = [System.Collections.Generic.List[string]]::new()
$clock = [Diagnostics.Stopwatch]::StartNew()
foreach ($id in $StepIds) {
    if ($Only.Count -gt 0 -and $id -notin $Only) {
        $prior = if ($state.steps.ContainsKey($id)) { $state.steps[$id] } else { $null }
        $status = if ($prior -and $prior.exit -eq 0) { 'reused' } else { 'not run' }
        $sweep.Add([ordered]@{ step = $id; status = $status; exit = if ($prior) { $prior.exit } else { $null }; note = 'outside -Only' })
        if ($status -ne 'reused') { $failedSteps.Add($id) }
        continue
    }
    $hash = & $steps[$id].Inputs
    $prior = if ($state.steps.ContainsKey($id)) { $state.steps[$id] } else { $null }
    $reuse = $prior -and $prior.exit -eq 0 -and $prior.inputHash -eq $hash -and $id -notin $Force
    if ($Plan) {
        Write-Host ("{0,-13} {1}" -f $id, $(if ($reuse) { 'would be reused' } elseif ($prior) { "would run (last exit $($prior.exit), inputs $(if ($prior.inputHash -eq $hash) { 'same' } else { 'changed' }))" } else { 'would run (no record)' }))
        continue
    }
    if ($reuse) {
        Write-Host "== $id : reused (inputs unchanged since $($prior.at), exit 0)" -ForegroundColor Cyan
        $sweep.Add([ordered]@{ step = $id; status = 'reused'; exit = 0; at = $prior.at; inputHash = $hash })
        continue
    }
    Write-Host "== $id : running" -ForegroundColor Cyan
    $script:CurrentLog = Join-Path $logDir "$id.log"
    Write-FileDoText -Path $script:CurrentLog -Text ("prepare $id $version $(Get-Date -Format o)" + [Environment]::NewLine)
    $sw = [Diagnostics.Stopwatch]::StartNew()
    try { $code = [int](@(& $steps[$id].Run)[-1]) } catch { "step error: $_" | Write-StepLog; $code = 1 }
    $after = & $steps[$id].Inputs   # inputs a step writes (bundles, captures) are hashed after it ran
    $state.steps[$id] = @{ exit = $code; inputHash = $(if ($id -in 'bundles', 'screenshots') { $after } else { $hash }); at = (Get-Date).ToString('o'); seconds = [math]::Round($sw.Elapsed.TotalSeconds, 1) }
    Write-FileDoText -Path $statePath -Text (($state | ConvertTo-Json -Depth 6) + [Environment]::NewLine)
    $sweep.Add([ordered]@{ step = $id; status = $(if ($code -eq 0) { 'ran' } else { 'failed' }); exit = $code; seconds = $state.steps[$id].seconds; log = "logs/$id.log" })
    if ($code -ne 0) { $failedSteps.Add($id); Write-Host "== $id : FAILED (exit $code, log $script:CurrentLog)" -ForegroundColor Red }
}
if ($Plan) { exit 0 }

$verdict = if ($failedSteps.Count -eq 0) { 'PASS' } else { 'FAIL' }
$preflight = [ordered]@{
    version   = $version
    verdict   = $verdict
    writtenAt = (Get-Date).ToString('o')
    pin       = $pinArgs
    failed    = @($failedSteps)
    sweep     = @($sweep)
    note      = 'Written by scripts/release/prepare.ps1 (DEVINF-0127). The ship step stays one-way and runs only on the owner''s order.'
}
Write-FileDoText -Path (Join-Path $ReleaseDir 'preflight.json') -Text (($preflight | ConvertTo-Json -Depth 6) + [Environment]::NewLine)
Write-Host "prepare: $verdict for $version in $([math]::Round($clock.Elapsed.TotalMinutes, 1)) min$(if ($failedSteps.Count) { "; failed: $($failedSteps -join ', ')" }) -> $(Join-Path $ReleaseDir 'preflight.json')"
exit $(if ($verdict -eq 'PASS') { 0 } else { 1 })
