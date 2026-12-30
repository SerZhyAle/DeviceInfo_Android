#requires -Version 7.0
<#
.SYNOPSIS
    Fast self-test of the release-ledger build hooks in scripts/build/_common.ps1, build-debug.ps1 and run-gradle.ps1.
#>
$ErrorActionPreference = 'Stop'
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
. (Join-Path $PSScriptRoot '_common.ps1')
. (Join-Path $repoRoot 'scripts\filedo-cli.ps1')

$passed = 0
$failed = 0

function Assert-True {
    param([bool]$Condition, [string]$Name, [string]$Detail = '')
    if ($Condition) {
        $script:passed++
        Write-Host "  PASS $Name" -ForegroundColor Green
    }
    else {
        $script:failed++
        Write-Host "  FAIL $Name$(if ($Detail) { ": $Detail" })" -ForegroundColor Red
    }
}

Write-Host 'test-release-ledger-hook:'

# 1. AST parse of modified build scripts
foreach ($rel in @('scripts/build/_common.ps1', 'scripts/build/build-debug.ps1', 'scripts/build/run-gradle.ps1')) {
    $tokens = $null
    $parseErrors = $null
    [void][Management.Automation.Language.Parser]::ParseFile((Join-Path $repoRoot $rel), [ref]$tokens, [ref]$parseErrors)
    Assert-True ($parseErrors.Count -eq 0) "AST parse $rel" "errors=$($parseErrors.Count)"
}

# 2. Sentinel version reader
$sentinel = Get-DeviceInfoSentinelVersion -RepoRoot $repoRoot
Assert-True ($sentinel -eq '2.61.1100.000') 'Get-DeviceInfoSentinelVersion' "got '$sentinel'"

# 3. Gradle task mapping
$compileEntries = @(Get-GradleBuildLedgerEntries -TaskList @(':phone:compileStoreDebugKotlin', ':wear:compileDebugKotlin') -RepoRoot $repoRoot)
Assert-True ($compileEntries.Count -eq 0) 'compile-only tasks produce 0 entries' "count=$($compileEntries.Count)"

$testEntries = @(Get-GradleBuildLedgerEntries -TaskList @(':phone:testStoreDebugUnitTest', ':phone:testRestrictedDebugUnitTest', ':wear:testDebugUnitTest') -RepoRoot $repoRoot)
Assert-True ($testEntries.Count -eq 3 -and ($testEntries | Where-Object Kind -eq 'test').Count -eq 3) 'unit test tasks produce 3 test entries' "count=$($testEntries.Count)"

$filteredEntries = @(Get-GradleBuildLedgerEntries -TaskList @(':phone:testStoreDebugUnitTest') -ExtraArgs @('--tests', 'com.sza.deviceinfo.Foo') -RepoRoot $repoRoot)
Assert-True ($filteredEntries.Count -eq 0) 'filtered --tests produces 0 entries' "count=$($filteredEntries.Count)"

$releaseEntries = @(Get-GradleBuildLedgerEntries -TaskList @(':phone:bundleRelease', ':wear:bundleRelease') -ExtraArgs @('-Pdeviceinfo.pin.versionName=2.61.1180.000') -RepoRoot $repoRoot)
Assert-True ($releaseEntries.Count -eq 2 -and $releaseEntries[0].Kind -eq 'release' -and $releaseEntries[0].Version -eq '2.61.1180.000') 'pinned bundleRelease tasks produce 2 release entries' "count=$($releaseEntries.Count)"

# 4. Isolated scratch repo write + non-fatal failures
$scratch = Join-Path ([IO.Path]::GetTempPath()) ("deviceinfo-ledger-hook-" + [Guid]::NewGuid().ToString('N').Substring(0, 8))
try {
    $relDir = Join-Path $scratch 'docs/releases'
    $apkDir = Join-Path $scratch 'phone/build/outputs/apk/store/debug'
    New-FileDoDirectory -Path @($relDir, $apkDir)
    Copy-FileDoItem -Source (Join-Path $repoRoot 'dev/releases/channels.json') -Destination (Join-Path $relDir 'channels.json') -Replace -Permanent
    Write-FileDoText -Path ((Join-Path $apkDir 'phone-store-debug.apk')) -Text ('dummy-apk-bytes')

    Invoke-ReleaseLedgerBuild -RepoRoot $scratch -Package 'phone' -Flavor 'store' -Kind 'debug' -Version $sentinel -Artifact 'phone/build/outputs/apk/store/debug/phone-store-debug.apk' -HarnessScript (Join-Path $repoRoot 'scripts/harness.ps1')
    $writeCode = $LASTEXITCODE
    $buildsPath = Join-Path $relDir 'builds.json'
    $renderPath = Join-Path $relDir 'RELEASES.md'
    Assert-True ($writeCode -eq 0 -and (Test-FileDoPath -Path $buildsPath) -and (Test-FileDoPath -Path $renderPath)) 'scratch build write + RELEASES.md render' "exit=$writeCode"
    if (Test-FileDoPath -Path $buildsPath) {
        $builds = Read-FileDoText -Path $buildsPath | ConvertFrom-Json
        $row = @($builds.builds) | Select-Object -First 1
        Assert-True ($null -ne $row -and $row.package -eq 'phone' -and $row.flavor -eq 'store' -and $row.kind -eq 'debug' -and $row.version -eq $sentinel -and $row.sha256) 'scratch builds.json row fields and sha256'
    }

    Invoke-ReleaseLedgerBuild -RepoRoot $scratch -Package 'phone' -Flavor 'store' -Kind 'debug' -Version $sentinel -HarnessScript (Join-Path $scratch 'missing-harness.ps1')
    Assert-True ($LASTEXITCODE -eq 0) 'missing harness is non-fatal and resets LASTEXITCODE' "exit=$LASTEXITCODE"

    $failStub = Join-Path $scratch 'fail-harness.ps1'
    Write-FileDoText -Path ($failStub) -Text ("Write-Output 'simulated failure'; exit 1`n")
    Invoke-ReleaseLedgerBuild -RepoRoot $scratch -Package 'phone' -Flavor 'store' -Kind 'debug' -Version $sentinel -HarnessScript $failStub
    Assert-True ($LASTEXITCODE -eq 0) 'failing ledger exit code is non-fatal and resets LASTEXITCODE' "exit=$LASTEXITCODE"
}
finally {
    if (Test-FileDoPath -Path $scratch) { Remove-FileDoItem -Path $scratch -Permanent -IgnoreErrors }
}

Write-Host ("test-release-ledger-hook: {0} ({1} passed, {2} failed)" -f $(if ($failed -eq 0) { 'PASS' } else { 'FAIL' }), $passed, $failed)
if ($failed -gt 0) { exit 1 }
exit 0
