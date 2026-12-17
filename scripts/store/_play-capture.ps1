#requires -Version 7.0
<#
.SYNOPSIS
    Shared helper for Play listing screenshot capture and static validation (DEVINF-0065).

.DESCRIPTION
    Reuses XML dump parsing, string/locator lookup, SHA-256 hashing, and PNG size reading from
    scripts/help/_help.ps1 and scripts/help/_capture.ps1. Adds parameterized recipe input hashing,
    24-bit RGB PNG conversion, PNG color/alpha inspection, Play Console screenshot rule validation,
    and UI-dump exposed-identifier screening.
#>

$script:RepoHelpDir = (Resolve-Path (Join-Path $PSScriptRoot '..\help')).Path
. (Join-Path $script:RepoHelpDir '_help.ps1')
. (Join-Path $script:RepoHelpDir '_capture.ps1')
. (Join-Path $script:RepoHelpDir '_carry-forward.ps1')
Set-StrictMode -Version Latest

$script:PlayRecipesRelative = 'scripts/store/play-capture-recipes.json'

function Get-MapValue {
    param(
        [hashtable] $Map,
        [Parameter(Mandatory)][string] $Key,
        $Default = $null
    )
    if ($null -ne $Map -and $Map.ContainsKey($Key)) { return $Map[$Key] }
    $Default
}

function Ensure-SystemDrawing {
    if (-not ('System.Drawing.Bitmap' -as [type])) {
        Add-Type -AssemblyName System.Drawing
    }
}

function Get-PlayRecipePath {
    param([Parameter(Mandatory)][string] $Root)
    Join-Path $Root $script:PlayRecipesRelative
}

function Read-PlayRecipe {
    param([Parameter(Mandatory)][string] $Root)
    $path = Get-PlayRecipePath -Root $Root
    if (-not (Test-Path -LiteralPath $path -PathType Leaf)) {
        throw "Required recipe file is missing: $($script:PlayRecipesRelative)"
    }
    Read-HelpJson $path
}

function Get-GradleStampProperties {
    <#
    .SYNOPSIS
        Read versionName and versionCode baseline from gradle.properties.
    #>
    param([Parameter(Mandatory)][string] $Root)
    $path = Join-Path $Root 'gradle.properties'
    if (-not (Test-Path -LiteralPath $path -PathType Leaf)) {
        return $null
    }
    $props = @{}
    foreach ($line in (Get-Content -LiteralPath $path -Encoding UTF8)) {
        $trimmed = $line.Trim()
        if (-not $trimmed -or $trimmed.StartsWith('#')) { continue }
        $idx = $trimmed.IndexOf('=')
        if ($idx -lt 1) { continue }
        $props[$trimmed.Substring(0, $idx).Trim()] = $trimmed.Substring($idx + 1).Trim()
    }
    [pscustomobject]@{
        VersionName      = $props['deviceinfo.pin.versionName'] ?? $props['deviceinfo.sentinel.versionName'] ?? $props['VERSION_NAME'] ?? $props['versionName']
        PhoneVersionCode = $props['deviceinfo.sentinel.versionCode.phone'] ?? $props['VERSION_CODE'] ?? $props['versionCode']
        Properties       = $props
    }
}

function Test-PlaySentinelVersion {
    <#
    .SYNOPSIS
        True when a version name or code matches a repository sentinel build stamp or is empty.
    #>
    param(
        [Parameter(Mandatory)][hashtable] $Recipe,
        [string] $Version,
        [Nullable[long]] $VersionCode = $null
    )
    if ([string]::IsNullOrWhiteSpace($Version)) { return $true }
    $normalizedVersion = $Version.Trim() -replace '-DEBUG$', ''
    $sentinels = @((Get-MapValue $Recipe 'sentinelVersions' @()) | ForEach-Object { [string]$_ })
    if ($sentinels -contains $normalizedVersion) { return $true }
    $sentinelCodes = Get-MapValue $Recipe 'sentinelVersionCodes' $null
    if ($null -ne $VersionCode -and $sentinelCodes) {
        $codes = @($sentinelCodes | ForEach-Object { [long]$_ })
        if ($codes -contains [long]$VersionCode) { return $true }
    }
    $false
}

function Assert-PlayNonRestrictedFlavor {
    <#
    .SYNOPSIS
        Refuse non-store phone flavors or forbidden flavor markers in APKs, flavor names, or UI dumps.
    #>
    param(
        [Parameter(Mandatory)][string] $SurfaceName,
        [Parameter(Mandatory)][hashtable] $Surface,
        [string] $Flavor,
        [string] $ApkPath,
        [object[]] $Nodes = @()
    )
    $expectedFlavor = [string](Get-MapValue $Surface 'flavor' '')
    if ($Flavor -and $expectedFlavor -and $Flavor -ne $expectedFlavor) {
        throw "Surface '$SurfaceName' requires flavor '$expectedFlavor', got '$Flavor'."
    }
    $forbidden = @((Get-MapValue $Surface 'forbiddenFlavors' @()) | ForEach-Object { [string]$_ })
    foreach ($f in $forbidden) {
        if ($Flavor -and $Flavor.Equals($f, [System.StringComparison]::OrdinalIgnoreCase)) {
            throw "Forbidden flavor '$f' detected on surface '$SurfaceName'."
        }
        if ($ApkPath -and ($ApkPath -match ("(?i)(?:^|[\\/._-])" + [regex]::Escape($f) + "(?:$|[\\/._-])"))) {
            throw "APK path '$ApkPath' appears to be forbidden flavor '$f'."
        }
    }
    if ($SurfaceName -eq 'phone' -and $ApkPath -and ($ApkPath -notmatch '(?i)store') -and ($ApkPath -match '(?i)restricted')) {
        throw "Phone APK path '$ApkPath' must belong to the 'store' flavor."
    }
    foreach ($node in $Nodes) {
        $combined = "$($node.Text) $($node.ContentDesc)".Trim()
        if ($combined -match '(?i)\bExtended\s+diagnostics\b') {
            throw "UI dump contains restricted marker text '$combined' on surface '$SurfaceName'."
        }
    }
}

function Resolve-PlayIncludeGlob {
    param(
        [Parameter(Mandatory)][string] $Root,
        [Parameter(Mandatory)][string] $Pattern
    )
    $fullPattern = Join-Path $Root ($Pattern -replace '/', [System.IO.Path]::DirectorySeparatorChar)
    $parentDir = Split-Path -Parent $fullPattern
    $leafGlob = Split-Path -Leaf $fullPattern
    if (-not (Test-Path -LiteralPath $parentDir -PathType Container)) {
        return @()
    }
    @(Get-FileDoList -Path $parentDir -Name $leafGlob -Depth 1 | Sort-Object FullName)
}

function Get-PlayRecipeInputHash {
    <#
    .SYNOPSIS
        Compute a sorted SHA-256 fingerprint of all source, layout, string, and recipe inputs for one app locale.
    #>
    param(
        [Parameter(Mandatory)][string] $Root,
        [Parameter(Mandatory)][hashtable] $Recipe,
        [Parameter(Mandatory)][string] $AppLocale
    )
    $normRoot = (Resolve-Path -LiteralPath $Root).Path.TrimEnd('\', '/')
    $byRel = @{}

    foreach ($rootEntry in @($Recipe.inputs.roots)) {
        $full = Join-Path $normRoot ($rootEntry -replace '/', [System.IO.Path]::DirectorySeparatorChar)
        if (-not (Test-Path -LiteralPath $full)) { continue }
        $item = Get-Item -LiteralPath $full
        if ($item.PSIsContainer) {
            foreach ($f in @(Get-FileDoList -Path $full)) {
                $rel = $f.FullName.Substring($normRoot.Length + 1).Replace('\', '/')
                $byRel[$rel] = $f.FullName
            }
        } else {
            $rel = $item.FullName.Substring($normRoot.Length + 1).Replace('\', '/')
            $byRel[$rel] = $item.FullName
        }
    }

    foreach ($incPattern in @($Recipe.inputs.include)) {
        $resolvedPattern = ([string]$incPattern).Replace('{locale}', $AppLocale)
        foreach ($f in (Resolve-PlayIncludeGlob -Root $normRoot -Pattern $resolvedPattern)) {
            $rel = $f.FullName.Substring($normRoot.Length + 1).Replace('\', '/')
            $byRel[$rel] = $f.FullName
        }
    }

    $sortedRels = @($byRel.Keys | Sort-Object)
    if ($sortedRels.Count -eq 0) {
        throw "No recipe input files matched for locale '$AppLocale' under $normRoot."
    }

    $batchHashMap = [hashtable]::new([System.StringComparer]::OrdinalIgnoreCase)
    $dirGroups = [hashtable]::new([System.StringComparer]::OrdinalIgnoreCase)
    foreach ($rel in $sortedRels) {
        $full = [IO.Path]::GetFullPath($byRel[$rel])
        $parts = @($rel -split '/')
        $batchDir = if ($parts.Count -ge 3) { [IO.Path]::GetFullPath((Join-Path $normRoot "$($parts[0])/$($parts[1])")) }
                    else { Split-Path -Parent $full }
        if (-not $dirGroups.ContainsKey($batchDir)) { $dirGroups[$batchDir] = [System.Collections.Generic.List[string]]::new() }
        $dirGroups[$batchDir].Add($full)
    }
    foreach ($batchDir in $dirGroups.Keys) {
        if ($dirGroups[$batchDir].Count -gt 1) {
            $dirMap = Get-FileDoDirSha256Map -Path $batchDir
            foreach ($full in $dirGroups[$batchDir]) {
                if ($dirMap.ContainsKey($full)) { $batchHashMap[$full] = $dirMap[$full] }
            }
        }
    }

    $manifestLines = [System.Collections.Generic.List[string]]::new()
    foreach ($rel in $sortedRels) {
        $full = [IO.Path]::GetFullPath($byRel[$rel])
        $hash = if ($batchHashMap.ContainsKey($full)) { $batchHashMap[$full] } else { Get-FileSha256 -Path $full }
        $manifestLines.Add("$rel=$hash")
    }
    $joined = ($manifestLines -join "`n")
    $bytes = [System.Text.Encoding]::UTF8.GetBytes($joined)
    [pscustomobject]@{
        Hash  = Get-BytesSha256 -Bytes $bytes
        Count = $sortedRels.Count
        Files = $sortedRels
    }
}

function Get-PngInfo {
    <#
    .SYNOPSIS
        Inspect PNG dimensions, byte count, IHDR bitDepth/colorType, and alpha/pixelFormat status.
    #>
    param(
        [string] $Path,
        [byte[]] $Bytes
    )
    if ($Path) {
        if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) {
            throw "PNG file not found: $Path"
        }
        $Bytes = [System.IO.File]::ReadAllBytes($Path)
    }
    if (-not $Bytes -or $Bytes.Length -lt 26) {
        throw 'Input bytes are too short to be a valid PNG image.'
    }
    $size = Get-PngSize -Bytes $Bytes
    if ($null -eq $size) {
        throw 'Input is not a valid PNG (bad signature or IHDR header).'
    }
    $bitDepth = [int]$Bytes[24]
    $colorType = [int]$Bytes[25]
    # PNG spec (ISO/IEC 15948): colorType 0=Grayscale, 2=Truecolor(RGB), 3=Indexed, 4=Grayscale+Alpha, 6=RGBA.
    $hasAlpha = ($colorType -eq 4 -or $colorType -eq 6)
    $pixelFormat = if ($bitDepth -eq 8 -and $colorType -eq 2) {
        '24bppRgb'
    } elseif ($bitDepth -eq 8 -and $colorType -eq 6) {
        '32bppArgb'
    } elseif ($bitDepth -eq 8 -and $colorType -eq 3) {
        '8bppIndexed'
    } else {
        "bitDepth${bitDepth}-colorType${colorType}"
    }
    [pscustomobject]@{
        Width       = [int]$size.Width
        Height      = [int]$size.Height
        Bytes       = [int]$Bytes.Length
        BitDepth    = $bitDepth
        ColorType   = $colorType
        HasAlpha    = $hasAlpha
        PixelFormat = $pixelFormat
    }
}

function ConvertTo-Rgb24PngBytes {
    <#
    .SYNOPSIS
        Convert raw PNG bytes (e.g. 32bpp RGBA from adb screencap) to opaque 24-bit RGB PNG bytes.
    #>
    param([Parameter(Mandatory)][byte[]] $PngBytes)
    Ensure-SystemDrawing
    $inStream = [System.IO.MemoryStream]::new($PngBytes)
    $src = $null
    $dst = $null
    $gfx = $null
    $outStream = [System.IO.MemoryStream]::new()
    try {
        $src = [System.Drawing.Bitmap]::new($inStream)
        $dst = [System.Drawing.Bitmap]::new($src.Width, $src.Height, [System.Drawing.Imaging.PixelFormat]::Format24bppRgb)
        $gfx = [System.Drawing.Graphics]::FromImage($dst)
        $gfx.CompositingMode = [System.Drawing.Drawing2D.CompositingMode]::SourceOver
        $gfx.Clear([System.Drawing.Color]::Black)
        $gfx.DrawImageUnscaled($src, 0, 0)
        $dst.Save($outStream, [System.Drawing.Imaging.ImageFormat]::Png)
        return ,$outStream.ToArray()
    }
    finally {
        if ($gfx) { $gfx.Dispose() }
        if ($dst) { $dst.Dispose() }
        if ($src) { $src.Dispose() }
        $inStream.Dispose()
        $outStream.Dispose()
    }
}

function Test-PlayUiDumpSecurity {
    <#
    .SYNOPSIS
        Screen parsed UI dump nodes against forbidden texts and PII/identifier patterns.
    #>
    param(
        [Parameter(Mandatory)][AllowEmptyCollection()][object[]] $Nodes,
        [Parameter(Mandatory)][hashtable] $Recipe
    )
    $forbidTexts = @($Recipe.security.forbidTexts | ForEach-Object { [string]$_ })
    $forbidPatterns = @($Recipe.security.forbidPatterns)
    $findings = [System.Collections.Generic.List[string]]::new()
    $checkedNodes = 0

    foreach ($node in $Nodes) {
        $values = @(@(
            [string]$node.Text
            [string]$node.ContentDesc
        ) | Where-Object { -not [string]::IsNullOrWhiteSpace($_) })
        if ($values.Count -eq 0) { continue }
        $checkedNodes++

        foreach ($val in $values) {
            foreach ($needle in $forbidTexts) {
                if ($needle -and $val.IndexOf($needle, [System.StringComparison]::OrdinalIgnoreCase) -ge 0) {
                    $findings.Add("forbiddenText($needle): $val")
                }
            }
            foreach ($pat in $forbidPatterns) {
                $regex = [string]$pat.regex
                $patName = [string]$pat.name
                if ($regex -and ([regex]::IsMatch($val, $regex, [System.Text.RegularExpressions.RegexOptions]::IgnoreCase))) {
                    $findings.Add("pattern($patName): $val")
                }
            }
        }
    }

    [pscustomobject]@{
        Passed          = ($findings.Count -eq 0)
        Status          = if ($findings.Count -eq 0) { 'PASS' } else { 'FAIL' }
        CheckedNodes    = $checkedNodes
        PatternsChecked = ($forbidTexts.Count + $forbidPatterns.Count)
        Findings        = @($findings | Select-Object -Unique)
    }
}

function Test-PlayRules {
    <#
    .SYNOPSIS
        Validate PNG geometry, pixel format, file size, and per-locale shot count against surface Play rules.
    #>
    param(
        [Parameter(Mandatory)][string] $SurfaceName,
        [Parameter(Mandatory)][hashtable] $Surface,
        [Parameter(Mandatory)][int] $Width,
        [Parameter(Mandatory)][int] $Height,
        [Parameter(Mandatory)][int] $BytesLength,
        [Parameter(Mandatory)][string] $PixelFormat,
        [Parameter(Mandatory)][bool] $HasAlpha,
        [int] $ShotCountInLocale = -1
    )
    $rules = $Surface.playRules
    $violations = [System.Collections.Generic.List[string]]::new()

    if ($Width -lt [int]$rules.minSidePx -or $Height -lt [int]$rules.minSidePx) {
        $violations.Add("$SurfaceName side ${Width}x${Height} is below minimum $($rules.minSidePx) px")
    }
    if ($Width -gt [int]$rules.maxSidePx -or $Height -gt [int]$rules.maxSidePx) {
        $violations.Add("$SurfaceName side ${Width}x${Height} exceeds maximum $($rules.maxSidePx) px")
    }
    if ($BytesLength -le 0) {
        $violations.Add("$SurfaceName image is empty ($BytesLength bytes)")
    } elseif ($BytesLength -gt [int]$rules.maxBytes) {
        $violations.Add("$SurfaceName file size $BytesLength bytes exceeds $($rules.maxBytes) bytes")
    }

    $minDim = [double][Math]::Min($Width, $Height)
    $maxDim = [double][Math]::Max($Width, $Height)
    if ($minDim -le 0) {
        $violations.Add("$SurfaceName invalid non-positive dimensions ${Width}x${Height}")
    } else {
        $ratio = $maxDim / $minDim
        $maxAspect = [double]$rules.maxAspectRatio
        if ($maxAspect -eq 1.0) {
            if ($Width -ne $Height) {
                $violations.Add("$SurfaceName requires 1:1 square aspect ratio, got ${Width}x${Height}")
            }
        } else {
            if ($ratio -gt ($maxAspect + 0.001)) {
                $violations.Add("$SurfaceName aspect ratio $([Math]::Round($ratio, 3)) exceeds max $maxAspect")
            }
            $prefVal = Get-MapValue $rules 'preferredAspectRatio' $null
            if ($prefVal) {
                $pref = [double]$prefVal
                $tol = [double](Get-MapValue $rules 'aspectTolerance' 0.03)
                if ([Math]::Abs($ratio - $pref) -gt $tol) {
                    $violations.Add("$SurfaceName aspect ratio $([Math]::Round($ratio, 3)) does not match 16:9/9:16 target $([Math]::Round($pref, 3)) (+/- $tol)")
                }
            }
        }
    }

    if ([bool](Get-MapValue $rules 'requireNoAlpha' $false) -and $HasAlpha) {
        $violations.Add("$SurfaceName PNG contains an alpha channel ($PixelFormat)")
    }
    $expFmt = Get-MapValue $rules 'expectedPixelFormat' $null
    if ($expFmt -and $PixelFormat -ne [string]$expFmt) {
        $violations.Add("$SurfaceName pixel format is '$PixelFormat', expected '$expFmt'")
    }
    if ($ShotCountInLocale -ge 0) {
        if ($ShotCountInLocale -lt [int]$rules.minCountPerLocale) {
            $violations.Add("$SurfaceName shot count $ShotCountInLocale is below minimum $($rules.minCountPerLocale)")
        }
        if ($ShotCountInLocale -gt [int]$rules.maxCountPerLocale) {
            $violations.Add("$SurfaceName shot count $ShotCountInLocale exceeds maximum $($rules.maxCountPerLocale)")
        }
    }

    @($violations)
}

function Invoke-PlayValidation {
    <#
    .SYNOPSIS
        Run full static Play screenshot verification over a manifest and repository tree.
    #>
    [CmdletBinding(PositionalBinding = $false)]
    param(
        [Parameter(Mandatory)][string] $Root,
        [string] $ManifestPath,
        [string] $RecipePath,
        [string] $ExpectVersion,
        [switch] $Require
    )

    $recipe = if ($RecipePath) { Read-HelpJson $RecipePath } else { Read-PlayRecipe -Root $Root }
    if ($recipe.schemaVersion -ne 1) {
        throw "Unsupported play-capture-recipes schemaVersion '$($recipe.schemaVersion)'."
    }

    $resolvedManifest = if ($ManifestPath) { $ManifestPath } else {
        Join-Path $Root ($recipe.output.manifestRelative -replace '/', [System.IO.Path]::DirectorySeparatorChar)
    }

    if (-not (Test-Path -LiteralPath $resolvedManifest -PathType Leaf)) {
        if ($Require) {
            return [pscustomobject]@{
                Status        = 'FAIL'
                ExitCode      = 1
                Violations    = @("Manifest missing (required): $($recipe.output.manifestRelative)")
                CheckedCount  = 0
                ExpectedCount = 0
                SummaryLine   = 'play-captures: FAIL (manifest missing while -Require specified)'
            }
        }
        return [pscustomobject]@{
            Status        = 'NOT HELD'
            ExitCode      = 0
            Violations    = @()
            CheckedCount  = 0
            ExpectedCount = 0
            SummaryLine   = 'play-captures: NOT HELD (0 held; run capture-play-screenshots.ps1 on emulators before release)'
        }
    }

    $manifest = Read-HelpJson $resolvedManifest
    $violations = [System.Collections.Generic.List[string]]::new()

    if ($manifest.schemaVersion -ne 1) {
        $violations.Add("manifest: unsupported schemaVersion '$($manifest.schemaVersion)' (expected 1)")
    }
    if ([string]$manifest.packageId -ne [string]$recipe.packageId) {
        $violations.Add("manifest: packageId '$($manifest.packageId)' != recipe '$($recipe.packageId)'")
    }

    $sentinelNames = @((Get-MapValue $recipe 'sentinelVersions' @()) | ForEach-Object { [string]$_ })
    $carryForward = Read-CarryForward -Path (Join-Path (Split-Path -Parent $resolvedManifest) $script:CarryForwardFileName) -Sentinels $sentinelNames
    foreach ($problem in $carryForward.Problems) { $violations.Add($problem) }
    $carriedCount = 0

    $inputHashesByAppLocale = @{}
    foreach ($loc in @($recipe.locales)) {
        $appLoc = [string]$loc.appLocale
        $inputHashesByAppLocale[$appLoc] = Get-PlayRecipeInputHash -Root $Root -Recipe $recipe -AppLocale $appLoc
    }

    $entries = @(Get-MapValue $manifest 'screenshots' @())
    $byKey = @{}
    $expectedKeys = [System.Collections.Generic.List[string]]::new()
    foreach ($surfaceName in @($recipe.surfaces.Keys | Sort-Object)) {
        $surface = $recipe.surfaces[$surfaceName]
        foreach ($loc in @($recipe.locales)) {
            $listingLocale = [string]$loc.listingLocale
            foreach ($shot in @($surface.shots)) {
                $expectedKeys.Add("$surfaceName|$listingLocale|$($shot.id)")
            }
        }
    }

    $requiredFields = @(
        'surface', 'listingLocale', 'appLocale', 'id', 'file',
        'theme', 'flavor', 'version', 'versionCode', 'device', 'deviceApi',
        'width', 'height', 'pixelFormat', 'bytes', 'sha256', 'origin',
        'inputsHash', 'piiCheck'
    )

    foreach ($entry in $entries) {
        $label = "$($entry.surface)/$($entry.listingLocale)/$($entry.id)"
        foreach ($reqField in $requiredFields) {
            if (-not $entry.ContainsKey($reqField) -or $null -eq $entry[$reqField] -or ([string]$entry[$reqField]) -eq '') {
                $violations.Add("${label}: missing required provenance field '$reqField'")
            }
        }

        $surfaceName = [string]$entry.surface
        if (-not $recipe.surfaces.ContainsKey($surfaceName)) {
            $violations.Add("${label}: unknown surface '$surfaceName'")
            continue
        }
        $surface = $recipe.surfaces[$surfaceName]

        $locMatch = @($recipe.locales | Where-Object { [string]$_.listingLocale -eq [string]$entry.listingLocale }) | Select-Object -First 1
        if (-not $locMatch) {
            $violations.Add("${label}: unexpected listingLocale '$($entry.listingLocale)'")
        } elseif ([string]$entry.appLocale -ne [string]$locMatch.appLocale) {
            $violations.Add("${label}: appLocale '$($entry.appLocale)' mismatches '$($locMatch.appLocale)'")
        }

        try {
            Assert-PlayNonRestrictedFlavor -SurfaceName $surfaceName -Surface $surface -Flavor ([string]$entry.flavor)
        } catch {
            $violations.Add("${label}: $($_.Exception.Message)")
        }

        $ver = [string]$entry.version
        $verCode = if ($null -ne $entry.versionCode) { [long]$entry.versionCode } else { $null }
        if (Test-PlaySentinelVersion -Recipe $recipe -Version $ver -VersionCode $verCode) {
            $violations.Add("${label}: sentinel version '$ver' (code '$verCode') is not permitted in Play captures")
        }
        # Freshness: the input hash and the expected version, either of which an active carry-forward attestation
        # of this listing locale may cover (DEVINF-0123, PRODUCT-IDENTITY 0.10 section 11).
        $expectedHash = $null
        if ($locMatch -and $inputHashesByAppLocale.ContainsKey([string]$locMatch.appLocale)) {
            $expectedHash = [string]$inputHashesByAppLocale[[string]$locMatch.appLocale].Hash
        }
        $hashStale = $null -ne $expectedHash -and [string]$entry.inputsHash -ne $expectedHash
        $versionOff = [bool]$ExpectVersion -and $ver -ne $ExpectVersion
        $carry = $null
        if (($hashStale -or $versionOff) -and $null -ne $expectedHash) {
            $carry = Find-CarryForward -Attestations $carryForward.Attestations -Slice ([string]$entry.listingLocale) -RecordVersion $ver `
                -RecordHash ([string]$entry.inputsHash) -CurrentHash $expectedHash -TargetVersion ([string]$ExpectVersion)
        }
        if ($null -ne $carry) {
            $carriedCount++
        } else {
            $lapse = if ($null -ne $expectedHash) {
                Get-CarryForwardLapse -Attestations $carryForward.Attestations -Slice ([string]$entry.listingLocale) -RecordVersion $ver `
                    -RecordHash ([string]$entry.inputsHash) -CurrentHash $expectedHash
            } else { '' }
            if ($versionOff) {
                $violations.Add("${label}: version '$ver' != expected '$ExpectVersion'$lapse")
            }
            if ($hashStale) {
                $violations.Add("${label}: stale inputsHash (manifest $($entry.inputsHash) != current $expectedHash)$lapse")
            }
        }

        $pii = Get-MapValue $entry 'piiCheck' $null
        if (-not ($pii -is [hashtable]) -or [string](Get-MapValue $pii 'status' '') -ne 'PASS') {
            $violations.Add("${label}: piiCheck status is '$(Get-MapValue $pii 'status' '<missing>')', expected 'PASS'")
        } elseif ([int](Get-MapValue $pii 'checkedNodes' 0) -le 0) {
            $violations.Add("${label}: piiCheck checkedNodes must be > 0")
        }

        $imgFull = Join-Path $Root (([string]$entry.file) -replace '/', [System.IO.Path]::DirectorySeparatorChar)
        if (-not (Test-Path -LiteralPath $imgFull -PathType Leaf)) {
            $violations.Add("${label}: image file missing on disk at $($entry.file)")
        } else {
            $pngInfo = Get-PngInfo -Path $imgFull
            if ($pngInfo.Width -ne [int]$entry.width -or $pngInfo.Height -ne [int]$entry.height) {
                $violations.Add("${label}: recorded dimensions $($entry.width)x$($entry.height) != actual PNG $($pngInfo.Width)x$($pngInfo.Height)")
            }
            if ($pngInfo.Bytes -ne [int]$entry.bytes) {
                $violations.Add("${label}: recorded byte count $($entry.bytes) != actual $($pngInfo.Bytes)")
            }
            if ($pngInfo.PixelFormat -ne [string]$entry.pixelFormat) {
                $violations.Add("${label}: recorded pixelFormat '$($entry.pixelFormat)' != actual '$($pngInfo.PixelFormat)'")
            }
            $actualSha = Get-FileSha256 -Path $imgFull
            if ($actualSha -ne [string]$entry.sha256) {
                $violations.Add("${label}: SHA-256 mismatch (manifest $($entry.sha256) != actual $actualSha)")
            }
            foreach ($ruleViolation in (Test-PlayRules `
                -SurfaceName $surfaceName `
                -Surface $surface `
                -Width $pngInfo.Width `
                -Height $pngInfo.Height `
                -BytesLength $pngInfo.Bytes `
                -PixelFormat $pngInfo.PixelFormat `
                -HasAlpha $pngInfo.HasAlpha)) {
                $violations.Add("${label}: $ruleViolation")
            }
        }

        $key = "$surfaceName|$($entry.listingLocale)|$($entry.id)"
        if ($byKey.ContainsKey($key)) {
            $violations.Add("${label}: duplicate manifest entry '$key'")
        } else {
            $byKey[$key] = $entry
        }
    }

    foreach ($expKey in $expectedKeys) {
        if (-not $byKey.ContainsKey($expKey)) {
            $violations.Add("missing capture for recipe target '$expKey'")
        }
    }

    foreach ($surfaceName in @($recipe.surfaces.Keys | Sort-Object)) {
        $surface = $recipe.surfaces[$surfaceName]
        foreach ($loc in @($recipe.locales)) {
            $listingLocale = [string]$loc.listingLocale
            $localeCount = @($entries | Where-Object { $_.surface -eq $surfaceName -and $_.listingLocale -eq $listingLocale }).Count
            foreach ($countViolation in (Test-PlayRules `
                -SurfaceName $surfaceName `
                -Surface $surface `
                -Width ([int]$surface.playRules.minSidePx) `
                -Height ([int]$surface.playRules.minSidePx) `
                -BytesLength 1 `
                -PixelFormat ([string]$surface.playRules.expectedPixelFormat) `
                -HasAlpha:$false `
                -ShotCountInLocale $localeCount)) {
                if ($countViolation -match 'shot count') {
                    $violations.Add("$surfaceName/$listingLocale`: $countViolation")
                }
            }
        }
    }

    if ($violations.Count -gt 0) {
        return [pscustomobject]@{
            Status        = 'FAIL'
            ExitCode      = 1
            Violations    = @($violations)
            CheckedCount  = $entries.Count
            ExpectedCount = $expectedKeys.Count
            SummaryLine   = "play-captures: FAIL ($($violations.Count) issue(s) across $($entries.Count) manifest entries)"
        }
    }

    $carriedNote = if ($carriedCount -gt 0) { ", $carriedCount by carry-forward attestation" } else { '' }
    [pscustomobject]@{
        Status        = 'PASS'
        ExitCode      = 0
        Violations    = @()
        CheckedCount  = $entries.Count
        ExpectedCount = $expectedKeys.Count
        CarriedCount  = $carriedCount
        SummaryLine   = "play-captures: PASS ($($entries.Count)/$($expectedKeys.Count) Play screenshots verified across $($recipe.locales.Count) locales$carriedNote)"
    }
}
