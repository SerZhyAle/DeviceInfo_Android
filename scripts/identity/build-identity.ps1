#requires -Version 7.0
[CmdletBinding()]
param([switch]$Check)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
. (Join-Path $PSScriptRoot '_svg-path.ps1')
. (Join-Path $root 'scripts/filedo-cli.ps1')

$master = 'assets/identity/master/mark.svg'
$glyph = Join-Path $root 'assets/identity/glyphs/app.info.svg'
$glyphPin = 'bee8e268059d56aeda5b1c0c64f186c24809c9407301a81f5a76a5cccff14b14'
if ((Get-FileDoSha256 -Path $glyph) -ine $glyphPin) {
    throw 'app.info.svg differs from the pinned ICON-SET glyph'
}
$monoMark = Read-IdentityMark $glyph
$tokens = Get-Content -LiteralPath (Join-Path $root 'docs/design/tokens.json') -Raw | ConvertFrom-Json
$plate = $tokens.fixed.launcherPlate.value
if ($plate -cnotmatch '^#[0-9A-F]{6}$') { throw 'Expected a six-digit launcher plate color' }

$utf8 = [Text.UTF8Encoding]::new($false)
$inv = [Globalization.CultureInfo]::InvariantCulture
function Sync-IdentityText {
    param([string]$RelativePath, [string]$Content)

    $path = Join-Path $root $RelativePath
    $normalized = ($Content -replace '\r\n', "`n").TrimEnd() + "`n"
    $expected = [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($utf8.GetBytes($normalized)))
    if ((Test-Path -LiteralPath $path -PathType Leaf) -and (Get-FileDoSha256 -Path $path -Upper) -ieq $expected) { return }
    if ($Check) { throw "$RelativePath differs from the identity render" }
    New-FileDoDirectory -Path (Split-Path -Parent $path)
    [IO.File]::WriteAllText($path, $normalized, $utf8)
}

# Build the layered DeviceInfo hardware & telemetry emblem on the 0..100 grid (PRODUCT-IDENTITY rule 33).
$masterLayers = [System.Collections.Generic.List[object]]::new()
function Add-Layer {
    param([string]$D, [string]$Fill, [double]$Opacity = 1.0, [string]$FillRule = 'nonzero')
    $masterLayers.Add([pscustomobject]@{
        D        = $D
        Fill     = $Fill
        Opacity  = $Opacity
        FillRule = $FillRule
    })
}

# Layer 1: subtle concentric depth halos on the #303F9F plate
Add-Layer (New-CirclePathData -Cx 50 -Cy 50 -R 44) '#3F51B5' 0.40
Add-Layer (New-CirclePathData -Cx 50 -Cy 50 -R 36) '#5C6BC0' 0.24

# Layer 2: 12 precision SoC/hardware contact pins (3 per side at 38, 50, 62)
$pinCenters = @(38.0, 50.0, 62.0)
$pinRects = [System.Collections.Generic.List[object]]::new()
foreach ($c in $pinCenters) {
    $pinRects.Add(@{ X = ($c - 2.3); Y = 14.5; W = 4.6; H = 10.0; R = 1.6 }) # Top
    $pinRects.Add(@{ X = ($c - 2.3); Y = 75.5; W = 4.6; H = 10.0; R = 1.6 }) # Bottom
    $pinRects.Add(@{ X = 14.5; Y = ($c - 2.3); W = 10.0; H = 4.6; R = 1.6 }) # Left
    $pinRects.Add(@{ X = 75.5; Y = ($c - 2.3); W = 10.0; H = 4.6; R = 1.6 }) # Right
}
foreach ($p in $pinRects) {
    Add-Layer (New-RoundRectPathData -X $p.X -Y ($p.Y + 1.2) -W $p.W -H $p.H -R $p.R) '#161D59' 0.50
}
foreach ($p in $pinRects) {
    Add-Layer (New-RoundRectPathData -X $p.X -Y $p.Y -W $p.W -H $p.H -R $p.R) '#9FA8DA' 1.0
}
foreach ($p in $pinRects) {
    $insetX = if ($p.W -gt $p.H) { 0.8 } else { 0.7 }
    $insetY = if ($p.H -gt $p.W) { 0.8 } else { 0.7 }
    Add-Layer (New-RoundRectPathData -X ($p.X + $insetX) -Y ($p.Y + $insetY) -W ($p.W - 2 * $insetX) -H ($p.H - 2 * $insetY) -R 0.9) '#E8EAF6' 0.85
}

# Layer 3: sculpted hardware module chassis (56 x 56) with drop shadow, bevel, chamfer and corner rivets
Add-Layer (New-RoundRectPathData -X 22 -Y 24.4 -W 56 -H 56 -R 11) '#12184C' 0.52
Add-Layer (New-RoundRectPathData -X 22 -Y 23.0 -W 56 -H 56 -R 11) '#1A237E' 1.0
Add-Layer (New-RoundRectPathData -X 22 -Y 21.6 -W 56 -H 56 -R 11) '#7986CB' 0.75
Add-Layer (New-RoundRectPathData -X 22 -Y 22.2 -W 56 -H 55.4 -R 11) '#283593' 1.0
Add-Layer (New-RoundRectFramePathData -OuterX 24.6 -OuterY 24.8 -OuterW 50.8 -OuterH 50.2 -OuterR 8.8 -InnerX 26.2 -InnerY 26.4 -InnerW 47.6 -InnerH 47.0 -InnerR 7.6) '#5C6BC0' 0.45 'evenodd'
foreach ($rivet in @(@(28.2, 28.4), @(71.8, 28.4), @(28.2, 71.6), @(71.8, 71.6))) {
    Add-Layer (New-CirclePathData -Cx $rivet[0] -Cy $rivet[1] -R 1.6) '#7986CB' 0.85
}

# Layer 4: recessed circular telemetry dial well + dual cyan diagnostic arcs
Add-Layer (New-CirclePathData -Cx 50 -Cy 50 -R 22.8) '#161E5C' 1.0
Add-Layer (New-RingPathData -Cx 50 -Cy 50 -OuterR 22.8 -InnerR 20.6) '#3949AB' 0.55 'evenodd'
Add-Layer (New-ArcBandPathData -Cx 50 -Cy 50 -OuterR 22.3 -InnerR 20.3 -StartDeg -68 -EndDeg -16) '#4FC3F7' 0.95
Add-Layer (New-ArcBandPathData -Cx 50 -Cy 50 -OuterR 22.3 -InnerR 20.3 -StartDeg 112 -EndDeg 164) '#4FC3F7' 0.95

# Layer 5: sculpted dimensional white 'i'-in-ring emblem (app.info heredity)
Add-Layer (New-RingPathData -Cx 50 -Cy 51.4 -OuterR 18.2 -InnerR 13.6) '#0D123D' 0.55 'evenodd'
Add-Layer (New-RingPathData -Cx 50 -Cy 50.6 -OuterR 18.2 -InnerR 13.6) '#C5CAE9' 1.0 'evenodd'
Add-Layer (New-RingPathData -Cx 50 -Cy 49.8 -OuterR 18.2 -InnerR 13.6) '#FFFFFF' 1.0 'evenodd'

Add-Layer (New-CirclePathData -Cx 50 -Cy 41.9 -R 2.9) '#0D123D' 0.50
Add-Layer (New-CirclePathData -Cx 50 -Cy 41.1 -R 2.9) '#C5CAE9' 1.0
Add-Layer (New-CirclePathData -Cx 50 -Cy 40.5 -R 2.9) '#FFFFFF' 1.0

Add-Layer (New-RoundRectPathData -X 47.4 -Y 47.9 -W 5.2 -H 13.8 -R 2.4) '#0D123D' 0.50
Add-Layer (New-RoundRectPathData -X 47.4 -Y 47.1 -W 5.2 -H 13.8 -R 2.4) '#C5CAE9' 1.0
Add-Layer (New-RoundRectPathData -X 47.4 -Y 46.5 -W 5.2 -H 13.8 -R 2.4) '#FFFFFF' 1.0

$svgPathElements = ($masterLayers | ForEach-Object {
    $op = if ($_.Opacity -lt 0.999) { " fill-opacity=`"$($_.Opacity.ToString('0.##', $inv))`"" } else { '' }
    $fr = if ($_.FillRule -eq 'evenodd') { ' fill-rule="evenodd"' } else { '' }
    "  <path d=`"$($_.D)`" fill=`"$($_.Fill)`"$op$fr/>"
}) -join "`n"

Sync-IdentityText $master @"
<svg xmlns="http://www.w3.org/2000/svg" width="100" height="100" viewBox="0 0 100 100">
  <rect width="100" height="100" fill="$plate"/>
$svgPathElements
</svg>
"@

$masterData = Read-IdentityMaster (Join-Path $root $master)
$androidLayerXml = ($masterData.Layers | ForEach-Object {
    $alphaAttr = if ($_.Opacity -lt 0.999) { "`n            android:fillAlpha=`"$($_.Opacity.ToString('0.##', $inv))`"" } else { '' }
    $fillTypeAttr = if ($_.FillRule -eq 'evenodd') { "`n            android:fillType=`"evenOdd`"" } else { '' }
    @"
        <path
            android:fillColor="$($_.Fill)"$alphaAttr$fillTypeAttr
            android:pathData="$($_.D)" />
"@
}) -join "`n"

$launcher = @"
<?xml version="1.0" encoding="utf-8"?>
<!-- Generated by tools/identity/build-identity.ps1. Rich layered launcher foreground on the 108 dp adaptive canvas. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <group
        android:scaleX="0.78"
        android:scaleY="0.78"
        android:translateX="15"
        android:translateY="15">
$androidLayerXml
    </group>
</vector>
"@
$releaseMonochrome = @"
<?xml version="1.0" encoding="utf-8"?>
<!-- Generated by tools/identity/build-identity.ps1. Clean 44 dp app.info silhouette for API 33+ themed launcher icons. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <group
        android:scaleX="1.8333334"
        android:scaleY="1.8333334"
        android:translateX="32"
        android:translateY="32">
        <path
            android:fillColor="#FFFFFF"
            android:pathData="$monoMark" />
    </group>
</vector>
"@
$debugBadgeHue = '#F3821D'
$debugBadgePath = 'M32.5,36.5 A4,4 0 1,0 40.5,36.5 A4,4 0 1,0 32.5,36.5 Z'
$debugLauncherForeground = @"
<?xml version="1.0" encoding="utf-8"?>
<!-- Generated by tools/identity/build-identity.ps1. Debug launcher foreground with the PRODUCT-IDENTITY rule 23 corner badge disc at (36.5, 36.5) dp, radius 4 dp. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <group
        android:scaleX="0.78"
        android:scaleY="0.78"
        android:translateX="15"
        android:translateY="15">
$androidLayerXml
    </group>
    <path
        android:fillColor="$debugBadgeHue"
        android:pathData="$debugBadgePath" />
</vector>
"@
$debugLauncherMonochrome = @"
<?xml version="1.0" encoding="utf-8"?>
<!-- Generated by tools/identity/build-identity.ps1. Debug launcher monochrome layer for API 33+ themed icons with the corner badge disc at (36.5, 36.5) dp, radius 4 dp. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <group
        android:scaleX="1.8333334"
        android:scaleY="1.8333334"
        android:translateX="32"
        android:translateY="32">
        <path
            android:fillColor="#FFFFFF"
            android:pathData="$monoMark" />
    </group>
    <path
        android:fillColor="#FFFFFF"
        android:pathData="$debugBadgePath" />
</vector>
"@
$launcherPlate = @"
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="ic_launcher_background">$plate</color>
</resources>
"@
foreach ($module in 'phone', 'wear') {
    Sync-IdentityText "$module/src/main/res/drawable/ic_launcher_foreground.xml" $launcher
    Sync-IdentityText "$module/src/main/res/drawable/ic_launcher_monochrome.xml" $releaseMonochrome
    Sync-IdentityText "$module/src/main/res/values/ic_launcher_background.xml" $launcherPlate
    Sync-IdentityText "$module/src/debug/res/drawable/ic_launcher_foreground.xml" $debugLauncherForeground
    Sync-IdentityText "$module/src/debug/res/drawable/ic_launcher_monochrome.xml" $debugLauncherMonochrome
}
Sync-IdentityText 'phone/src/main/res/drawable/ic_notification.xml' @"
<?xml version="1.0" encoding="utf-8"?>
<!-- Generated by tools/identity/build-identity.ps1. Clean app.info small silhouette; Android applies the notification tint. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24">
    <path
        android:fillColor="#FFFFFF"
        android:pathData="$monoMark" />
</vector>
"@
Sync-IdentityText 'site/assets/favicon.svg' @"
<svg xmlns="http://www.w3.org/2000/svg" width="40" height="40" viewBox="0 0 100 100">
  <circle cx="50" cy="50" r="50" fill="$plate"/>
$svgPathElements
</svg>
"@

# Android TV banner from the identity master: the 320 x 180 xhdpi launcher banner (DEVINF-0097) and the same layout
# at 1280 x 720 for the Play TV listing (DEVINF-0122).
function Sync-TvBanner {
    param([string]$RelativePath, [int]$Scale = 1)

    Add-Type -AssemblyName System.Drawing
    $targetPath = Join-Path $root $RelativePath
    $width = 320 * $Scale
    $height = 180 * $Scale
    $bmp = [Drawing.Bitmap]::new($width, $height, [Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [Drawing.Graphics]::FromImage($bmp)
    $renderLayers = [System.Collections.Generic.List[object]]::new()
    try {
        $g.SmoothingMode = [Drawing.Drawing2D.SmoothingMode]::AntiAlias
        $g.TextRenderingHint = [Drawing.Text.TextRenderingHint]::AntiAliasGridFit
        $g.Clear([Drawing.ColorTranslator]::FromHtml($masterData.Plate))
        foreach ($layer in $masterData.Layers) {
            $baseColor = [Drawing.ColorTranslator]::FromHtml($layer.Fill)
            $alphaByte = [int][Math]::Round([Math]::Max(0.0, [Math]::Min(1.0, $layer.Opacity)) * 255.0)
            $color = [Drawing.Color]::FromArgb($alphaByte, $baseColor.R, $baseColor.G, $baseColor.B)
            $path = New-IdentityGraphicsPath -PathData $layer.D -FillRule $layer.FillRule
            $brush = [Drawing.SolidBrush]::new($color)
            $renderLayers.Add([pscustomobject]@{ Path = $path; Brush = $brush })
        }
        $markSize = 128.0 * $Scale
        $markScale = [single]($markSize / [single]$masterData.Size)
        $state = $g.Save()
        try {
            $g.TranslateTransform([single](76.0 * $Scale - $markSize / 2.0), [single](90.0 * $Scale - $markSize / 2.0))
            $g.ScaleTransform($markScale, $markScale)
            foreach ($item in $renderLayers) { $g.FillPath($item.Brush, $item.Path) }
        }
        finally { $g.Restore($state) }
        $font = [Drawing.Font]::new('Segoe UI Semibold', 30 * $Scale, [Drawing.FontStyle]::Regular, [Drawing.GraphicsUnit]::Pixel)
        $format = [Drawing.StringFormat]::new()
        try {
            $format.LineAlignment = [Drawing.StringAlignment]::Center
            $g.DrawString('DeviceInfo', $font, [Drawing.Brushes]::White, [Drawing.RectangleF]::new(148 * $Scale, 0, 162 * $Scale, $height), $format)
        }
        finally { $format.Dispose(); $font.Dispose() }

        $getDigest = {
            param([Drawing.Bitmap]$Bitmap)
            $rect = [Drawing.Rectangle]::new(0, 0, $Bitmap.Width, $Bitmap.Height)
            $data = $Bitmap.LockBits($rect, [Drawing.Imaging.ImageLockMode]::ReadOnly, [Drawing.Imaging.PixelFormat]::Format32bppArgb)
            try {
                $len = [Math]::Abs($data.Stride) * $Bitmap.Height
                $buf = [byte[]]::new($len)
                [Runtime.InteropServices.Marshal]::Copy($data.Scan0, $buf, 0, $len)
                [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($buf))
            }
            finally { $Bitmap.UnlockBits($data) }
        }

        $wantDigest = & $getDigest $bmp
        if (Test-Path -LiteralPath $targetPath -PathType Leaf) {
            $existing = [Drawing.Bitmap]::new($targetPath)
            try {
                if ($existing.Width -eq $width -and $existing.Height -eq $height -and (& $getDigest $existing) -ieq $wantDigest) {
                    return
                }
            }
            finally { $existing.Dispose() }
        }
        if ($Check) { throw "$RelativePath differs from the identity render" }
        New-FileDoDirectory -Path (Split-Path -Parent $targetPath)
        $bmp.Save($targetPath, [Drawing.Imaging.ImageFormat]::Png)
    }
    finally {
        foreach ($item in $renderLayers) {
            if ($item.Path) { $item.Path.Dispose() }
            if ($item.Brush) { $item.Brush.Dispose() }
        }
        $g.Dispose()
        $bmp.Dispose()
    }
}
Sync-TvBanner 'phone/src/main/res/drawable-xhdpi/tv_banner.png'
Sync-TvBanner 'publishing/play/listing/tv-banner-1280x720.png' -Scale 4

$steps = @(
    'scripts/store/render-store-assets.ps1'
    'scripts/design/generate-splash-brand.ps1'
    'scripts/help/render-help.ps1'
)
$mode = @(if ($Check) { '-Check' })
foreach ($step in $steps) {
    & (Join-Path $PSHOME 'pwsh.exe') -NoProfile -File (Join-Path $root $step) @mode
    if ($LASTEXITCODE -ne 0) { throw "$step exited $LASTEXITCODE" }
}

$renditionHashIndex = [hashtable]::new([System.StringComparer]::OrdinalIgnoreCase)
foreach ($batchDir in @(
    'phone/src/main/res',
    'phone/src/debug/res',
    'wear/src/main/res',
    'wear/src/debug/res',
    'publishing/play/listing',
    'docs/github',
    'site/assets',
    'site/help',
    'phone/src/main/assets/help',
    'assets/identity/master'
)) {
    $dirFull = Join-Path $root $batchDir
    if (Test-Path -LiteralPath $dirFull -PathType Container) {
        $dirMap = Get-FileDoDirSha256Map -Path $dirFull
        foreach ($k in $dirMap.Keys) {
            if ([IO.Path]::IsPathRooted($k)) { $renditionHashIndex[$k] = $dirMap[$k] }
        }
    }
}

function New-Rendition {
    param([string]$Surface, [string]$Path, [int]$Width, [int]$Height)

    $row = [ordered]@{
        surface = $Surface
        path = $Path
        format = [IO.Path]::GetExtension($Path).TrimStart('.')
    }
    if ($Width) {
        $row.width = $Width
        $row.height = $Height
    }
    $full = [IO.Path]::GetFullPath((Join-Path $root $Path))
    $row.sha256 = if ($renditionHashIndex.ContainsKey($full)) { $renditionHashIndex[$full] } else { Get-FileDoSha256 -Path $full }
    $row
}

$splashDirs = @(
    Get-FileDoList -Path (Join-Path $root 'phone/src/main/res') -Directories -Name 'drawable*' -Depth 1 |
        Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName 'ic_splash_app_brand.xml') -PathType Leaf }
)
$splashNames = [System.Linq.Enumerable]::OrderBy(
    [string[]]@($splashDirs | ForEach-Object { $_.Name }),
    [Func[string, string]]{ param($n) if ($n -eq 'drawable') { '' } else { $n } },
    [StringComparer]::Ordinal
)
$splashRenditions = @(foreach ($dirName in $splashNames) {
    New-Rendition 'app.splash' "phone/src/main/res/$dirName/ic_splash_app_brand.xml"
})
if ($splashRenditions.Count -eq 0) { throw 'No ic_splash_app_brand.xml renditions found' }

$renditions = @(
    New-Rendition 'app.launcher' 'phone/src/main/res/drawable/ic_launcher_foreground.xml'
    New-Rendition 'app.launcher' 'phone/src/main/res/drawable/ic_launcher_monochrome.xml'
    New-Rendition 'app.launcher' 'phone/src/main/res/values/ic_launcher_background.xml'
    New-Rendition 'app.launcher' 'phone/src/debug/res/drawable/ic_launcher_foreground.xml'
    New-Rendition 'app.launcher' 'phone/src/debug/res/drawable/ic_launcher_monochrome.xml'
    New-Rendition 'app.launcher' 'phone/src/main/res/drawable-xhdpi/tv_banner.png' 320 180
    New-Rendition 'app.wear' 'wear/src/main/res/drawable/ic_launcher_foreground.xml'
    New-Rendition 'app.wear' 'wear/src/main/res/drawable/ic_launcher_monochrome.xml'
    New-Rendition 'app.wear' 'wear/src/main/res/values/ic_launcher_background.xml'
    New-Rendition 'app.wear' 'wear/src/debug/res/drawable/ic_launcher_foreground.xml'
    New-Rendition 'app.wear' 'wear/src/debug/res/drawable/ic_launcher_monochrome.xml'
    New-Rendition 'app.notification' 'phone/src/main/res/drawable/ic_notification.xml'
) + $splashRenditions + @(
    New-Rendition 'play.icon' 'publishing/play/listing/icon-512.png' 512 512
    New-Rendition 'play.feature-graphic' 'publishing/play/listing/feature-graphic-1024x500.png' 1024 500
    New-Rendition 'other.play-tv-banner' 'publishing/play/listing/tv-banner-1280x720.png' 1280 720
    New-Rendition 'github.social-preview' 'docs/github/social-preview-1280x640.png' 1280 640
    New-Rendition 'site.identity' 'site/assets/icon-512.png' 512 512
    New-Rendition 'hub.card' 'site/assets/icon-512.png' 512 512
    New-Rendition 'web.og-image' 'site/assets/social-card-1200x630.png' 1200 630
    New-Rendition 'web.favicon-svg' 'site/assets/favicon.svg'
    New-Rendition 'web.favicon-svg' 'site/help/deviceinfo-mark.svg'
    New-Rendition 'web.favicon-svg' 'phone/src/main/assets/help/deviceinfo-mark.svg'
    New-Rendition 'help.head' 'site/help/deviceinfo-mark.svg'
    New-Rendition 'help.head' 'phone/src/main/assets/help/deviceinfo-mark.svg'
)
$manifest = [ordered]@{
    schemaVersion = 1
    product = 'DeviceInfo'
    family = $null
    master = [ordered]@{
        svg = $master
        small = 'assets/identity/glyphs/app.info.svg'
        mono = 'assets/identity/glyphs/app.info.svg'
        background = $plate
        sha256 = $(
            $masterFull = [IO.Path]::GetFullPath((Join-Path $root $master))
            if ($renditionHashIndex.ContainsKey($masterFull)) { $renditionHashIndex[$masterFull] } else { Get-FileDoSha256 -Path $masterFull }
        )
    }
    generator = 'pwsh -NoProfile -File scripts/identity/build-identity.ps1'
    renditions = $renditions
}
Sync-IdentityText 'assets/identity/identity-manifest.json' ($manifest | ConvertTo-Json -Depth 5)
Write-Host "identity-build: PASS ($($renditions.Count) rendition rows)"
