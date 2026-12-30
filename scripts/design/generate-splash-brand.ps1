#requires -Version 7.0
<#
.SYNOPSIS
    Generates the phone splash brand drawable (ic_splash_app_brand.xml) for every locale declaring splash_slogan.

.DESCRIPTION
    DEVINF-0061 / DEVINF-0089 / DEVINF-0184: phone-only (Wear OS uses the platform launcher splash per Play
    requirement WO-V15). Uses fontTools in Python with vendored SIL OFL 1.1 fonts (Manrope-ExtraBold.ttf for the
    "DeviceInfo" wordmark and NotoSerif-Italic.ttf for Latin/Cyrillic slogans) and WPF DirectWrite shaping with
    vendored SIL OFL 1.1 Noto fonts (NotoNaskhArabic-Regular.ttf, NotoSansSC-Regular.otf,
    NotoSansBengali-Regular.ttf, NotoSansDevanagari-Regular.ttf) for Arabic, Simplified Chinese, Bengali, Hindi,
    and Urdu to bake vector paths that fit inside the Android 12+ 192dp splash mask circle.

.PARAMETER Check
    Compare only; exit 1 if any drawable is missing or out of sync.

.PARAMETER FontPath
    Optional path to the wordmark font file. Defaults to assets/identity/font/Manrope-ExtraBold.ttf.

.PARAMETER SloganFontPath
    Optional path to the Latin/Cyrillic slogan font file. Defaults to assets/identity/font/NotoSerif-Italic.ttf.

.OUTPUTS
    Exit 0 - drawables generated or already in sync.
    Exit 1 - missing glyph, slogan does not fit, or -Check found a divergence.
    Exit 2 - python with fontTools, wordmark/slogan font, or vendored shaping font not found/mismatched.
#>
[CmdletBinding()]
param(
    [switch]$Check,
    [string]$FontPath,
    [string]$SloganFontPath
)

$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
if (-not (Get-Command Get-FileDoList -ErrorAction SilentlyContinue)) {
    . (Join-Path $repoRoot 'scripts\filedo-cli.ps1')
}
$resRoot = Join-Path $repoRoot 'phone/src/main/res'
$generator = Join-Path $PSScriptRoot 'splash_brand_gen.py'

if (-not $FontPath) {
    $FontPath = Join-Path $repoRoot 'assets/identity/font/Manrope-ExtraBold.ttf'
}
if (-not (Test-FileDoPath -Path $FontPath -PathType Leaf)) {
    Write-Error "generate-splash-brand: wordmark font not found: $FontPath" -ErrorAction Continue
    exit 2
}
$font = [IO.Path]::GetFullPath($FontPath)

if (-not $SloganFontPath) {
    $SloganFontPath = Join-Path $repoRoot 'assets/identity/font/NotoSerif-Italic.ttf'
}
if (-not (Test-FileDoPath -Path $SloganFontPath -PathType Leaf)) {
    Write-Error "generate-splash-brand: slogan font not found: $SloganFontPath" -ErrorAction Continue
    exit 2
}
$sloganFont = [IO.Path]::GetFullPath($SloganFontPath)

$pyCandidates = @(
    Get-Command py, python -CommandType Application -All -ErrorAction SilentlyContinue |
        ForEach-Object { $_.Source }
) | Where-Object { $_ -and (Test-FileDoPath $_) -and ($_ -notmatch '\\WindowsApps\\') } | Select-Object -Unique

$pythonExe = $null
foreach ($candidate in $pyCandidates) {
    & $candidate -c 'import fontTools' 2>$null
    if ($LASTEXITCODE -eq 0) { $pythonExe = $candidate; break }
}
if (-not $pythonExe) {
    Write-Error 'generate-splash-brand: no python with fontTools found (pip install fonttools)' -ErrorAction Continue
    exit 2
}

$shapedLocales = [ordered]@{
    'ar'        = @{ FontFile = 'assets/identity/font/NotoNaskhArabic-Regular.ttf';     Family = 'Noto Naskh Arabic';     Flow = 'RightToLeft'; Culture = 'ar' }
    'b+zh+Hans' = @{ FontFile = 'assets/identity/font/NotoSansSC-Regular.otf';          Family = 'Noto Sans CJK SC';      Flow = 'LeftToRight'; Culture = 'zh-Hans' }
    'bn'        = @{ FontFile = 'assets/identity/font/NotoSansBengali-Regular.ttf';     Family = 'Noto Sans Bengali';     Flow = 'LeftToRight'; Culture = 'bn' }
    'hi'        = @{ FontFile = 'assets/identity/font/NotoSansDevanagari-Regular.ttf';  Family = 'Noto Sans Devanagari';  Flow = 'LeftToRight'; Culture = 'hi' }
    'ur'        = @{ FontFile = 'assets/identity/font/NotoNaskhArabic-Regular.ttf';     Family = 'Noto Naskh Arabic';     Flow = 'RightToLeft'; Culture = 'ur' }
}

function Read-SloganText {
    param([string]$ValuesDir)
    $files = @(Get-FileDoList -Path $ValuesDir -Name 'strings*.xml' -Depth 1 | Sort-Object Name)
    foreach ($file in $files) {
        try {
            [xml]$doc = Read-FileDoText -Path $file.FullName
        } catch {
            continue
        }
        $node = $doc.resources.string | Where-Object { $_.name -eq 'splash_slogan' } | Select-Object -First 1
        if ($null -ne $node) {
            return $node.InnerText.Trim().Trim('"').Replace("\'", "'")
        }
    }
    return $null
}

$inv = [Globalization.CultureInfo]::InvariantCulture
function Format-SvgCoord {
    param([double]$Value)
    $rounded = [Math]::Round($Value, 1)
    if ($rounded -eq 0.0) { $rounded = 0.0 }
    return $rounded.ToString('0.#', $inv)
}

function Convert-PathGeometryToSvg {
    param(
        [System.Windows.Media.PathGeometry]$PathGeometry,
        [double]$Dx,
        [double]$Dy
    )
    $sb = [System.Text.StringBuilder]::new()
    foreach ($fig in $PathGeometry.Figures) {
        $p0 = $fig.StartPoint
        [void]$sb.Append("M$(Format-SvgCoord ($p0.X + $Dx)) $(Format-SvgCoord ($p0.Y + $Dy))")
        foreach ($seg in $fig.Segments) {
            if ($seg -is [System.Windows.Media.LineSegment]) {
                [void]$sb.Append("L$(Format-SvgCoord ($seg.Point.X + $Dx)) $(Format-SvgCoord ($seg.Point.Y + $Dy))")
            } elseif ($seg -is [System.Windows.Media.PolyLineSegment]) {
                [void]$sb.Append('L')
                for ($i = 0; $i -lt $seg.Points.Count; $i++) {
                    if ($i -gt 0) { [void]$sb.Append(' ') }
                    $pt = $seg.Points[$i]
                    [void]$sb.Append("$(Format-SvgCoord ($pt.X + $Dx)) $(Format-SvgCoord ($pt.Y + $Dy))")
                }
            } elseif ($seg -is [System.Windows.Media.BezierSegment]) {
                [void]$sb.Append("C$(Format-SvgCoord ($seg.Point1.X + $Dx)) $(Format-SvgCoord ($seg.Point1.Y + $Dy)) $(Format-SvgCoord ($seg.Point2.X + $Dx)) $(Format-SvgCoord ($seg.Point2.Y + $Dy)) $(Format-SvgCoord ($seg.Point3.X + $Dx)) $(Format-SvgCoord ($seg.Point3.Y + $Dy))")
            } elseif ($seg -is [System.Windows.Media.PolyBezierSegment]) {
                [void]$sb.Append('C')
                for ($i = 0; $i -lt $seg.Points.Count; $i++) {
                    if ($i -gt 0) { [void]$sb.Append(' ') }
                    $pt = $seg.Points[$i]
                    [void]$sb.Append("$(Format-SvgCoord ($pt.X + $Dx)) $(Format-SvgCoord ($pt.Y + $Dy))")
                }
            } elseif ($seg -is [System.Windows.Media.QuadraticBezierSegment]) {
                [void]$sb.Append("Q$(Format-SvgCoord ($seg.Point1.X + $Dx)) $(Format-SvgCoord ($seg.Point1.Y + $Dy)) $(Format-SvgCoord ($seg.Point2.X + $Dx)) $(Format-SvgCoord ($seg.Point2.Y + $Dy))")
            } elseif ($seg -is [System.Windows.Media.PolyQuadraticBezierSegment]) {
                [void]$sb.Append('Q')
                for ($i = 0; $i -lt $seg.Points.Count; $i++) {
                    if ($i -gt 0) { [void]$sb.Append(' ') }
                    $pt = $seg.Points[$i]
                    [void]$sb.Append("$(Format-SvgCoord ($pt.X + $Dx)) $(Format-SvgCoord ($pt.Y + $Dy))")
                }
            } else {
                throw "Unsupported PathSegment type: $($seg.GetType().FullName)"
            }
        }
        if ($fig.IsClosed) { [void]$sb.Append('Z') }
        [void]$sb.Append(' ')
    }
    return $sb.ToString().Trim()
}

function Test-InsideSplashCircle {
    param([double]$X0, [double]$Y0, [double]$X1, [double]$Y1)
    $centre = 144.0
    $limit = 96.0 * 0.96
    foreach ($x in @($X0, $X1)) {
        foreach ($y in @($Y0, $Y1)) {
            if ([Math]::Sqrt([Math]::Pow($x - $centre, 2) + [Math]::Pow($y - $centre, 2)) -gt $limit) {
                return $false
            }
        }
    }
    return $true
}

$shapedMap = [ordered]@{}
$neededShaped = @($shapedLocales.Keys | Where-Object {
    $dir = Join-Path $resRoot "values-$_"
    (Test-FileDoPath -Path $dir -PathType Container) -and ($null -ne (Read-SloganText $dir))
})

if ($neededShaped.Count -gt 0) {
    try {
        Add-Type -AssemblyName PresentationCore -ErrorAction Stop
        Add-Type -AssemblyName WindowsBase -ErrorAction Stop
    } catch {
        Write-Error "generate-splash-brand: WPF PresentationCore unavailable: $($_.Exception.Message)" -ErrorAction Continue
        exit 2
    }

    $sizes = @(18, 17, 16, 15, 14, 13, 12, 11)
    foreach ($loc in $neededShaped) {
        $slogan = Read-SloganText (Join-Path $resRoot "values-$loc")
        $cfg = $shapedLocales[$loc]
        $fullFontPath = [IO.Path]::GetFullPath((Join-Path $repoRoot $cfg.FontFile))
        if (-not (Test-FileDoPath -Path $fullFontPath -PathType Leaf)) {
            Write-Error "generate-splash-brand: vendored shaping font not found for locale '$loc': $fullFontPath" -ErrorAction Continue
            exit 2
        }
        $flow = if ($cfg.Flow -eq 'RightToLeft') { [System.Windows.FlowDirection]::RightToLeft } else { [System.Windows.FlowDirection]::LeftToRight }
        $fontFamilies = @([System.Windows.Media.Fonts]::GetFontFamilies([Uri]::new($fullFontPath)))
        $fontFamily = $fontFamilies | Where-Object {
            $_.FamilyNames.Values -contains $cfg.Family -or $_.Source -like "*$($cfg.Family)*"
        } | Select-Object -First 1
        if (-not $fontFamily) {
            $fontDir = [IO.Path]::GetDirectoryName($fullFontPath).TrimEnd('\') + '\'
            $fontFamily = [System.Windows.Media.FontFamily]::new([Uri]::new($fontDir), "./#$($cfg.Family)")
        }
        $tf = [System.Windows.Media.Typeface]::new(
            $fontFamily,
            [System.Windows.FontStyles]::Normal,
            [System.Windows.FontWeights]::Normal,
            [System.Windows.FontStretches]::Normal
        )
        $gtf = $null
        if (-not $tf.TryGetGlyphTypeface([ref]$gtf)) {
            Write-Error "generate-splash-brand: shaping font '$($cfg.Family)' ($fullFontPath) failed to load for locale '$loc'" -ErrorAction Continue
            exit 2
        }
        $loadedPath = $null
        try {
            $loadedPath = [IO.Path]::GetFullPath($gtf.FontUri.LocalPath)
        } catch {
            $loadedPath = $null
        }
        if (-not $loadedPath -or -not $loadedPath.Equals($fullFontPath, [StringComparison]::OrdinalIgnoreCase)) {
            Write-Error "generate-splash-brand: WPF resolved '$($cfg.Family)' for locale '$loc' to '$loadedPath' instead of vendored '$fullFontPath'" -ErrorAction Continue
            exit 2
        }
        $missing = @($slogan.ToCharArray() | Where-Object { -not $gtf.CharacterToGlyphMap.ContainsKey([int]$_) } | Select-Object -Unique)
        if ($missing.Count -gt 0) {
            $codes = ($missing | ForEach-Object { "U+{0:X4}" -f [int]$_ }) -join ', '
            Write-Error "generate-splash-brand: missing glyph(s) [$codes] in '$($cfg.Family)' for locale '$loc'" -ErrorAction Continue
            exit 1
        }

        $fit = $null
        foreach ($sz in $sizes) {
            $ft = [System.Windows.Media.FormattedText]::new(
                $slogan,
                [Globalization.CultureInfo]::GetCultureInfo($cfg.Culture),
                $flow,
                $tf,
                [double]$sz,
                [System.Windows.Media.Brushes]::Black,
                1.0
            )
            $pg = [System.Windows.Media.PathGeometry]::CreateFromGeometry($ft.BuildGeometry([System.Windows.Point]::new(0, 0)))
            $b = $pg.Bounds
            if ($b.IsEmpty) { continue }
            $dx = 144.0 - ($b.Left + $b.Right) / 2.0
            $dy = 197.0 - $ft.Baseline
            $x0 = $b.Left + $dx
            $y0 = $b.Top + $dy
            $x1 = $b.Right + $dx
            $y1 = $b.Bottom + $dy
            if (Test-InsideSplashCircle $x0 $y0 $x1 $y1) {
                $svg = Convert-PathGeometryToSvg $pg $dx $dy
                $fit = [ordered]@{
                    text   = $slogan
                    size   = $sz
                    path   = $svg
                    bounds = @([Math]::Round($x0, 2), [Math]::Round($y0, 2), [Math]::Round($x1, 2), [Math]::Round($y1, 2))
                    width  = [Math]::Round(($x1 - $x0), 2)
                    font   = $cfg.Family
                }
                break
            }
        }
        if ($null -eq $fit) {
            Write-Error "generate-splash-brand: '$loc' slogan '$slogan' does not fit mask circle down to $($sizes[-1])" -ErrorAction Continue
            exit 1
        }
        $shapedMap[$loc] = $fit
    }
}

$mark = Join-Path $repoRoot 'assets/identity/master/mark.svg'
$tmpShaped = $null
try {
    $genArgs = @($generator, '--res-root', $resRoot, '--font', $font, '--slogan-font', $sloganFont, '--mark-svg', $mark)
    if ($shapedMap.Count -gt 0) {
        $tmpShaped = [IO.Path]::Combine([IO.Path]::GetTempPath(), "deviceinfo-splash-shaped-$([guid]::NewGuid().ToString('N')).json")
        $utf8NoBom = [Text.UTF8Encoding]::new($false)
        Write-FileDoText -Path $tmpShaped -Text ($shapedMap | ConvertTo-Json -Depth 5)
        $genArgs += @('--shaped-slogans', $tmpShaped)
    }
    if ($Check) { $genArgs += '--check' }

    & $pythonExe @genArgs
    if ($LASTEXITCODE -ne 0) {
        exit 1
    }
} finally {
    if ($tmpShaped -and (Test-FileDoPath -Path $tmpShaped)) {
        Remove-FileDoItem -Path $tmpShaped -Permanent -IgnoreErrors
    }
}
exit 0
