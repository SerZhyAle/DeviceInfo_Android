# Shared helpers of scripts/build. Dot-source this file; it defines functions only and has no side effects.
if (-not (Get-Command Get-FileDoList -ErrorAction SilentlyContinue)) {
    . (Join-Path (Split-Path -Parent $PSScriptRoot) 'filedo-cli.ps1')
}

function Get-HarnessRoot {
    <#
    .SYNOPSIS
        Absolute path of the canon harness (the sza plugin's tools/harness), or $null when none is installed.
    .DESCRIPTION
        The same lookup order as scripts/harness.ps1: SZA_HARNESS_ROOT, then the newest installed plugin version in
        the user's Claude plugin cache, ordered as versions (2026.1002.2 sorts above 2026.913.1), not as strings.
    #>
    $candidates = @()
    if ($env:SZA_HARNESS_ROOT) { $candidates += $env:SZA_HARNESS_ROOT }
    $userHome = if ($env:USERPROFILE) { $env:USERPROFILE } elseif ($env:HOME) { $env:HOME } else { $null }
    if ($userHome) {
        $cache = Join-Path $userHome '.claude/plugins/cache/sza-unified-rules/sza'
        if (Test-Path -LiteralPath $cache) {
            $candidates += @(Get-FileDoList -Path $cache -Directories -Depth 1 |
                ForEach-Object {
                    $parsed = $null
                    [void][version]::TryParse($_.Name, [ref]$parsed)
                    [pscustomobject]@{ Path = $_.FullName; Version = $parsed }
                } |
                Sort-Object @{ Expression = { $null -ne $_.Version }; Descending = $true }, @{ Expression = { $_.Version }; Descending = $true } |
                ForEach-Object { Join-Path $_.Path 'tools/harness' })
        }
    }
    return ($candidates | Where-Object { Test-Path -LiteralPath $_ -PathType Container } | Select-Object -First 1)
}

function Get-LockLibraryPath {
    <#
    .SYNOPSIS
        Path of locks/agent-lock.ps1, or $null. The caller dot-sources it at its own script scope (functions
        defined by a dot-source inside a function would vanish with that function) after setting
        $env:SZA_PROJECT_ROOT, because a Build lock belongs to the process that takes it.
    #>
    $harness = Get-HarnessRoot
    if (-not $harness) { return $null }
    $library = Join-Path $harness 'locks/agent-lock.ps1'
    if (Test-Path -LiteralPath $library -PathType Leaf) { return $library }
    return $null
}

function Get-DeviceInfoSentinelVersion {
    <#
    .SYNOPSIS
        Reads deviceinfo.sentinel.versionName from gradle.properties at RepoRoot, or returns $null.
    #>
    param([Parameter(Mandatory)][string]$RepoRoot)
    $propsPath = Join-Path $RepoRoot 'gradle.properties'
    if (-not (Test-Path -LiteralPath $propsPath -PathType Leaf)) { return $null }
    foreach ($line in (Get-Content -LiteralPath $propsPath -Encoding utf8)) {
        if ($line -match '^\s*deviceinfo\.sentinel\.versionName\s*=\s*(\S+)') {
            return $Matches[1].Trim()
        }
    }
    return $null
}

function Invoke-ReleaseLedgerBuild {
    <#
    .SYNOPSIS
        Records a completed build in the repository release ledger (RELEASE-LEDGER 0.1) without ever failing the build.
    #>
    param(
        [Parameter(Mandatory)][string]$RepoRoot,
        [Parameter(Mandatory)][string]$Package,
        [Parameter(Mandatory)][ValidateSet('release', 'test', 'debug')][string]$Kind,
        [Parameter(Mandatory)][string]$Version,
        [string]$Flavor = 'default',
        [string]$Artifact = '',
        [string]$Note = '',
        [string]$HarnessScript = '',
        [switch]$DryRun
    )

    if ([string]::IsNullOrWhiteSpace($HarnessScript)) {
        $HarnessScript = Join-Path $RepoRoot 'scripts/harness.ps1'
    }

    $argList = @(
        'releases/release-ledger', 'build',
        '-RepoRoot', $RepoRoot,
        '-Package', $Package,
        '-Kind', $Kind,
        '-Version', $Version,
        '-Flavor', $Flavor
    )
    if (-not [string]::IsNullOrWhiteSpace($Artifact)) { $argList += @('-Artifact', $Artifact) }
    if (-not [string]::IsNullOrWhiteSpace($Note)) { $argList += @('-Note', $Note) }

    if ($DryRun) {
        Write-Host "release-ledger: dry run - would run: pwsh -NoProfile -File scripts/harness.ps1 $($argList -join ' ')" -ForegroundColor DarkCyan
        return
    }

    if (-not (Test-Path -LiteralPath $HarnessScript -PathType Leaf)) {
        Write-Host "release-ledger: warning - harness forwarder not found at '$HarnessScript'; build record skipped." -ForegroundColor Yellow
        $global:LASTEXITCODE = 0
        return
    }

    try {
        $output = & pwsh -NoProfile -File $HarnessScript @argList 2>&1
        $code = $LASTEXITCODE
        if ($code -ne 0) {
            $detail = (@($output) -join ' ').Trim()
            Write-Host "release-ledger: warning - build record exited $code ($detail); build status unchanged." -ForegroundColor Yellow
        }
        else {
            foreach ($line in @($output)) {
                if ("$line".Trim()) { Write-Host $line -ForegroundColor DarkGray }
            }
        }
    }
    catch {
        Write-Host "release-ledger: warning - failed to record build ($($_.Exception.Message)); build status unchanged." -ForegroundColor Yellow
    }
    finally {
        $global:LASTEXITCODE = 0
    }
}

function Get-GradleBuildLedgerEntries {
    <#
    .SYNOPSIS
        Maps completed Gradle task names and arguments to release-ledger build entries.
    #>
    param(
        [AllowEmptyCollection()][string[]]$TaskList = @(),
        [AllowEmptyCollection()][string[]]$ExtraArgs = @(),
        [Parameter(Mandatory)][string]$RepoRoot
    )

    $pinnedVersion = $null
    $isFilteredTest = $false
    foreach ($arg in @($ExtraArgs)) {
        if ("$arg" -match '^-Pdeviceinfo\.pin\.versionName=(.+)$') { $pinnedVersion = $Matches[1].Trim() }
        if ("$arg" -eq '--tests') { $isFilteredTest = $true }
    }
    $debugVersion = if ($pinnedVersion) { $pinnedVersion } else { Get-DeviceInfoSentinelVersion -RepoRoot $RepoRoot }
    if (-not $debugVersion) { $debugVersion = 'unknown' }

    $entries = [System.Collections.Generic.List[object]]::new()
    $seen = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
    $addEntry = {
        param([string]$Package, [string]$Flavor, [string]$Kind, [string]$Version, [string]$Artifact)
        $key = "$Package|$Flavor|$Kind"
        if ($seen.Add($key)) {
            $entries.Add([pscustomobject]@{ Package = $Package; Flavor = $Flavor; Kind = $Kind; Version = $Version; Artifact = $Artifact })
        }
    }

    foreach ($task in @($TaskList)) {
        switch -Regex ($task) {
            '^:phone:assembleStoreDebug$|^:phone:assembleDebug$|^assembleDebug$' {
                & $addEntry 'phone' 'store' 'debug' $debugVersion 'phone/build/outputs/apk/store/debug/phone-store-debug.apk'
            }
            '^:phone:assembleRestrictedDebug$|^:phone:assembleDebug$|^assembleDebug$' {
                & $addEntry 'phone' 'restricted' 'debug' $debugVersion 'phone/build/outputs/apk/restricted/debug/phone-restricted-debug.apk'
            }
            '^:wear:assembleDebug$|^assembleDebug$' {
                & $addEntry 'wear' 'default' 'debug' $debugVersion 'wear/build/outputs/apk/debug/wear-debug.apk'
            }
            '^:phone:testStoreDebugUnitTest$' {
                if (-not $isFilteredTest) { & $addEntry 'phone' 'store' 'test' $debugVersion '' }
            }
            '^:phone:testRestrictedDebugUnitTest$' {
                if (-not $isFilteredTest) { & $addEntry 'phone' 'restricted' 'test' $debugVersion '' }
            }
            '^:wear:testDebugUnitTest$' {
                if (-not $isFilteredTest) { & $addEntry 'wear' 'default' 'test' $debugVersion '' }
            }
            '^:phone:bundleRelease$|^bundleRelease$' {
                if ($pinnedVersion) { & $addEntry 'phone' 'store' 'release' $pinnedVersion 'phone/build/outputs/bundle/storeRelease/phone-store-release.aab' }
            }
            '^:wear:bundleRelease$|^bundleRelease$' {
                if ($pinnedVersion) { & $addEntry 'wear' 'default' 'release' $pinnedVersion 'wear/build/outputs/bundle/release/wear-release.aab' }
            }
            '^:phone:assembleRelease$|^assembleRelease$' {
                if ($pinnedVersion) { & $addEntry 'phone' 'store' 'release' $pinnedVersion 'phone/build/outputs/apk/store/release/phone-store-release.apk' }
            }
            '^:wear:assembleRelease$|^assembleRelease$' {
                if ($pinnedVersion) { & $addEntry 'wear' 'default' 'release' $pinnedVersion 'wear/build/outputs/apk/release/wear-release.apk' }
            }
        }
    }

    return $entries.ToArray()
}
