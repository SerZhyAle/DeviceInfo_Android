#requires -Version 7.0
<#
.SYNOPSIS
    GOOGLE-PLAY rung-2 pre-upload checks for DeviceInfo Android (.aab).

.DESCRIPTION
    Checks a release .aab against docs/play/PLAY_RELEASE_RECORD.md before offering it to Google Play:
      - Rule 1: package equals com.sza.deviceinfo.
      - Rule 6: versionCode is strictly greater than every code previously used by phone and watch together.
      - Rule 8: target-API floor reading in PLAY_RELEASE_RECORD.md is at most 30 days old and targetSdkVersion >= floor.
      - Rule 9: reach read from a universal APK built by bundletool + aapt2 dump badging:
                no new required uses-feature, no higher minSdkVersion, no dropped native ABI.
      - Rule 22 (0.4, section 8C): no FOREGROUND_SERVICE* permission or foregroundServiceType in the merged manifest
                that the family's baseline lacks, unless -DeclaredForegroundService names it: the owner's App content
                declaration for that type, saved and confirmed before any upload and outside any API edit. A new type
                whose form is unavailable is a first-use stop before the API write sequence.

    Pass -CheckRecordOnly to validate PLAY_RELEASE_RECORD.md structure and floor freshness without an .aab.
    Pass -VerdictOut <file> to write the verdict as JSON (PASS or FAIL, the bundle's SHA-256, package, versionName,
    versionCode, reach facts and the foreground-service delta). tools/release/publish-play-release.ps1 (DEVINF-0063)
    reads it as the bundle's written pre-upload PASS. An existing file is removed first, so a run that could not verify
    leaves none.
    Exit codes: 0 PASS, 1 FAIL, 2 COULD NOT VERIFY.
#>
[CmdletBinding(PositionalBinding = $false)]
param(
    [string]$Bundle,
    [ValidateSet('phone', 'wear')][string]$Family,
    [string]$BundletoolJar = $env:BUNDLETOOL_JAR,
    [string]$RecordPath,
    [switch]$CheckRecordOnly,
    [switch]$AllowSameBaseline,
    [string[]]$DeclaredForegroundService = @(),
    [string]$VerdictOut,
    [datetime]$AsOfDate = (Get-Date).Date
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
if (-not $RecordPath) { $RecordPath = Join-Path $repoRoot 'docs/play/PLAY_RELEASE_RECORD.md' }

function Stop-CouldNotVerify([string]$Reason) {
    Write-Host "check-play-upload: COULD NOT VERIFY - $Reason" -ForegroundColor Yellow
    exit 2
}

function Parse-BacktickList([string]$Cell) {
    $t = $Cell.Trim()
    if (-not $t -or $t -eq '(none)' -or $t -eq '-') { return @() }
    $items = @()
    foreach ($part in ($t -split ',')) {
        $v = $part.Trim() -replace '^`', '' -replace '`$', ''
        if ($v -and $v -ne '(none)' -and $v -ne '-') { $items += $v }
    }
    return $items
}

function Read-ReleaseRecord([string]$Path) {
    if (-not (Test-Path -LiteralPath $Path)) { Stop-CouldNotVerify "release record not found: $Path" }
    $lines = Get-Content -LiteralPath $Path
    $floors = @{}
    $bundles = @()
    $section = ''
    foreach ($line in $lines) {
        if ($line -match '^##\s+4\.\s+Target-API floors') { $section = 'floors'; continue }
        if ($line -match '^##\s+5\.\s+Released bundles') { $section = 'bundles'; continue }
        if ($line -match '^##\s+\d+\.') { $section = ''; continue }
        if ($line -notmatch '^\s*\|') { continue }
        $cells = @($line.Trim().Trim('|') -split '\|' | ForEach-Object { $_.Trim() })
        if ($cells.Count -lt 3 -or $cells[0] -match '^[-:]+$' -or $cells[0] -eq 'Form factor' -or $cells[0] -eq 'Version name') { continue }

        if ($section -eq 'floors' -and $cells.Count -ge 3) {
            $ff = if ($cells[0] -match '(?i)wear') { 'wear' } elseif ($cells[0] -match '(?i)phone') { 'phone' } else { '' }
            if ($ff) {
                $floors[$ff] = [pscustomobject]@{
                    minTargetApi = [int]$cells[1]
                    dateRead     = [datetime]::ParseExact($cells[2], 'yyyy-MM-dd', [cultureinfo]::InvariantCulture)
                }
            }
        }
        elseif ($section -eq 'bundles' -and $cells.Count -ge 10) {
            $fam = ($cells[1] -replace '`', '').Trim().ToLowerInvariant()
            $code = [long](($cells[2] -replace '`', '').Trim())
            $bundles += [pscustomobject]@{
                versionName = ($cells[0] -replace '`', '').Trim()
                family      = $fam
                versionCode = $code
                minSdk      = [int]$cells[5]
                targetSdk   = [int]$cells[6]
                features    = @(Parse-BacktickList $cells[7])
                abis        = @(Parse-BacktickList $cells[8])
                fgs         = @(Parse-BacktickList $cells[9])
            }
        }
    }
    return [pscustomobject]@{ floors = $floors; bundles = $bundles }
}

# The foreground-service items of a candidate that the newest baseline row of its family does not carry (rule 22).
function Get-NewForegroundService {
    param(
        [Parameter(Mandatory)]$Record,
        [Parameter(Mandatory)][string]$TargetFamily,
        [string[]]$FgsItems = @()
    )
    $base = @($Record.bundles | Where-Object { $_.family -eq $TargetFamily } | Sort-Object versionCode -Descending) | Select-Object -First 1
    $known = if ($base) { @($base.fgs) } else { @() }
    return @($FgsItems | Where-Object { $_ -and ($known -notcontains $_) })
}

# The written verdict the publisher reads (DEVINF-0063): one bundle, its bytes, its identity and every fact judged.
function New-PlayUploadVerdict {
    param(
        [Parameter(Mandatory)][string]$Family,
        [Parameter(Mandatory)][string]$BundleName,
        [Parameter(Mandatory)][string]$Sha256,
        [string]$Package,
        [string]$VersionName,
        [long]$VersionCode,
        [int]$MinSdk,
        [int]$TargetSdk,
        [string[]]$RequiredFeatures = @(),
        [string[]]$Abis = @(),
        [string[]]$FgsItems = @(),
        [string[]]$NewFgs = @(),
        [string[]]$DeclaredFgs = @(),
        $Floor,
        [long]$BaselineCode,
        [bool]$AllowSameBaseline,
        [string[]]$Failures = @(),
        [datetimeoffset]$CheckedAt = [datetimeoffset]::Now
    )
    [ordered]@{
        tool              = 'check-play-upload'
        schema            = 1
        verdict           = $(if ($Failures.Count -gt 0) { 'FAIL' } else { 'PASS' })
        checkedAt         = $CheckedAt.ToString('o')
        family            = $Family
        bundle            = $BundleName
        sha256            = $Sha256.ToLowerInvariant()
        applicationId     = $Package
        versionName       = $VersionName
        versionCode       = $VersionCode
        minSdk            = $MinSdk
        targetSdk         = $TargetSdk
        requiredFeatures  = @($RequiredFeatures)
        abis              = @($Abis)
        foregroundService = [ordered]@{
            items    = @($FgsItems)
            new      = @($NewFgs)
            declared = @($DeclaredFgs | Where-Object { $NewFgs -contains $_ })
        }
        floor             = $(if ($Floor) { [ordered]@{ minTargetApi = $Floor.minTargetApi; dateRead = $Floor.dateRead.ToString('yyyy-MM-dd') } } else { $null })
        baselineCode      = $BaselineCode
        allowSameBaseline = $AllowSameBaseline
        failures          = @($Failures)
    }
}

function Compare-PlayBundleFacts {
    param(
        [Parameter(Mandatory)]$Record,
        [Parameter(Mandatory)][string]$TargetFamily,
        [Parameter(Mandatory)][string]$Package,
        [Parameter(Mandatory)][long]$VersionCode,
        [Parameter(Mandatory)][int]$MinSdk,
        [Parameter(Mandatory)][int]$TargetSdk,
        [string[]]$RequiredFeatures = @(),
        [string[]]$Abis = @(),
        [string[]]$FgsItems = @(),
        [string[]]$DeclaredFgs = @(),
        [datetime]$CheckDate = (Get-Date).Date,
        [switch]$AllowBaselineCode
    )

    $failures = [System.Collections.Generic.List[string]]::new()
    if ($Package -ne 'com.sza.deviceinfo') {
        $failures.Add("Rule 1: package '$Package' != 'com.sza.deviceinfo'")
    }

    $usedCodes = @($Record.bundles | ForEach-Object { $_.versionCode })
    if ($usedCodes.Count -gt 0) {
        $maxCode = ($usedCodes | Measure-Object -Maximum).Maximum
        if ($AllowBaselineCode) {
            if ($VersionCode -lt $maxCode -and ($usedCodes -notcontains $VersionCode)) {
                $failures.Add("Rule 6: versionCode $VersionCode is below used max $maxCode")
            }
        }
        elseif ($VersionCode -le $maxCode) {
            $failures.Add("Rule 6: versionCode $VersionCode must be > max previously used code $maxCode (phone and watch combined)")
        }
    }

    if (-not $Record.floors.ContainsKey($TargetFamily)) {
        $failures.Add("Rule 8: no target-API floor recorded for '$TargetFamily'")
    }
    else {
        $floor = $Record.floors[$TargetFamily]
        $ageDays = ($CheckDate.Date - $floor.dateRead.Date).TotalDays
        if ($ageDays -gt 30) {
            $failures.Add("Rule 8: target-API floor reading for '$TargetFamily' is $([int]$ageDays) days old (read $($floor.dateRead.ToString('yyyy-MM-dd'))); re-read before release")
        }
        if ($TargetSdk -lt $floor.minTargetApi) {
            $failures.Add("Rule 8: targetSdkVersion $TargetSdk < recorded floor $($floor.minTargetApi) for '$TargetFamily'")
        }
    }

    $familyBaselines = @($Record.bundles | Where-Object { $_.family -eq $TargetFamily } | Sort-Object versionCode -Descending)
    if ($familyBaselines.Count -gt 0) {
        $base = $familyBaselines[0]
        if ($MinSdk -gt $base.minSdk) {
            $failures.Add("Rule 9: minSdkVersion $MinSdk > baseline $($base.minSdk) (narrows reach)")
        }
        foreach ($feat in $RequiredFeatures) {
            if ($base.features -notcontains $feat) {
                $failures.Add("Rule 9: new required uses-feature '$feat' not in baseline ($($base.features -join ', '))")
            }
        }
        foreach ($abi in $base.abis) {
            if ($Abis -notcontains $abi) {
                $failures.Add("Rule 9: dropped ABI '$abi' from baseline ($($base.abis -join ', '))")
            }
        }
    }
    foreach ($fgs in (Get-NewForegroundService -Record $Record -TargetFamily $TargetFamily -FgsItems $FgsItems)) {
        if ($DeclaredFgs -notcontains $fgs) {
            $failures.Add("Rule 22: new foreground-service declaration '$fgs' not in baseline and not declared; save and confirm its App content declaration before any upload, outside any API edit, then pass -DeclaredForegroundService '$fgs' (GOOGLE-PLAY 0.4 section 8C; an unavailable form stops the API path)")
        }
    }

    return $failures
}

$record = Read-ReleaseRecord $RecordPath
if ($CheckRecordOnly) {
    $recFailures = [System.Collections.Generic.List[string]]::new()
    foreach ($ff in @('phone', 'wear')) {
        if (-not $record.floors.ContainsKey($ff)) { $recFailures.Add("Missing floor row for $ff"); continue }
        $age = ($AsOfDate.Date - $record.floors[$ff].dateRead.Date).TotalDays
        if ($age -gt 30) { $recFailures.Add("Floor reading for $ff is $([int]$age) days old") }
    }
    if ($record.bundles.Count -lt 2) { $recFailures.Add("Expected at least 2 baseline bundle rows, found $($record.bundles.Count)") }
    if ($recFailures.Count -gt 0) {
        $recFailures | ForEach-Object { Write-Host "FAIL $_" -ForegroundColor Red }
        Write-Host "check-play-upload: FAIL ($($recFailures.Count))" -ForegroundColor Red
        exit 1
    }
    Write-Host "check-play-upload: PASS (record valid, $($record.bundles.Count) bundle(s), floors current)" -ForegroundColor Green
    exit 0
}

if ($VerdictOut -and (Test-Path -LiteralPath $VerdictOut)) { Remove-Item -LiteralPath $VerdictOut -Force }
if (-not $Bundle) { Stop-CouldNotVerify 'pass -Bundle <path-to-aab> or -CheckRecordOnly' }
if (-not $Family) { Stop-CouldNotVerify 'pass -Family phone|wear' }
if (-not (Test-Path -LiteralPath $Bundle)) { Stop-CouldNotVerify "bundle not found: $Bundle" }
$bundleFull = (Resolve-Path -LiteralPath $Bundle).Path

# Resolve bundletool
$btCmd = $null
$btArgsPrefix = @()
if ($BundletoolJar) {
    if (-not (Test-Path -LiteralPath $BundletoolJar)) { Stop-CouldNotVerify "bundletool jar not found: $BundletoolJar" }
    $btCmd = 'java'
    $btArgsPrefix = @('-jar', $BundletoolJar)
}
elseif (Get-Command bundletool -ErrorAction SilentlyContinue) {
    $btCmd = 'bundletool'
}
else {
    Stop-CouldNotVerify 'bundletool not found (pass -BundletoolJar, set BUNDLETOOL_JAR, or add bundletool to PATH)'
}

# Resolve aapt2 from local.properties
$localProps = Join-Path $repoRoot 'local.properties'
if (-not (Test-Path -LiteralPath $localProps)) { Stop-CouldNotVerify 'local.properties not found' }
$sdkMatch = Select-String -LiteralPath $localProps -Pattern '^\s*sdk\.dir\s*=\s*(.+?)\s*$' | Select-Object -First 1
if (-not $sdkMatch) { Stop-CouldNotVerify 'sdk.dir missing in local.properties' }
$sdkDir = ($sdkMatch.Matches[0].Groups[1].Value -replace '\\\\', '\' -replace '\\:', ':')
$aapt2 = Get-ChildItem -LiteralPath (Join-Path $sdkDir 'build-tools') -Filter 'aapt2.exe' -Recurse -Depth 2 -ErrorAction SilentlyContinue |
    Sort-Object { [version]($_.Directory.Name -replace '[^\d.]', '') } -Descending | Select-Object -First 1
if (-not $aapt2) { Stop-CouldNotVerify "aapt2.exe not found under $sdkDir\build-tools" }

$workDir = Join-Path ([IO.Path]::GetTempPath()) ("play-upload-check-" + [guid]::NewGuid().ToString('N').Substring(0, 8))
New-Item -ItemType Directory -Force -Path $workDir | Out-Null
try {
    $apksPath = Join-Path $workDir 'universal.apks'
    & $btCmd @btArgsPrefix build-apks --bundle=$bundleFull --output=$apksPath --mode=universal --overwrite 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) { Stop-CouldNotVerify "bundletool build-apks failed (exit $LASTEXITCODE)" }

    $unzipDir = Join-Path $workDir 'unzipped'
    Expand-Archive -LiteralPath $apksPath -DestinationPath $unzipDir -Force
    $universalApk = Join-Path $unzipDir 'universal.apk'
    if (-not (Test-Path -LiteralPath $universalApk)) { Stop-CouldNotVerify 'universal.apk missing from bundletool output' }

    $badging = & $aapt2.FullName dump badging $universalApk 2>&1
    if ($LASTEXITCODE -ne 0) { Stop-CouldNotVerify "aapt2 dump badging failed (exit $LASTEXITCODE)" }

    $pkg = $null; $vCode = 0L; $vName = ''; $minSdk = 0; $targetSdk = 0
    $reqFeatures = [System.Collections.Generic.List[string]]::new()
    $abis = [System.Collections.Generic.List[string]]::new()
    foreach ($l in $badging) {
        if ($l -match "^package:\s+name='([^']*)'\s+versionCode='(\d+)'") {
            $pkg = $Matches[1]; $vCode = [long]$Matches[2]
            if ($l -match "versionName='([^']*)'") { $vName = $Matches[1] }
        }
        elseif ($l -match "^(?:minSdkVersion|sdkVersion):'(\d+)'") { $minSdk = [int]$Matches[1] }
        elseif ($l -match "^targetSdkVersion:'(\d+)'") { $targetSdk = [int]$Matches[1] }
        elseif ($l -match "^\s*uses-feature:\s+name='([^']*)'") {
            if ($reqFeatures -notcontains $Matches[1]) { $reqFeatures.Add($Matches[1]) }
        }
        elseif ($l -match "^native-code:\s*(.+)$") {
            foreach ($m in [regex]::Matches($Matches[1], "'([^']+)'")) {
                if ($abis -notcontains $m.Groups[1].Value) { $abis.Add($m.Groups[1].Value) }
            }
        }
    }

    $manifestText = (& $btCmd @btArgsPrefix dump manifest --bundle=$bundleFull 2>&1) -join "`n"
    if ($LASTEXITCODE -ne 0) { Stop-CouldNotVerify "bundletool dump manifest failed (exit $LASTEXITCODE)" }
    $fgsList = [System.Collections.Generic.List[string]]::new()
    foreach ($m in [regex]::Matches($manifestText, 'android\.permission\.FOREGROUND_SERVICE\w*')) {
        if ($fgsList -notcontains $m.Value) { $fgsList.Add($m.Value) }
    }
    foreach ($m in [regex]::Matches($manifestText, 'android:foregroundServiceType="([^"]+)"')) {
        $val = "type:$($m.Groups[1].Value)"
        if ($fgsList -notcontains $val) { $fgsList.Add($val) }
    }

    $failures = Compare-PlayBundleFacts -Record $record -TargetFamily $Family -Package $pkg -VersionCode $vCode `
        -MinSdk $minSdk -TargetSdk $targetSdk -RequiredFeatures @($reqFeatures) -Abis @($abis) -FgsItems @($fgsList) `
        -DeclaredFgs $DeclaredForegroundService -CheckDate $AsOfDate -AllowBaselineCode:$AllowSameBaseline
    $newFgs = @(Get-NewForegroundService -Record $record -TargetFamily $Family -FgsItems @($fgsList))

    Write-Host "bundle      $(Split-Path -Leaf $bundleFull) ($Family)"
    Write-Host "package     $pkg"
    Write-Host "versionName $vName"
    Write-Host "versionCode $vCode"
    Write-Host "sdk         min=$minSdk target=$targetSdk"
    Write-Host "features    $(if ($reqFeatures.Count) { $reqFeatures -join ', ' } else { '(none)' })"
    Write-Host "abis        $(if ($abis.Count) { $abis -join ', ' } else { '(none)' })"
    Write-Host "fgs         $(if ($fgsList.Count) { $fgsList -join ', ' } else { '(none)' })$(if ($newFgs.Count) { " (new: $($newFgs -join ', '))" })"

    if ($VerdictOut) {
        $base = @($record.bundles | Where-Object { $_.family -eq $Family } | Sort-Object versionCode -Descending) | Select-Object -First 1
        $floor = if ($record.floors.ContainsKey($Family)) { $record.floors[$Family] } else { $null }
        $verdict = New-PlayUploadVerdict -Family $Family -BundleName (Split-Path -Leaf $bundleFull) `
            -Sha256 (Get-FileHash -LiteralPath $bundleFull -Algorithm SHA256).Hash -Package $pkg -VersionName $vName `
            -VersionCode $vCode -MinSdk $minSdk -TargetSdk $targetSdk -RequiredFeatures @($reqFeatures) -Abis @($abis) `
            -FgsItems @($fgsList) -NewFgs $newFgs -DeclaredFgs $DeclaredForegroundService -Floor $floor `
            -BaselineCode $(if ($base) { $base.versionCode } else { 0 }) -AllowSameBaseline ([bool]$AllowSameBaseline) `
            -Failures @($failures)
        $verdictDir = Split-Path -Parent ([IO.Path]::GetFullPath($VerdictOut))
        if ($verdictDir) { New-Item -ItemType Directory -Force -Path $verdictDir | Out-Null }
        $verdict | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath $VerdictOut -Encoding utf8NoBOM
        Write-Host "verdict     $VerdictOut"
    }

    if ($failures.Count -gt 0) {
        $failures | ForEach-Object { Write-Host "FAIL $_" -ForegroundColor Red }
        Write-Host "check-play-upload: FAIL ($($failures.Count))" -ForegroundColor Red
        exit 1
    }
    Write-Host "check-play-upload: PASS ($Family $vCode)" -ForegroundColor Green
    exit 0
}
finally {
    Remove-Item -LiteralPath $workDir -Recurse -Force -ErrorAction SilentlyContinue
}
