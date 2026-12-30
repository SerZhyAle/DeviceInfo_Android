#requires -Version 7.0
<#
.SYNOPSIS
    Self-test for scripts/release/check-play-upload.ps1 (fast tier, synthetic bundle facts against a record of its own, so a release does not move it).
#>
$ErrorActionPreference = 'Stop'
$scriptPath = Join-Path $PSScriptRoot 'check-play-upload.ps1'
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'filedo-cli.ps1')

# The record under test: fixed codes and dates, never the live PLAY_RELEASE_RECORD.md.
$fixture = @'
## 4. Target-API floors (rule 8)

| Form factor | Minimum target API | Date read | Source |
| --- | --- | --- | --- |
| Phone and tablet | 36 | 2026-11-15 | fixture |
| Wear OS | 35 | 2026-11-15 | fixture |

## 5. Released bundles and reach baselines (rules 5, 6, 9 and 22)

| Version name | Family | versionCode | Track(s) | Bundle SHA-256 | minSdk | targetSdk | Required features | ABIs | FGS |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `2.61.1151.340` | phone | `261115134` | `production` | `00..00` | 26 | 36 | `android.hardware.faketouch` | (none) | (none) |
| `2.61.1151.340` | wear | `261115138` | `wear:production` | `00..00` | 28 | 36 | `android.hardware.type.watch`, `android.hardware.faketouch`, `android.hardware.wifi` | `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` | (none) |
'@
$recordPath = [IO.Path]::GetTempFileName()
Write-FileDoText -Path $recordPath -Text ((@($fixture) -join [Environment]::NewLine) + [Environment]::NewLine)

& pwsh -NoProfile -File $scriptPath -CheckRecordOnly -RecordPath $recordPath -AsOfDate ([datetime]'2026-11-16') | Out-Null
$checkExit = $LASTEXITCODE
if ($checkExit -ne 0) {
    Remove-FileDoItem -Path $recordPath -Permanent
    Write-Host "test-play-upload: FAIL (-CheckRecordOnly exited $checkExit)" -ForegroundColor Red
    exit 1
}

# Extract functions from check-play-upload.ps1 to test Compare-PlayBundleFacts directly
$ast = [System.Management.Automation.Language.Parser]::ParseFile($scriptPath, [ref]$null, [ref]$null)
$fnDefs = $ast.FindAll({ param($n) $n -is [System.Management.Automation.Language.FunctionDefinitionAst] }, $false)
foreach ($fn in $fnDefs) { Invoke-Expression $fn.Extent.Text }

$record = Read-ReleaseRecord $recordPath
Remove-FileDoItem -Path $recordPath -Permanent
$asOf = [datetime]'2026-11-16'

$passed = 0; $failed = 0
function Assert-Case([string]$Name, [bool]$Condition) {
    if ($Condition) { $script:passed++ }
    else { $script:failed++; Write-Host "  FAIL $Name" -ForegroundColor Red }
}

# 1. Valid next phone candidate
$r1 = Compare-PlayBundleFacts -Record $record -TargetFamily 'phone' -Package 'com.sza.deviceinfo' `
    -VersionCode 261116001 -MinSdk 26 -TargetSdk 36 -RequiredFeatures @('android.hardware.faketouch') `
    -Abis @() -FgsItems @() -CheckDate $asOf
Assert-Case 'valid phone candidate' ($r1.Count -eq 0)

# 2. Valid next wear candidate
$r2 = Compare-PlayBundleFacts -Record $record -TargetFamily 'wear' -Package 'com.sza.deviceinfo' `
    -VersionCode 261116007 -MinSdk 28 -TargetSdk 36 `
    -RequiredFeatures @('android.hardware.type.watch', 'android.hardware.faketouch', 'android.hardware.wifi') `
    -Abis @('arm64-v8a', 'armeabi-v7a', 'x86', 'x86_64') -FgsItems @() -CheckDate $asOf
Assert-Case 'valid wear candidate' ($r2.Count -eq 0)

# 3. Rule 1: wrong package
$r3 = Compare-PlayBundleFacts -Record $record -TargetFamily 'phone' -Package 'com.sza.other' `
    -VersionCode 261116001 -MinSdk 26 -TargetSdk 36 -RequiredFeatures @('android.hardware.faketouch') -CheckDate $asOf
Assert-Case 'reject wrong package' (@($r3 | Where-Object { $_ -match 'Rule 1' }).Count -eq 1)

# 4. Rule 6: lowered or reused versionCode (phone <= wear's 261115138)
$r4 = Compare-PlayBundleFacts -Record $record -TargetFamily 'phone' -Package 'com.sza.deviceinfo' `
    -VersionCode 261115138 -MinSdk 26 -TargetSdk 36 -RequiredFeatures @('android.hardware.faketouch') -CheckDate $asOf
Assert-Case 'reject reused/lowered versionCode' (@($r4 | Where-Object { $_ -match 'Rule 6' }).Count -eq 1)

# 5. Rule 8: stale floor reading (> 30 days)
$r5 = Compare-PlayBundleFacts -Record $record -TargetFamily 'phone' -Package 'com.sza.deviceinfo' `
    -VersionCode 261116001 -MinSdk 26 -TargetSdk 36 -RequiredFeatures @('android.hardware.faketouch') `
    -CheckDate ([datetime]'2026-12-20')
Assert-Case 'reject stale floor reading' (@($r5 | Where-Object { $_ -match 'Rule 8.*days old' }).Count -eq 1)

# 6. Rule 8: targetSdk below floor
$r6 = Compare-PlayBundleFacts -Record $record -TargetFamily 'phone' -Package 'com.sza.deviceinfo' `
    -VersionCode 261116001 -MinSdk 26 -TargetSdk 35 -RequiredFeatures @('android.hardware.faketouch') -CheckDate $asOf
Assert-Case 'reject targetSdk below floor' (@($r6 | Where-Object { $_ -match 'Rule 8.*targetSdkVersion' }).Count -eq 1)

# 7. Rule 9: new required feature (e.g. screen.portrait)
$r7 = Compare-PlayBundleFacts -Record $record -TargetFamily 'phone' -Package 'com.sza.deviceinfo' `
    -VersionCode 261116001 -MinSdk 26 -TargetSdk 36 `
    -RequiredFeatures @('android.hardware.faketouch', 'android.hardware.screen.portrait') -CheckDate $asOf
Assert-Case 'reject new required feature' (@($r7 | Where-Object { $_ -match 'Rule 9.*uses-feature' }).Count -eq 1)

# 8. Rule 9: higher minSdk
$r8 = Compare-PlayBundleFacts -Record $record -TargetFamily 'phone' -Package 'com.sza.deviceinfo' `
    -VersionCode 261116001 -MinSdk 28 -TargetSdk 36 -RequiredFeatures @('android.hardware.faketouch') -CheckDate $asOf
Assert-Case 'reject higher minSdk' (@($r8 | Where-Object { $_ -match 'Rule 9.*minSdkVersion' }).Count -eq 1)

# Rule 9: a lower minSdk widens reach (26 to 24 is accepted)
$r8b = Compare-PlayBundleFacts -Record $record -TargetFamily 'phone' -Package 'com.sza.deviceinfo' `
    -VersionCode 261116001 -MinSdk 24 -TargetSdk 36 -RequiredFeatures @('android.hardware.faketouch') -CheckDate $asOf
Assert-Case 'accept lower minSdk' ($r8b.Count -eq 0)

# 9. Rule 9: dropped ABI on wear
$r9 = Compare-PlayBundleFacts -Record $record -TargetFamily 'wear' -Package 'com.sza.deviceinfo' `
    -VersionCode 261116007 -MinSdk 28 -TargetSdk 36 `
    -RequiredFeatures @('android.hardware.type.watch', 'android.hardware.faketouch', 'android.hardware.wifi') `
    -Abis @('armeabi-v7a', 'x86') -CheckDate $asOf
Assert-Case 'reject dropped ABI' (@($r9 | Where-Object { $_ -match 'Rule 9.*dropped ABI' }).Count -ge 1)

# 10. Rule 22: new foreground-service permission
$r10 = Compare-PlayBundleFacts -Record $record -TargetFamily 'phone' -Package 'com.sza.deviceinfo' `
    -VersionCode 261116001 -MinSdk 26 -TargetSdk 36 -RequiredFeatures @('android.hardware.faketouch') `
    -FgsItems @('android.permission.FOREGROUND_SERVICE_DATA_SYNC') -CheckDate $asOf
Assert-Case 'reject new FGS permission' (@($r10 | Where-Object { $_ -match 'Rule 22' }).Count -eq 1)
Assert-Case 'rule 22 names the 0.4 first-use stop' (@($r10 | Where-Object { $_ -match '8C' -and $_ -match 'outside any API edit' }).Count -eq 1)

# 11. Rule 22 (0.4 section 8C): a new type whose App content declaration was saved and confirmed passes
$r11 = Compare-PlayBundleFacts -Record $record -TargetFamily 'phone' -Package 'com.sza.deviceinfo' `
    -VersionCode 261116001 -MinSdk 26 -TargetSdk 36 -RequiredFeatures @('android.hardware.faketouch') `
    -FgsItems @('android.permission.FOREGROUND_SERVICE_DATA_SYNC') `
    -DeclaredFgs @('android.permission.FOREGROUND_SERVICE_DATA_SYNC') -CheckDate $asOf
Assert-Case 'accept declared new FGS' ($r11.Count -eq 0)

# 12. The new-item delta names only what the family's baseline lacks
$new12 = @(Get-NewForegroundService -Record $record -TargetFamily 'wear' -FgsItems @('type:dataSync', 'type:dataSync'))
Assert-Case 'new FGS delta' ($new12.Count -eq 2 -and $new12[0] -eq 'type:dataSync')
$new12b = @(Get-NewForegroundService -Record $record -TargetFamily 'wear' -FgsItems @())
Assert-Case 'empty FGS delta' ($new12b.Count -eq 0)

# 13. The written verdict the publisher reads (DEVINF-0063)
$floor = $record.floors['phone']
$v13 = New-PlayUploadVerdict -Family 'phone' -BundleName 'phone-store-release.aab' -Sha256 'ABCDEF' `
    -Package 'com.sza.deviceinfo' -VersionName '2.61.1160.010' -VersionCode 261116001 -MinSdk 26 -TargetSdk 36 `
    -FgsItems @('type:dataSync') -NewFgs @('type:dataSync') -DeclaredFgs @('type:dataSync', 'type:other') `
    -Floor $floor -BaselineCode 261115134 -AllowSameBaseline $false -Failures @()
$j13 = $v13 | ConvertTo-Json -Depth 6 | ConvertFrom-Json
Assert-Case 'verdict PASS without failures' ($j13.verdict -eq 'PASS' -and $j13.tool -eq 'check-play-upload' -and $j13.schema -eq 1)
Assert-Case 'verdict carries identity' ($j13.sha256 -eq 'abcdef' -and $j13.versionName -eq '2.61.1160.010' -and $j13.versionCode -eq 261116001 -and $j13.applicationId -eq 'com.sza.deviceinfo')
Assert-Case 'verdict declared only new items' (@($j13.foregroundService.declared).Count -eq 1 -and $j13.foregroundService.declared[0] -eq 'type:dataSync')
Assert-Case 'verdict floor date' ($j13.floor.minTargetApi -eq 36 -and $j13.floor.dateRead -eq '2026-11-15')
$v13b = New-PlayUploadVerdict -Family 'wear' -BundleName 'wear-release.aab' -Sha256 'ab' -Failures @('Rule 6: x')
Assert-Case 'verdict FAIL with failures' ($v13b.verdict -eq 'FAIL' -and @($v13b.failures).Count -eq 1)

if ($failed -gt 0) {
    Write-Host "test-play-upload: FAIL ($passed passed, $failed failed)" -ForegroundColor Red
    exit 1
}
Write-Host "test-play-upload: PASS ($passed expectations)" -ForegroundColor Green
exit 0
