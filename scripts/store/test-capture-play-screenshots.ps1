#requires -Version 7.0
<#
.SYNOPSIS
    Fast isolated self-test for Play listing screenshot tooling (DEVINF-0065).

.DESCRIPTION
    Exercises capture-play-screenshots.ps1 -DryRun, check-play-screenshots.ps1 CLI exit codes (0/1/2),
    and Invoke-PlayValidation / security helpers in an isolated throwaway tree under temp/DEVINF-0065/selftest
    without touching devices, APKs, or repository files. Runs in under 5 seconds and removes temp tree in finally.
#>
[CmdletBinding(PositionalBinding = $false)]
param()

$ErrorActionPreference = 'Stop'
$sw = [System.Diagnostics.Stopwatch]::StartNew()

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$captureScript = Join-Path $PSScriptRoot 'capture-play-screenshots.ps1'
$checkScript = Join-Path $PSScriptRoot 'check-play-screenshots.ps1'
$realRecipePath = Join-Path $PSScriptRoot 'play-capture-recipes.json'

. (Join-Path $PSScriptRoot '_play-capture.ps1')
Ensure-SystemDrawing

$tmpRoot = Join-Path $repoRoot 'temp\DEVINF-0065\selftest'

function New-SyntheticPngBytes {
    param(
        [int] $Width,
        [int] $Height,
        [System.Drawing.Imaging.PixelFormat] $Format = [System.Drawing.Imaging.PixelFormat]::Format24bppRgb
    )
    $bmp = [System.Drawing.Bitmap]::new($Width, $Height, $Format)
    $ms = [System.IO.MemoryStream]::new()
    try {
        $g = [System.Drawing.Graphics]::FromImage($bmp)
        try {
            $g.Clear([System.Drawing.Color]::FromArgb(255, 240, 244, 248))
        } finally {
            $g.Dispose()
        }
        $bmp.Save($ms, [System.Drawing.Imaging.ImageFormat]::Png)
        return ,$ms.ToArray()
    } finally {
        $ms.Dispose()
        $bmp.Dispose()
    }
}

function Write-MinimalResXml {
    param(
        [string] $Path,
        [hashtable] $Strings
    )
    $dir = Split-Path -Parent $Path
    New-FileDoDirectory -Path $dir
    $sb = [System.Text.StringBuilder]::new()
    [void]$sb.AppendLine('<resources>')
    foreach ($k in $Strings.Keys) {
        [void]$sb.AppendLine("    <string name=`"$k`">$($Strings[$k])</string>")
    }
    [void]$sb.AppendLine('</resources>')
    [System.IO.File]::WriteAllText($Path, $sb.ToString(), [System.Text.UTF8Encoding]::new($false))
}

function Assert-True {
    param([bool] $Condition, [string] $Message)
    if (-not $Condition) { throw "ASSERT FAILED: $Message" }
}

function Invoke-CliBatch {
    param([Parameter(Mandatory)][string] $ScriptBlockText)
    $wrapped = "$ScriptBlockText`nexit 0"
    $out = & pwsh -NoProfile -Command $wrapped 2>&1
    if ($LASTEXITCODE -ne 0) {
        throw "Subprocess CLI assertion failed ($LASTEXITCODE): $($out -join "`n")"
    }
}

try {
    if (Test-Path -LiteralPath $tmpRoot) {
        Remove-FileDoItem -Path $tmpRoot -Permanent
    }
    New-FileDoDirectory -Path $tmpRoot

    # 1. Seed minimal recipe + source inputs + localized strings matching play-capture-recipes.json
    $destRecipeDir = Join-Path $tmpRoot 'scripts\store'
    New-FileDoDirectory -Path $destRecipeDir
    Copy-FileDoItem -Source $realRecipePath -Destination (Join-Path $destRecipeDir 'play-capture-recipes.json') -Replace -Permanent

    foreach ($dummyDir in @(
        'phone\src\main\kotlin\com\sza\deviceinfo\ui\systeminfo',
        'phone\src\main\kotlin\com\sza\deviceinfo\domain\systeminfo',
        'phone\src\main\res\layout',
        'wear\src\main\kotlin\com\sza\deviceinfo\wear\ui\apps\systeminfo',
        'wear\src\main\kotlin\com\sza\deviceinfo\wear\domain\systeminfo'
    )) {
        $d = Join-Path $tmpRoot $dummyDir
        New-FileDoDirectory -Path $d
        [System.IO.File]::WriteAllText((Join-Path $d 'Marker.txt'), "fixture-$dummyDir")
    }
    $menuPath = Join-Path $tmpRoot 'phone\src\main\res\menu\menu_system_info.xml'
    New-FileDoDirectory -Path (Split-Path -Parent $menuPath)
    [System.IO.File]::WriteAllText($menuPath, '<menu/>')
    [System.IO.File]::WriteAllText((Join-Path $tmpRoot 'gradle.properties'), "deviceinfo.sentinel.versionName=2.61.1100.000`ndeviceinfo.sentinel.versionCode.phone=261110000`n")

    $phoneStrings = @{
        en = @{ sysinfo_section_battery = 'Battery'; sysinfo_section_display = 'Display'; sysinfo_section_memory = 'Memory'; sysinfo_section_hardware = 'Hardware'; sysinfo_section_sensors = 'Sensors'; sysinfo_field_battery_level = 'Level' }
        ru = @{ sysinfo_section_battery = 'Батарея'; sysinfo_section_display = 'Экран'; sysinfo_section_memory = 'Память'; sysinfo_section_hardware = 'Оборудование'; sysinfo_section_sensors = 'Датчики'; sysinfo_field_battery_level = 'Уровень' }
        uk = @{ sysinfo_section_battery = 'Батарея'; sysinfo_section_display = 'Екран'; sysinfo_section_memory = "Пам'ять"; sysinfo_section_hardware = 'Обладнання'; sysinfo_section_sensors = 'Датчики'; sysinfo_field_battery_level = 'Рівень' }
    }
    $wearStrings = @{
        en = @{ system_info_section_device = 'Device'; system_info_section_app = 'App'; system_info_section_health = 'Health'; system_info_section_memory = 'Memory' }
        ru = @{ system_info_section_device = 'Устройство'; system_info_section_app = 'Приложение'; system_info_section_health = 'Состояние'; system_info_section_memory = 'Память' }
        uk = @{ system_info_section_device = 'Пристрій'; system_info_section_app = 'Програма'; system_info_section_health = 'Стан'; system_info_section_memory = "Пам'ять" }
    }
    foreach ($loc in @('en', 'ru', 'uk')) {
        $suffix = if ($loc -eq 'en') { '' } else { "-$loc" }
        Write-MinimalResXml -Path (Join-Path $tmpRoot "phone\src\main\res\values$suffix\strings_systeminfo.xml") -Strings $phoneStrings[$loc]
        Write-MinimalResXml -Path (Join-Path $tmpRoot "wear\src\main\res\values$suffix\strings_systeminfo.xml") -Strings $wearStrings[$loc]
    }

    # 2. Verify NOT HELD (0) and -Require FAIL (1) + capture -DryRun CLI contract in one subprocess
    $cliChecks = @"
`$ErrorActionPreference = 'Stop'
`$o0 = & '$checkScript' -Root '$tmpRoot' -Json | ConvertFrom-Json
if (`$LASTEXITCODE -ne 0 -or `$o0.Status -ne 'NOT HELD') { throw 'Expected NOT HELD 0' }
`$o1 = & '$checkScript' -Root '$tmpRoot' -Require -Json | ConvertFrom-Json
if (`$LASTEXITCODE -ne 1 -or `$o1.Status -ne 'FAIL') { throw 'Expected Require FAIL 1' }
`$d0 = & '$captureScript' -DryRun -Root '$tmpRoot' *>&1
if (`$LASTEXITCODE -ne 0 -or ((`$d0 -join "`n") -notmatch 'DryRun OK: 21 planned shot')) { throw 'Expected DryRun OK' }
`$d1 = & '$captureScript' -DryRun -Root '$tmpRoot' -ProductVersion '2.61.1100.000' *>&1
if (`$LASTEXITCODE -ne 1) { throw 'Expected sentinel DryRun fail' }
"@
    Invoke-CliBatch $cliChecks

    # 3. Verify 32bppArgb -> 24bppRgb conversion helper strips alpha channel cleanly
    $rgbaRaw = New-SyntheticPngBytes -Width 540 -Height 960 -Format ([System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $rgbaInfo = Get-PngInfo -Bytes $rgbaRaw
    Assert-True ($rgbaInfo.HasAlpha -and $rgbaInfo.PixelFormat -eq '32bppArgb') 'Fixture PNG should start as 32bppArgb'
    $rgb24PhoneBytes = ConvertTo-Rgb24PngBytes -PngBytes $rgbaRaw
    $rgb24PhoneInfo = Get-PngInfo -Bytes $rgb24PhoneBytes
    Assert-True ((-not $rgb24PhoneInfo.HasAlpha) -and $rgb24PhoneInfo.PixelFormat -eq '24bppRgb' -and $rgb24PhoneInfo.Width -eq 540 -and $rgb24PhoneInfo.Height -eq 960) 'Converted phone PNG must be 24bppRgb without alpha'

    $rgb24WearBytes = ConvertTo-Rgb24PngBytes -PngBytes (New-SyntheticPngBytes -Width 454 -Height 454 -Format ([System.Drawing.Imaging.PixelFormat]::Format32bppArgb))
    $rgb24WearInfo = Get-PngInfo -Bytes $rgb24WearBytes

    # 4. Build complete valid 21-capture manifest and assert PASS (exit 0)
    $recipe = Read-PlayRecipe -Root $tmpRoot
    $phoneSha = Get-BytesSha256 -Bytes $rgb24PhoneBytes
    $wearSha = Get-BytesSha256 -Bytes $rgb24WearBytes
    $rows = [System.Collections.Generic.List[object]]::new()

    foreach ($loc in @($recipe.locales)) {
        $appLoc = [string]$loc.appLocale
        $listingLoc = [string]$loc.listingLocale
        $inHash = (Get-PlayRecipeInputHash -Root $tmpRoot -Recipe $recipe -AppLocale $appLoc).Hash
        foreach ($surfaceName in @('phone', 'wear')) {
            $surf = $recipe.surfaces[$surfaceName]
            $isPhone = ($surfaceName -eq 'phone')
            $bytes = if ($isPhone) { $rgb24PhoneBytes } else { $rgb24WearBytes }
            $info = if ($isPhone) { $rgb24PhoneInfo } else { $rgb24WearInfo }
            $sha = if ($isPhone) { $phoneSha } else { $wearSha }
            foreach ($s in @($surf.shots)) {
                $rel = "scripts/store/captures/$surfaceName/$listingLoc/$($s.fileName)"
                $full = Join-Path $tmpRoot ($rel -replace '/', '\')
                New-FileDoDirectory -Path (Split-Path -Parent $full)
                [System.IO.File]::WriteAllBytes($full, $bytes)
                $rows.Add([ordered]@{
                    surface       = $surfaceName
                    listingLocale = $listingLoc
                    appLocale     = $appLoc
                    id            = [string]$s.id
                    title         = [string]$s.title
                    sectionKey    = [string]$s.sectionKey
                    file          = $rel
                    theme         = [string]$surf.theme
                    flavor        = [string]$surf.flavor
                    version       = '1.0.2'
                    versionCode   = 10002
                    device        = if ($isPhone) { 'Pixel_9' } else { 'Wear_OS_Large_Round' }
                    deviceApi     = 35
                    width         = $info.Width
                    height        = $info.Height
                    pixelFormat   = '24bppRgb'
                    bytes         = $info.Bytes
                    sha256        = $sha
                    origin        = "$surfaceName-fixture"
                    capturedOn    = '2026-11-24'
                    inputsHash    = $inHash
                    piiCheck      = [ordered]@{ status = 'PASS'; checkedNodes = 14; patternsChecked = 14 }
                })
            }
        }
    }

    $manifestPath = Join-Path $tmpRoot 'scripts\store\captures\screenshots-manifest.json'
    $writeManifest = {
        param([object[]] $ManifestRows)
        $doc = [ordered]@{ schemaVersion = 1; packageId = 'com.sza.deviceinfo'; generatedOn = '2026-11-24T19:00:00Z'; screenshots = $ManifestRows }
        [System.IO.File]::WriteAllText($manifestPath, ($doc | ConvertTo-Json -Depth 8), [System.Text.UTF8Encoding]::new($false))
    }

    & $writeManifest $rows.ToArray()
    $rPass = Invoke-PlayValidation -Root $tmpRoot -Require -ExpectVersion '1.0.2'
    Assert-True ($rPass.ExitCode -eq 0 -and $rPass.SummaryLine -match 'PASS \(21/21') "Expected PASS (21/21), got $($rPass.ExitCode): $($rPass.SummaryLine)"

    # 5. Negative: version mismatch
    $rBadVer = Invoke-PlayValidation -Root $tmpRoot -ExpectVersion '9.9.9'
    Assert-True ($rBadVer.ExitCode -eq 1 -and (($rBadVer.Violations -join "`n") -match 'expected .9\.9\.9')) 'Expected ExpectVersion mismatch failure'

    # 6. Negative: restricted flavor + sentinel version + failed piiCheck
    $badRows = @($rows | ForEach-Object { $c = [ordered]@{}; foreach ($k in $_.Keys) { $c[$k] = $_[$k] }; $c })
    $badRows[0]['flavor'] = 'restricted'
    $badRows[1]['version'] = '2.61.1100.000'
    $badRows[2]['piiCheck'] = [ordered]@{ status = 'FAIL'; checkedNodes = 10; patternsChecked = 14 }
    & $writeManifest $badRows
    $rBadMeta = Invoke-PlayValidation -Root $tmpRoot
    $badMetaText = $rBadMeta.Violations -join "`n"
    Assert-True ($rBadMeta.ExitCode -eq 1 -and $badMetaText -match 'restricted' -and $badMetaText -match 'sentinel' -and $badMetaText -match 'piiCheck') 'Expected flavor, sentinel, and piiCheck violations'
    Assert-True (Test-PlaySentinelVersion -Recipe $recipe -Version '2.61.1100.000-DEBUG') 'Expected -DEBUG suffixed sentinel version to be rejected'

    # 7. Negative: bad Play phone aspect (270x606 = 2.244 ratio) + Wear non-square (540x960) + RGBA alpha PNG
    $badGeomRows = @($rows | ForEach-Object { $c = [ordered]@{}; foreach ($k in $_.Keys) { $c[$k] = $_[$k] }; $c })
    $uncroppedPhone = ConvertTo-Rgb24PngBytes -PngBytes (New-SyntheticPngBytes -Width 270 -Height 606 -Format ([System.Drawing.Imaging.PixelFormat]::Format24bppRgb))
    [System.IO.File]::WriteAllBytes((Join-Path $tmpRoot ($badGeomRows[0]['file'] -replace '/', '\')), $uncroppedPhone)
    $badGeomRows[0]['width'] = 270; $badGeomRows[0]['height'] = 606; $badGeomRows[0]['bytes'] = $uncroppedPhone.Length; $badGeomRows[0]['sha256'] = (Get-BytesSha256 -Bytes $uncroppedPhone)

    $wearRowIdx = [int]($badGeomRows | ForEach-Object -Begin { $i = 0 } -Process { if ($_.surface -eq 'wear') { $i }; $i++ } | Select-Object -First 1)
    [System.IO.File]::WriteAllBytes((Join-Path $tmpRoot ($badGeomRows[$wearRowIdx]['file'] -replace '/', '\')), $rgbaRaw)
    $badGeomRows[$wearRowIdx]['width'] = 540; $badGeomRows[$wearRowIdx]['height'] = 960; $badGeomRows[$wearRowIdx]['pixelFormat'] = '32bppArgb'; $badGeomRows[$wearRowIdx]['bytes'] = $rgbaRaw.Length; $badGeomRows[$wearRowIdx]['sha256'] = (Get-BytesSha256 -Bytes $rgbaRaw)
    & $writeManifest $badGeomRows
    $rBadGeom = Invoke-PlayValidation -Root $tmpRoot
    $badGeomText = $rBadGeom.Violations -join "`n"
    Assert-True ($rBadGeom.ExitCode -eq 1 -and $badGeomText -match 'aspect ratio' -and $badGeomText -match '1:1 square' -and $badGeomText -match 'alpha channel') 'Expected phone aspect, wear 1:1, and alpha channel violations'

    # 8. Negative: missing listing locale + hash tamper + stale inputsHash
    $subsetRows = @($rows | Where-Object { $_.listingLocale -ne 'uk' })
    & $writeManifest $subsetRows
    $rMissingUk = Invoke-PlayValidation -Root $tmpRoot
    $missingText = $rMissingUk.Violations -join "`n"
    Assert-True ($rMissingUk.ExitCode -eq 1 -and $missingText -match 'missing capture' -and $missingText -match 'uk') 'Expected missing uk locale failure'

    foreach ($row in $rows) {
        $b = if ($row.surface -eq 'phone') { $rgb24PhoneBytes } else { $rgb24WearBytes }
        [System.IO.File]::WriteAllBytes((Join-Path $tmpRoot ($row.file -replace '/', '\')), $b)
    }
    $tampered = @($rows | ForEach-Object { $c = [ordered]@{}; foreach ($k in $_.Keys) { $c[$k] = $_[$k] }; $c })
    $tampered[0]['sha256'] = '0' * 64
    & $writeManifest $tampered
    $rTamper = Invoke-PlayValidation -Root $tmpRoot
    Assert-True ($rTamper.ExitCode -eq 1 -and (($rTamper.Violations -join "`n") -match 'SHA-256 mismatch')) 'Expected SHA-256 mismatch failure'

    & $writeManifest $rows.ToArray()
    Write-MinimalResXml -Path (Join-Path $tmpRoot 'wear\src\main\res\values-ru\strings_systeminfo.xml') -Strings @{
        system_info_section_device = 'Устройство v2'; system_info_section_app = 'Приложение'; system_info_section_health = 'Состояние'; system_info_section_memory = 'Память'
    }
    $rStale = Invoke-PlayValidation -Root $tmpRoot
    Assert-True ($rStale.ExitCode -eq 1 -and (($rStale.Violations -join "`n") -match 'stale inputsHash')) 'Expected stale inputsHash failure'

    # 8b. Carry-forward attestation (DEVINF-0123): accepted while bound to the current hash, lapsed by a further change
    $carryPath = Join-Path $tmpRoot 'scripts\store\captures\carry-forward.json'
    $writeCarry = {
        param([object[]] $Attestations)
        $doc = [ordered]@{ schemaVersion = 1; attestations = $Attestations }
        [System.IO.File]::WriteAllText($carryPath, ($doc | ConvertTo-Json -Depth 6), [System.Text.UTF8Encoding]::new($false))
    }
    $carryRows = foreach ($loc in @($recipe.locales)) {
        $prior = [string](@($rows | Where-Object { $_.listingLocale -eq [string]$loc.listingLocale })[0].inputsHash)
        [ordered]@{
            slice = [string]$loc.listingLocale; priorVersion = '1.0.2'; priorInputsHash = $prior; targetVersion = '1.0.3'
            inputsHash = (Get-PlayRecipeInputHash -Root $tmpRoot -Recipe $recipe -AppLocale ([string]$loc.appLocale)).Hash
            changedInputs = @('wear/src/main/res/values-ru/strings_systeminfo.xml'); reason = 'fixture: a string no screenshot shows'; date = '2026-12-17'
        }
    }
    & $writeCarry @($carryRows)
    $rCarry = Invoke-PlayValidation -Root $tmpRoot -Require -ExpectVersion '1.0.3'
    Assert-True ($rCarry.ExitCode -eq 0 -and $rCarry.CarriedCount -eq 21 -and $rCarry.SummaryLine -match '21 by carry-forward') "Expected carry-forward PASS for 1.0.3, got $($rCarry.ExitCode): $($rCarry.SummaryLine) $($rCarry.Violations -join '; ')"
    $rCarryOther = Invoke-PlayValidation -Root $tmpRoot -ExpectVersion '1.0.4'
    Assert-True ($rCarryOther.ExitCode -eq 1 -and (($rCarryOther.Violations -join "`n") -match "version '1\.0\.2' != expected '1\.0\.4'")) 'Expected an attestation for 1.0.3 not to cover 1.0.4'
    Write-MinimalResXml -Path (Join-Path $tmpRoot 'wear\src\main\res\values-ru\strings_systeminfo.xml') -Strings @{
        system_info_section_device = 'Устройство v3'; system_info_section_app = 'Приложение'; system_info_section_health = 'Состояние'; system_info_section_memory = 'Память'
    }
    $rLapsed = Invoke-PlayValidation -Root $tmpRoot -ExpectVersion '1.0.3'
    $lapsedText = $rLapsed.Violations -join "`n"
    Assert-True ($rLapsed.ExitCode -eq 1 -and $lapsedText -match 'ru-RU.*stale inputsHash.*no longer holds' -and $lapsedText -notmatch 'en-US' -and $lapsedText -notmatch '/uk/') "Expected only ru-RU to lapse after a further change: $lapsedText"
    $brokenCarry = @($carryRows | ForEach-Object { $c = [ordered]@{}; foreach ($k in $_.Keys) { $c[$k] = $_[$k] }; $c })
    $brokenCarry[0]['reason'] = ''
    $brokenCarry[1]['targetVersion'] = '2.61.1100.000'
    & $writeCarry $brokenCarry
    $rBrokenCarry = Invoke-PlayValidation -Root $tmpRoot
    $brokenText = $rBrokenCarry.Violations -join "`n"
    Assert-True ($rBrokenCarry.ExitCode -eq 1 -and $brokenText -match "missing 'reason'" -and $brokenText -match 'is the build sentinel') "Expected malformed and sentinel attestations to fail: $brokenText"
    Remove-FileDoItem -Path $carryPath -Permanent

    # 9. UI-dump security screening + Find-UiNode locator + restricted APK assertion tests
    $cleanXml = '<hierarchy><node text="Battery (17)" content-desc="" clickable="true" bounds="[0,0][100,50]"/><node text="74%" content-desc="" clickable="false" bounds="[0,50][100,100]"/></hierarchy>'
    $cleanNodes = ConvertFrom-UiDump -Xml $cleanXml
    $cleanSec = Test-PlayUiDumpSecurity -Nodes $cleanNodes -Recipe $recipe
    Assert-True ($cleanSec.Passed -and $cleanSec.CheckedNodes -eq 2) 'Clean UI dump should pass security screening'

    $battLoc = Resolve-Locator -Root $tmpRoot -Module 'phone' -Locale 'en' -Locator @{ by = 'textRef'; value = 'sysinfo_section_battery' }
    $battHit = Find-UiNode -Nodes $cleanNodes -Resolved $battLoc -ScreenWidth 1080 -ScreenHeight 1920
    Assert-True ($null -ne $battHit -and $battHit.Text -eq 'Battery (17)') 'Find-UiNode must locate collapsed Battery (17) header from ConvertFrom-UiDump'

    $dirtyXml = '<hierarchy><node text="192.168.1.44" content-desc="" bounds="[0,0][10,10]"/><node text="user@example.com" content-desc="" bounds="[0,0][10,10]"/><node text="ranchu / userdebug" content-desc="" bounds="[0,0][10,10]"/><node text="Extended diagnostics" content-desc="" bounds="[0,0][10,10]"/></hierarchy>'
    $dirtyNodes = ConvertFrom-UiDump -Xml $dirtyXml
    $dirtySec = Test-PlayUiDumpSecurity -Nodes $dirtyNodes -Recipe $recipe
    Assert-True ((-not $dirtySec.Passed) -and $dirtySec.Findings.Count -ge 4) 'Dirty UI dump must trigger IP, email, ranchu, and restricted findings'

    $threwRestricted = $false
    try {
        Assert-PlayNonRestrictedFlavor -SurfaceName 'phone' -Surface $recipe.surfaces.phone -Flavor 'store' -ApkPath 'phone/build/outputs/apk/restricted/debug/phone-restricted-debug.apk'
    } catch {
        $threwRestricted = $true
    }
    Assert-True $threwRestricted 'Restricted APK path must throw'

    # 10. Exit 2 CLI check when recipe is missing
    Remove-FileDoItem -Path (Join-Path $destRecipeDir 'play-capture-recipes.json') -Permanent
    Invoke-CliBatch @"
`$ErrorActionPreference = 'Stop'
`$o2 = & '$checkScript' -Root '$tmpRoot' -Json | ConvertFrom-Json
if (`$LASTEXITCODE -ne 2 -or `$o2.Status -ne 'ERROR') { throw "Expected exit 2 ERROR, got `$LASTEXITCODE" }
"@

    $sw.Stop()
    Write-Host ("test-capture-play-screenshots: PASS (10 check groups, {0} ms)" -f [int]$sw.ElapsedMilliseconds)
    exit 0
}
catch {
    Write-Error "test-capture-play-screenshots: FAILED ($($_.InvocationInfo.ScriptName):$($_.InvocationInfo.ScriptLineNumber)): $($_.Exception.Message)`n$($_.ScriptStackTrace)" -ErrorAction Continue
    exit 1
}
finally {
    if (Test-Path -LiteralPath $tmpRoot) {
        Remove-FileDoItem -Path $tmpRoot -Permanent -IgnoreErrors
    }
}
