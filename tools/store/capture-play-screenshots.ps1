#requires -Version 7.0
<#
.SYNOPSIS
    Capture reproducible Google Play listing screenshots for DeviceInfo Phone (store) and Wear OS (DEVINF-0065).

.DESCRIPTION
    Drives Android emulators via adb in controlled demo state (no root required), verifies UI locale strings,
    screens every captured UI hierarchy for exposed identifiers and restricted flavor markers, normalizes PNGs to
    opaque 24-bit RGB, enforces Google Play dimensions/aspect/count bounds, restores emulator state in finally,
    and writes provenance into tools/store/captures/screenshots-manifest.json. Never uploads or starts a release.

.PARAMETER Surface
    Which surfaces to capture: all, phone, wear (default: all).

.PARAMETER ListingLocale
    Optional subset of listing locales (en-US, ru-RU, uk). Defaults to all recipe locales.

.PARAMETER Shot
    Optional subset of shot ids to run (e.g. 01-groups, 02-battery).

.PARAMETER PhoneSerial
    Explicit adb serial for phone target when capturing phone.

.PARAMETER WearSerial
    Explicit adb serial for wear target when capturing wear.

.PARAMETER PhoneVariant
    Phone store build variant: debug or release (default: debug).

.PARAMETER WearVariant
    Wear build variant: debug or release (default: debug).

.PARAMETER PhoneApk
    Explicit path to phone store APK (overrides PhoneVariant default path).

.PARAMETER WearApk
    Explicit path to wear APK (overrides WearVariant default path).

.PARAMETER ProductVersion
    Override/assert product version string (refuses sentinel 2.61.1100.000).

.PARAMETER NoInstall
    Reuse the currently installed package on each device instead of running adb install -r.

.PARAMETER DryRun
    Offline check: validate recipe, resolve locators and strings across en/ru/uk, compute input hashes, print plan.

.PARAMETER Root
    Repository root (defaults to two levels above this script).

.NOTES
    Exit codes: 0 success / dry-run pass; 1 capture, Play rule, or PII check failed; 2 bad arguments / setup missing.
#>
[CmdletBinding(PositionalBinding = $false)]
param(
    [ValidateSet('all', 'phone', 'wear')]
    [string[]] $Surface = @('all'),
    [ValidateSet('en-US', 'ru-RU', 'uk')]
    [string[]] $ListingLocale = @(),
    [string[]] $Shot = @(),
    [string] $PhoneSerial,
    [string] $WearSerial,
    [ValidateSet('debug', 'release')]
    [string] $PhoneVariant = 'debug',
    [ValidateSet('debug', 'release')]
    [string] $WearVariant = 'debug',
    [string] $PhoneApk,
    [string] $WearApk,
    [string] $ProductVersion,
    [switch] $NoInstall,
    [switch] $DryRun,
    [string] $Root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
)

$ErrorActionPreference = 'Stop'

. (Join-Path $PSScriptRoot '_play-capture.ps1')

function Invoke-Adb {
    param(
        [Parameter(Mandatory)][string] $Serial,
        [Parameter(Mandatory)][string[]] $AdbArgs,
        [switch] $Binary
    )
    $fullArgs = @('-s', $Serial) + $AdbArgs
    if ($Binary) {
        $psi = [System.Diagnostics.ProcessStartInfo]::new('adb')
        foreach ($arg in $fullArgs) { [void]$psi.ArgumentList.Add($arg) }
        $psi.RedirectStandardOutput = $true
        $psi.RedirectStandardError = $true
        $psi.UseShellExecute = $false
        $proc = [System.Diagnostics.Process]::Start($psi)
        $ms = [System.IO.MemoryStream]::new()
        try {
            $proc.StandardOutput.BaseStream.CopyTo($ms)
            $stderr = $proc.StandardError.ReadToEnd()
            $proc.WaitForExit()
            if ($proc.ExitCode -ne 0) {
                throw "adb $($fullArgs -join ' ') failed ($($proc.ExitCode)): $stderr"
            }
            return ,$ms.ToArray()
        } finally {
            $ms.Dispose()
            $proc.Dispose()
        }
    }
    $out = & adb @fullArgs 2>&1
    if ($LASTEXITCODE -ne 0) {
        throw "adb $($fullArgs -join ' ') failed ($LASTEXITCODE): $($out -join "`n")"
    }
    return ($out -join "`n")
}

function Get-NodeBoundsCenter {
    param([Parameter(Mandatory)][int[]] $Bounds)
    if ($Bounds.Count -lt 4) {
        throw "Unparseable node bounds array (length $($Bounds.Count))"
    }
    $x1 = [int]$Bounds[0]; $y1 = [int]$Bounds[1]
    $x2 = [int]$Bounds[2]; $y2 = [int]$Bounds[3]
    [pscustomobject]@{
        X1 = $x1; Y1 = $y1; X2 = $x2; Y2 = $y2
        CenterX = [int](($x1 + $x2) / 2)
        CenterY = [int](($y1 + $y2) / 2)
    }
}

function Get-DeviceUiDump {
    param([Parameter(Mandatory)][string] $Serial)
    $remotePath = '/sdcard/Download/devinf_play_uidump.xml'
    $null = Invoke-Adb -Serial $Serial -AdbArgs @('shell', 'uiautomator', 'dump', $remotePath)
    $xmlText = Invoke-Adb -Serial $Serial -AdbArgs @('shell', 'cat', $remotePath)
    $null = Invoke-Adb -Serial $Serial -AdbArgs @('shell', 'rm', '-f', $remotePath)
    $parsedNodes = ConvertFrom-UiDump -Xml $xmlText
    [pscustomobject]@{
        Xml   = $xmlText
        Nodes = $parsedNodes
    }
}

function Get-DeviceScreenDimensions {
    param([Parameter(Mandatory)][string] $Serial)
    $raw = Invoke-Adb -Serial $Serial -AdbArgs @('shell', 'wm', 'size')
    $match = [regex]::Matches($raw, '(\d+)x(\d+)')
    if ($match.Count -eq 0) {
        throw "Unable to determine device screen dimensions from wm size output: $raw"
    }
    $last = $match[$match.Count - 1]
    [pscustomobject]@{
        Raw      = $raw
        HasOverride = ($raw -match 'Override size:')
        Override = if ($raw -match 'Override size:\s*(\d+x\d+)') { $Matches[1] } else { $null }
        Width    = [int]$last.Groups[1].Value
        Height   = [int]$last.Groups[2].Value
    }
}

function Get-DeviceMetadata {
    param(
        [Parameter(Mandatory)][string] $Serial,
        [Parameter(Mandatory)][string] $PackageId
    )
    $model = (Invoke-Adb -Serial $Serial -AdbArgs @('shell', 'getprop', 'ro.product.model')).Trim()
    $avd = (Invoke-Adb -Serial $Serial -AdbArgs @('shell', 'getprop', 'ro.boot.qemu.avd_name')).Trim()
    $api = [int](Invoke-Adb -Serial $Serial -AdbArgs @('shell', 'getprop', 'ro.build.version.sdk')).Trim()
    $pkgDump = Invoke-Adb -Serial $Serial -AdbArgs @('shell', 'dumpsys', 'package', $PackageId)

    $verName = $null
    $verCode = $null
    if ($pkgDump -match 'versionCode=(\d+)') { $verCode = [long]$Matches[1] }
    if ($pkgDump -match 'versionName=([^\s\r\n]+)') { $verName = $Matches[1].Trim() }

    [pscustomobject]@{
        Device      = if ($avd) { $avd } elseif ($model) { $model } else { $Serial }
        DeviceApi   = $api
        VersionName = $verName
        VersionCode = $verCode
    }
}

function Set-PhoneSysUiDemo {
    param(
        [Parameter(Mandatory)][string] $Serial,
        [Parameter(Mandatory)][hashtable] $Config
    )
    $null = Invoke-Adb -Serial $Serial -AdbArgs @('shell', 'settings', 'put', 'global', 'sysui_demo_allowed', '1')
    $null = Invoke-Adb -Serial $Serial -AdbArgs @('shell', 'am', 'broadcast', '-a', 'com.android.systemui.demo', '-e', 'command', 'enter')
    $null = Invoke-Adb -Serial $Serial -AdbArgs @('shell', 'am', 'broadcast', '-a', 'com.android.systemui.demo', '-e', 'command', 'clock', '-e', 'hhmm', ([string]$Config.hhmm))
    $plugged = if ([bool]$Config.batteryPlugged) { 'true' } else { 'false' }
    $null = Invoke-Adb -Serial $Serial -AdbArgs @('shell', 'am', 'broadcast', '-a', 'com.android.systemui.demo', '-e', 'command', 'battery', '-e', 'level', ([string]$Config.batteryLevel), '-e', 'plugged', $plugged)
    $null = Invoke-Adb -Serial $Serial -AdbArgs @('shell', 'am', 'broadcast', '-a', 'com.android.systemui.demo', '-e', 'command', 'network', '-e', 'wifi', 'show', '-e', 'level', ([string]$Config.wifiLevel), '-e', 'mobile', 'hide')
    $null = Invoke-Adb -Serial $Serial -AdbArgs @('shell', 'am', 'broadcast', '-a', 'com.android.systemui.demo', '-e', 'command', 'notifications', '-e', 'visible', 'false')
}

function Clear-PhoneSysUiDemo {
    param([Parameter(Mandatory)][string] $Serial)
    & adb -s $Serial shell am broadcast -a com.android.systemui.demo -e command exit *> $null
}

function Invoke-ShotStep {
    param(
        [Parameter(Mandatory)][string] $Serial,
        [Parameter(Mandatory)][string] $Root,
        [Parameter(Mandatory)][string] $DefaultModule,
        [Parameter(Mandatory)][string] $AppLocale,
        [Parameter(Mandatory)][hashtable] $Step,
        [Parameter(Mandatory)][int] $Width,
        [Parameter(Mandatory)][int] $Height
    )
    $action = [string]$Step.action
    $loc = $Step.locator
    $mod = [string](Get-MapValue $loc 'module' $DefaultModule)
    $resolved = Resolve-Locator -Root $Root -Module $mod -Locale $AppLocale -Locator $loc

    switch ($action) {
        'scrollToTextRef' {
            $maxSwipes = [int](Get-MapValue $Step 'maxSwipes' 3)
            for ($attempt = 0; $attempt -le $maxSwipes; $attempt++) {
                $dump = Get-DeviceUiDump -Serial $Serial
                $hit = Find-UiNode -Nodes $dump.Nodes -Resolved $resolved -ScreenWidth $Width -ScreenHeight $Height
                if ($null -ne $hit) { return }
                if ($attempt -eq $maxSwipes) {
                    throw "scrollToTextRef failed to find locator '$(Get-MapValue $loc 'value' '')' ($($resolved.Texts -join ', ')) after $maxSwipes swipe(s)."
                }
                $sx = [int]($Width * 0.5)
                $sy1 = [int]($Height * 0.72)
                $sy2 = [int]($Height * 0.28)
                $null = Invoke-Adb -Serial $Serial -AdbArgs @('shell', 'input', 'swipe', "$sx", "$sy1", "$sx", "$sy2", '320')
                Start-Sleep -Milliseconds 350
            }
        }
        'tapTextRef' {
            $dump = Get-DeviceUiDump -Serial $Serial
            $hit = Find-UiNode -Nodes $dump.Nodes -Resolved $resolved -ScreenWidth $Width -ScreenHeight $Height
            if ($null -eq $hit) {
                throw "tapTextRef could not find node for '$(Get-MapValue $loc 'value' '')' ($($resolved.Texts -join ', '))."
            }
            $pt = Get-NodeBoundsCenter -Bounds ([int[]]$hit.Bounds)
            $null = Invoke-Adb -Serial $Serial -AdbArgs @('shell', 'input', 'tap', "$($pt.CenterX)", "$($pt.CenterY)")
            $waitMs = Get-MapValue $Step 'waitMs' $null
            if ($waitMs) { Start-Sleep -Milliseconds ([int]$waitMs) }
        }
        'scrollHeaderUp' {
            $dump = Get-DeviceUiDump -Serial $Serial
            $hit = Find-UiNode -Nodes $dump.Nodes -Resolved $resolved -ScreenWidth $Width -ScreenHeight $Height
            if ($null -eq $hit) { return }
            $pt = Get-NodeBoundsCenter -Bounds ([int[]]$hit.Bounds)
            $topThreshold = [int]($Height * 0.24)
            if ($pt.Y1 -gt $topThreshold) {
                $sx = [int]($Width * 0.5)
                $fromY = [Math]::Min([int]($Height * 0.82), $pt.CenterY)
                # The drag ends just under the toolbar and the search field and is slow: a quick one flings the list and
                # carries the header off the screen.
                $toY = [int]($Height * 0.24)
                if ($fromY -gt ($toY + 40)) {
                    $null = Invoke-Adb -Serial $Serial -AdbArgs @('shell', 'input', 'swipe', "$sx", "$fromY", "$sx", "$toY", '1500')
                    $waitMs = Get-MapValue $Step 'waitMs' $null
                    if ($waitMs) { Start-Sleep -Milliseconds ([int]$waitMs) }
                }
            }
        }
        default {
            throw "Unsupported recipe step action '$action'."
        }
    }
}

try {
    $recipe = Read-PlayRecipe -Root $Root
    $targetSurfaces = if ($Surface -contains 'all') { @($recipe.surfaces.Keys | Sort-Object) } else { @($Surface | Select-Object -Unique) }
    $targetLocales = if ($ListingLocale.Count -gt 0) {
        @($recipe.locales | Where-Object { $ListingLocale -contains $_.listingLocale })
    } else {
        @($recipe.locales)
    }
    if ($targetLocales.Count -eq 0) { throw 'No recipe locales matched filter.' }

    if ($DryRun) {
        $stamp = Get-GradleStampProperties -Root $Root
        $versionNote = if ($ProductVersion) {
            if (Test-PlaySentinelVersion -Recipe $recipe -Version $ProductVersion) {
                throw "ProductVersion '$ProductVersion' is a sentinel version and cannot be used for Play captures."
            }
            $ProductVersion
        } elseif ($stamp -and $stamp.VersionName) {
            "$($stamp.VersionName) (gradle baseline; release capture requires pinned non-sentinel -ProductVersion or stamped build)"
        } else {
            'unpinned'
        }

        $plannedShots = 0
        foreach ($loc in $targetLocales) {
            $appLoc = [string]$loc.appLocale
            $inHash = Get-PlayRecipeInputHash -Root $Root -Recipe $recipe -AppLocale $appLoc
            Write-Host "Locale $($loc.listingLocale) -> app=$appLoc | inputsHash=$($inHash.Hash.Substring(0, 12)) ($($inHash.Count) files)"

            foreach ($surfaceName in $targetSurfaces) {
                $surf = $recipe.surfaces[$surfaceName]
                Assert-PlayNonRestrictedFlavor -SurfaceName $surfaceName -Surface $surf -Flavor ([string]$surf.flavor)
                $shotsToRun = @($surf.shots | Where-Object { $Shot.Count -eq 0 -or $Shot -contains $_.id })
                foreach ($s in $shotsToRun) {
                    foreach ($st in @(Get-MapValue $s 'steps' @())) {
                        $mod = [string](Get-MapValue $st.locator 'module' ([string]$surf.module))
                        $null = Resolve-Locator -Root $Root -Module $mod -Locale $appLoc -Locator $st.locator
                    }
                    foreach ($lp in @(Get-MapValue $s 'languageProof' @())) {
                        $null = Resolve-StringRef -Root $Root -Module ([string]$lp.module) -Locale $appLoc -Key ([string]$lp.ref)
                    }
                    $plannedShots++
                }
                Write-Host ("  {0} ({1}): {2} shot(s) | rules: count={3}..{4}, size={5}..{6}px, maxAspect={7}, format={8}" -f `
                    $surfaceName, $surf.flavor, $shotsToRun.Count, `
                    $surf.playRules.minCountPerLocale, $surf.playRules.maxCountPerLocale, `
                    $surf.playRules.minSidePx, $surf.playRules.maxSidePx, `
                    $surf.playRules.maxAspectRatio, $surf.playRules.expectedPixelFormat)
            }
        }
        Write-Host "DryRun OK: $plannedShots planned shot(s), version=$versionNote, manifest=$($recipe.output.manifestRelative)"
        exit 0
    }

    if ($targetSurfaces -contains 'phone' -and -not $PhoneSerial) {
        throw 'Live phone capture requires explicit -PhoneSerial <adb-serial> (to prevent hitting leased or unintended devices).'
    }
    if ($targetSurfaces -contains 'wear' -and -not $WearSerial) {
        throw 'Live wear capture requires explicit -WearSerial <adb-serial> (to prevent hitting leased or unintended devices).'
    }

    if ($ProductVersion -and (Test-PlaySentinelVersion -Recipe $recipe -Version $ProductVersion)) {
        throw "Refused sentinel -ProductVersion '$ProductVersion'. Build or specify a pinned non-sentinel release version."
    }

    $capturesRoot = Join-Path $Root ($recipe.output.capturesRootRelative -replace '/', [System.IO.Path]::DirectorySeparatorChar)
    $manifestPath = Join-Path $Root ($recipe.output.manifestRelative -replace '/', [System.IO.Path]::DirectorySeparatorChar)

    $existingByKey = @{}
    if (Test-Path -LiteralPath $manifestPath -PathType Leaf) {
        $prev = Read-HelpJson $manifestPath
        foreach ($row in @($prev.screenshots)) {
            $existingByKey["$($row.surface)|$($row.listingLocale)|$($row.id)"] = $row
        }
    }

    $packageId = [string]$recipe.packageId
    foreach ($surfaceName in $targetSurfaces) {
        $surf = $recipe.surfaces[$surfaceName]
        $serial = if ($surfaceName -eq 'phone') { $PhoneSerial } else { $WearSerial }
        $variant = if ($surfaceName -eq 'phone') { $PhoneVariant } else { $WearVariant }
        $apkOverride = if ($surfaceName -eq 'phone') { $PhoneApk } else { $WearApk }
        $apkRel = if ($apkOverride) { $apkOverride } else { [string]$surf.apkRelative[$variant] }
        $apkFull = if ([System.IO.Path]::IsPathRooted($apkRel)) { $apkRel } else { Join-Path $Root ($apkRel -replace '/', [System.IO.Path]::DirectorySeparatorChar) }
        $installPackageId = if ($variant -eq 'debug') { "$packageId.debug" } else { $packageId }
        $launchComponent = ([string]$surf.launchComponent) -replace ('^' + [regex]::Escape($packageId) + '/'), "$installPackageId/"

        Assert-PlayNonRestrictedFlavor -SurfaceName $surfaceName -Surface $surf -Flavor ([string]$surf.flavor) -ApkPath $apkRel
        if (-not $NoInstall) {
            if (-not (Test-Path -LiteralPath $apkFull -PathType Leaf)) {
                throw "APK not found at $apkRel. Build the $surfaceName '$($surf.flavor)' $variant APK before running capture."
            }
            Write-Host "Installing $apkRel onto $serial..."
            $null = Invoke-Adb -Serial $serial -AdbArgs @('install', '-r', '-d', $apkFull)
        }

        $meta = Get-DeviceMetadata -Serial $serial -PackageId $installPackageId
        if (-not $ProductVersion -and [string]::IsNullOrWhiteSpace($meta.VersionName)) {
            throw "Installed $surfaceName package '$installPackageId' on $serial reported no versionName (install the build or omit -NoInstall)."
        }
        $version = if ($ProductVersion) { $ProductVersion } else { $meta.VersionName -replace '-DEBUG$', '' }
        if (Test-PlaySentinelVersion -Recipe $recipe -Version $version -VersionCode $meta.VersionCode) {
            throw "Installed $surfaceName build carries sentinel version '$($meta.VersionName)' ($($meta.VersionCode)). Pass pinned build or non-sentinel version."
        }

        $origDisplay = Get-DeviceScreenDimensions -Serial $serial
        $displaySizeCfg = Get-MapValue $surf 'displaySize' $null
        $sysuiCfg = Get-MapValue $surf 'sysuiDemo' $null
        $batteryCfg = Get-MapValue $surf 'demoBattery' $null
        try {
            if ($displaySizeCfg -and ($origDisplay.Override -ne [string]$displaySizeCfg)) {
                $null = Invoke-Adb -Serial $serial -AdbArgs @('shell', 'wm', 'size', ([string]$displaySizeCfg))
                Start-Sleep -Milliseconds 400
            }
            $activeDisplay = Get-DeviceScreenDimensions -Serial $serial

            if ($surf.theme -eq 'light') {
                $null = Invoke-Adb -Serial $serial -AdbArgs @('shell', 'cmd', 'uimode', 'night', 'no')
            } elseif ($surf.theme -eq 'dark') {
                $null = Invoke-Adb -Serial $serial -AdbArgs @('shell', 'cmd', 'uimode', 'night', 'yes')
            }
            if ($sysuiCfg) {
                Set-PhoneSysUiDemo -Serial $serial -Config $sysuiCfg
            }
            if ($batteryCfg) {
                if ($batteryCfg.ContainsKey('ac')) { $null = Invoke-Adb -Serial $serial -AdbArgs @('shell', 'dumpsys', 'battery', 'set', 'ac', ([string]$batteryCfg.ac)) }
                if ($batteryCfg.ContainsKey('level')) { $null = Invoke-Adb -Serial $serial -AdbArgs @('shell', 'dumpsys', 'battery', 'set', 'level', ([string]$batteryCfg.level)) }
                if ($batteryCfg.ContainsKey('status')) { $null = Invoke-Adb -Serial $serial -AdbArgs @('shell', 'dumpsys', 'battery', 'set', 'status', ([string]$batteryCfg.status)) }
            }

            foreach ($loc in $targetLocales) {
                $listingLoc = [string]$loc.listingLocale
                $appLoc = [string]$loc.appLocale
                $inHash = Get-PlayRecipeInputHash -Root $Root -Recipe $recipe -AppLocale $appLoc
                $outDir = Join-Path $capturesRoot (Join-Path $surfaceName $listingLoc)
                New-Item -ItemType Directory -Path $outDir -Force | Out-Null

                $shotsToRun = @($surf.shots | Where-Object { $Shot.Count -eq 0 -or $Shot -contains $_.id })
                foreach ($shotSpec in $shotsToRun) {
                    if ([bool](Get-MapValue $shotSpec 'relaunchClean' $false)) {
                        $null = Invoke-Adb -Serial $serial -AdbArgs @('shell', 'am', 'force-stop', $installPackageId)
                        $null = Invoke-Adb -Serial $serial -AdbArgs @('shell', 'pm', 'clear', $installPackageId)
                        & adb -s $serial shell pm grant $installPackageId android.permission.POST_NOTIFICATIONS *> $null
                        $null = Invoke-Adb -Serial $serial -AdbArgs @('shell', 'cmd', 'locale', 'set-app-locales', $installPackageId, '--locales', $appLoc)
                        $null = Invoke-Adb -Serial $serial -AdbArgs @('shell', 'am', 'start', '-W', '-n', $launchComponent)
                        Start-Sleep -Milliseconds ([int](Get-MapValue $shotSpec 'settleMs' 900))
                    }

                    foreach ($step in @(Get-MapValue $shotSpec 'steps' @())) {
                        Invoke-ShotStep -Serial $serial -Root $Root -DefaultModule ([string]$surf.module) `
                            -AppLocale $appLoc -Step $step -Width $activeDisplay.Width -Height $activeDisplay.Height
                    }

                    $dump = Get-DeviceUiDump -Serial $serial
                    Assert-PlayNonRestrictedFlavor -SurfaceName $surfaceName -Surface $surf -Nodes $dump.Nodes

                    foreach ($lp in @(Get-MapValue $shotSpec 'languageProof' @())) {
                        $proofLocator = @{ by = 'textRef'; value = [string]$lp.ref }
                        $resolvedProof = Resolve-Locator -Root $Root -Module ([string]$lp.module) -Locale $appLoc -Locator $proofLocator
                        $matchedProof = Find-UiNode -Nodes $dump.Nodes -Resolved $resolvedProof -ScreenWidth $activeDisplay.Width -ScreenHeight $activeDisplay.Height
                        # A report row draws its label with a trailing colon in its own view.
                        $labelShown = @($dump.Nodes | Where-Object { ($_.Text.Trim() -replace '\s*:$', '') -cin @($resolvedProof.Texts) }).Count -gt 0
                        if ($null -eq $matchedProof -and -not $labelShown -and -not (Test-UiDumpShowsText -Nodes $dump.Nodes -Texts $resolvedProof.Texts)) {
                            throw "$surfaceName/$listingLoc/$($shotSpec.id): expected locale string '$($lp.ref)' ($($resolvedProof.Texts -join ', ')) not visible in UI dump."
                        }
                    }

                    $secResult = Test-PlayUiDumpSecurity -Nodes $dump.Nodes -Recipe $recipe
                    if (-not $secResult.Passed) {
                        throw "$surfaceName/$listingLoc/$($shotSpec.id): exposed identifier / security failure: $($secResult.Findings -join '; ')"
                    }

                    $rawPng = Invoke-Adb -Serial $serial -AdbArgs @('exec-out', 'screencap', '-p') -Binary
                    $rgb24Png = ConvertTo-Rgb24PngBytes -PngBytes $rawPng
                    $pngInfo = Get-PngInfo -Bytes $rgb24Png

                    # No violation returns nothing, so the result is wrapped before its Count is read.
                    $ruleViolations = @(Test-PlayRules -SurfaceName $surfaceName -Surface $surf `
                        -Width $pngInfo.Width -Height $pngInfo.Height `
                        -BytesLength $pngInfo.Bytes -PixelFormat $pngInfo.PixelFormat -HasAlpha $pngInfo.HasAlpha)
                    if ($ruleViolations.Count -gt 0) {
                        throw "$surfaceName/$listingLoc/$($shotSpec.id): Play rules failed: $($ruleViolations -join '; ')"
                    }

                    $relOut = "$($recipe.output.capturesRootRelative)/$surfaceName/$listingLoc/$($shotSpec.fileName)".Replace('\', '/')
                    $absOut = Join-Path $outDir ([string]$shotSpec.fileName)
                    [System.IO.File]::WriteAllBytes($absOut, $rgb24Png)
                    $sha = Get-BytesSha256 -Bytes $rgb24Png

                    $entryKey = "$surfaceName|$listingLoc|$($shotSpec.id)"
                    $existingByKey[$entryKey] = [ordered]@{
                        surface       = $surfaceName
                        listingLocale = $listingLoc
                        appLocale     = $appLoc
                        id            = [string]$shotSpec.id
                        title         = [string]$shotSpec.title
                        sectionKey    = [string]$shotSpec.sectionKey
                        file          = $relOut
                        theme         = [string]$surf.theme
                        flavor        = [string]$surf.flavor
                        version       = [string]$version
                        versionCode   = [long]($meta.VersionCode ?? 0)
                        device        = [string]$meta.Device
                        deviceApi     = [int]$meta.DeviceApi
                        width         = $pngInfo.Width
                        height        = $pngInfo.Height
                        pixelFormat   = $pngInfo.PixelFormat
                        bytes         = $pngInfo.Bytes
                        sha256        = $sha
                        origin        = if ($NoInstall) { "$surfaceName-$($surf.flavor)-installed ($($meta.Device))" } else { "$apkRel ($($meta.Device))" }
                        capturedOn    = (Get-Date -Format 'yyyy-MM-dd')
                        inputsHash    = $inHash.Hash
                        piiCheck      = [ordered]@{
                            status          = $secResult.Status
                            checkedNodes    = $secResult.CheckedNodes
                            patternsChecked = $secResult.PatternsChecked
                        }
                    }
                    Write-Host "Captured $relOut ($($pngInfo.Width)x$($pngInfo.Height), $($pngInfo.PixelFormat), $($pngInfo.Bytes) B, sha256=$($sha.Substring(0, 12)))"
                }
            }
        }
        finally {
            Write-Host "Restoring demo overrides on $serial..."
            & adb -s $serial shell cmd locale set-app-locales $installPackageId --locales '' *> $null
            if ($batteryCfg) { & adb -s $serial shell dumpsys battery reset *> $null }
            if ($sysuiCfg) { Clear-PhoneSysUiDemo -Serial $serial }
            & adb -s $serial shell cmd uimode night auto *> $null
            if ($displaySizeCfg) {
                if ($origDisplay.Override) {
                    & adb -s $serial shell wm size $origDisplay.Override *> $null
                } else {
                    & adb -s $serial shell wm size reset *> $null
                }
            }
        }
    }

    $sortedEntries = @($existingByKey.Keys | Sort-Object | ForEach-Object { $existingByKey[$_] })
    $manifestObj = [ordered]@{
        schemaVersion = 1
        packageId     = $packageId
        generatedOn   = (Get-Date -Format 'o')
        screenshots   = $sortedEntries
    }
    $manifestDir = Split-Path -Parent $manifestPath
    if (-not (Test-Path -LiteralPath $manifestDir)) {
        New-Item -ItemType Directory -Path $manifestDir -Force | Out-Null
    }
    $json = $manifestObj | ConvertTo-Json -Depth 8
    [System.IO.File]::WriteAllText($manifestPath, ($json -replace "`r`n", "`n") + "`n", [System.Text.UTF8Encoding]::new($false))
    Write-Host "Wrote $($sortedEntries.Count) screenshot record(s) to $($recipe.output.manifestRelative)."
    exit 0
}
catch {
    Write-Error "capture-play-screenshots: $($_.Exception.Message)" -ErrorAction Continue
    exit 1
}
