#requires -Version 7.0
<#
.SYNOPSIS
    Renders the Google Play listing graphics of DeviceInfo from the identity master, or checks that the
    committed files are that render (-Check).

.DESCRIPTION
    publishing/play/listing/icon-512.png            512 x 512 listing icon (Play applies its own mask, so the square is full bleed)
    publishing/play/listing/feature-graphic-1024x500.png   1024 x 500 feature graphic
    site/assets/icon-512.png          the same icon, the link-preview image of the hosted privacy pages
    site/assets/social-card-1200x630.png   1200 x 630 link-preview card (og:image) of the landing pages (S0012)

    docs\github\social-preview-1280x640.png  1280 x 640 repository social preview

    The master supplies the layered emblem and plate. Needs Windows (System.Drawing). Re-run it after changing
    the master; the PNGs are render targets, never edited.

    -Check (S0036, DOC-INTERNAL-QUALITY rule 4) renders the five files into a scratch folder of the operating system
    and compares the decoded pixels of each render with the committed file. The pixels are compared, not the PNG
    bytes: System.Drawing saves through GDI+, a component of the Windows build, so an unchanged picture can come out
    with other bytes on another build. Both sides are decoded by the same decoder in the same run. The scratch folder
    is removed; the repository is only read.

.PARAMETER Root
    Repository root. Defaults to two levels above this script.

.PARAMETER Check
    Compares the committed files with a fresh render instead of writing them. Exit codes: 0 every file equals its
    render (PASS); 1 a file is missing, cannot be decoded or differs (FAIL); 2 the render could not run (COULD NOT
    VERIFY). The last line on stdout is the verdict: `store-graphics-check: PASS|FAIL|COULD NOT VERIFY (..)`.
#>
[CmdletBinding()]
param(
    [string]$Root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path,
    [switch]$Check
)

$ErrorActionPreference = 'Stop'
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'filedo-cli.ps1')
Add-Type -AssemblyName System.Drawing

# The five render targets, relative to the repository root. The site icon is a copy of the listing icon.
$targets = @(
    'publishing\play\listing\icon-512.png',
    'publishing\play\listing\feature-graphic-1024x500.png',
    'site\assets\social-card-1200x630.png',
    'site\assets\icon-512.png',
    'docs\github\social-preview-1280x640.png'
)

. (Join-Path $PSScriptRoot '../identity/_svg-path.ps1')

function Draw-Master {
    param([Drawing.Graphics]$G, [single]$cx, [single]$cy, [single]$size)

    $scale = [single]($size / $masterSize)
    $state = $G.Save()
    try {
        $G.TranslateTransform(($cx - $size / 2.0), ($cy - $size / 2.0))
        $G.ScaleTransform($scale, $scale)
        foreach ($layer in $masterRenderLayers) {
            $G.FillPath($layer.Brush, $layer.Path)
        }
    }
    finally { $G.Restore($state) }
}

function New-Canvas {
    param([int]$Width, [int]$Height)
    $bmp = New-Object System.Drawing.Bitmap($Width, $Height, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::AntiAliasGridFit
    $g.Clear($background)
    [pscustomobject]@{ Bitmap = $bmp; Graphics = $g }
}

function Save-StoreGraphics {
    param([string]$RenderRoot)

    $master = Join-Path $Root 'assets/identity/master/mark.svg'
    $masterData = Read-IdentityMaster $master
    $background = [Drawing.ColorTranslator]::FromHtml($masterData.Plate)
    $masterSize = [single]$masterData.Size
    $masterRenderLayers = [System.Collections.Generic.List[object]]::new()
    try {
        foreach ($layer in $masterData.Layers) {
            $baseColor = [Drawing.ColorTranslator]::FromHtml($layer.Fill)
            $alphaByte = [int][Math]::Round([Math]::Max(0.0, [Math]::Min(1.0, $layer.Opacity)) * 255.0)
            $color = [Drawing.Color]::FromArgb($alphaByte, $baseColor.R, $baseColor.G, $baseColor.B)
            $path = New-IdentityGraphicsPath -PathData $layer.D -FillRule $layer.FillRule
            $brush = [Drawing.SolidBrush]::new($color)
            $masterRenderLayers.Add([pscustomobject]@{ Path = $path; Brush = $brush })
        }
        Save-StoreCanvases -RenderRoot $RenderRoot
    }
    finally {
        foreach ($item in $masterRenderLayers) {
            if ($item.Path) { $item.Path.Dispose() }
            if ($item.Brush) { $item.Brush.Dispose() }
        }
    }
}

function Save-StoreCanvases {
    param([string]$RenderRoot)

    $outDir = Join-Path $RenderRoot 'publishing\play\listing'
    New-FileDoDirectory -Path $outDir

    # Listing icon: full-bleed 512 x 512 master render (Play applies its own mask).
    $icon = New-Canvas -Width 512 -Height 512
    Draw-Master -G $icon.Graphics -cx 256 -cy 256 -size 512
    $icon.Graphics.Dispose()
    $iconPath = Join-Path $outDir 'icon-512.png'
    $icon.Bitmap.Save($iconPath, [System.Drawing.Imaging.ImageFormat]::Png)
    $icon.Bitmap.Dispose()
    # The hosted pages use the same icon as their link-preview image (og:image).
    $siteAssets = Join-Path $RenderRoot 'site\assets'
    New-FileDoDirectory -Path $siteAssets
    Copy-FileDoItem -Source $iconPath -Destination (Join-Path $siteAssets 'icon-512.png') -Replace -Permanent

    # Feature graphic: the layered emblem on the left, the name on the right.
    $feature = New-Canvas -Width 1024 -Height 500
    Draw-Master -G $feature.Graphics -cx 250 -cy 250 -size 380
    $font = New-Object System.Drawing.Font('Segoe UI Semibold', 88, [System.Drawing.FontStyle]::Regular, [System.Drawing.GraphicsUnit]::Pixel)
    try {
        $format = New-Object System.Drawing.StringFormat
        $format.LineAlignment = [System.Drawing.StringAlignment]::Center
        $feature.Graphics.DrawString('DeviceInfo', $font, [System.Drawing.Brushes]::White, (New-Object System.Drawing.RectangleF(470, 0, 540, 500)), $format)
    }
    finally { $format.Dispose(); $font.Dispose() }
    $feature.Graphics.Dispose()
    $featurePath = Join-Path $outDir 'feature-graphic-1024x500.png'
    $feature.Bitmap.Save($featurePath, [System.Drawing.Imaging.ImageFormat]::Png)
    $feature.Bitmap.Dispose()

    Save-SocialCard -Path (Join-Path $siteAssets 'social-card-1200x630.png') -Width 1200 -Height 630
    Save-SocialCard -Path (Join-Path $RenderRoot 'docs/github/social-preview-1280x640.png') -Width 1280 -Height 640
}

function Save-SocialCard {
    param([string]$Path, [int]$Width, [int]$Height)

    New-FileDoDirectory -Path (Split-Path -Parent $Path)
    $social = New-Canvas -Width $Width -Height $Height
    $font = [Drawing.Font]::new('Segoe UI Semibold', 104, [Drawing.FontStyle]::Regular, [Drawing.GraphicsUnit]::Pixel)
    $format = [Drawing.StringFormat]::new()
    try {
        Draw-Master -G $social.Graphics -cx ($Width / 4) -cy ($Height / 2) -size 450
        $format.LineAlignment = [System.Drawing.StringAlignment]::Center
        $textX = $Width / 4 + 260
        $bounds = [Drawing.RectangleF]::new($textX, 0, ($Width - $textX - 20), $Height)
        $social.Graphics.DrawString('DeviceInfo', $font, [Drawing.Brushes]::White, $bounds, $format)
        $social.Bitmap.Save($Path, [System.Drawing.Imaging.ImageFormat]::Png)
    }
    finally {
        $format.Dispose()
        $font.Dispose()
        $social.Graphics.Dispose()
        $social.Bitmap.Dispose()
    }
}

# The decoded pixels of a PNG as 32-bit ARGB rows: the size and the SHA-256 of the rows. Both sides of a comparison
# are decoded by this same function in the same run, so only the pixels decide the result.
function Get-PixelDigest {
    param([string]$Path)
    $bmp = [System.Drawing.Bitmap]::new($Path)
    try {
        $rect = [System.Drawing.Rectangle]::new(0, 0, $bmp.Width, $bmp.Height)
        $data = $bmp.LockBits($rect, [System.Drawing.Imaging.ImageLockMode]::ReadOnly, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
        try {
            $length = [Math]::Abs($data.Stride) * $bmp.Height
            $pixels = [byte[]]::new($length)
            [System.Runtime.InteropServices.Marshal]::Copy($data.Scan0, $pixels, 0, $length)
            $sha = [System.BitConverter]::ToString([System.Security.Cryptography.SHA256]::HashData($pixels)).Replace('-', '').ToLowerInvariant()
            [pscustomobject]@{ Width = $bmp.Width; Height = $bmp.Height; Sha256 = $sha }
        }
        finally { $bmp.UnlockBits($data) }
    }
    finally { $bmp.Dispose() }
}

# Compares each committed target with its render. Returns the findings; an empty list means every target is equal.
function Compare-StoreGraphics {
    param([string]$CommittedRoot, [string]$RenderRoot)
    $findings = [System.Collections.Generic.List[string]]::new()
    foreach ($target in $targets) {
        $committed = Join-Path $CommittedRoot $target
        if (-not (Test-Path -LiteralPath $committed -PathType Leaf)) { $findings.Add("$target is missing"); continue }
        try { $have = Get-PixelDigest $committed }
        catch { $findings.Add("$target cannot be decoded: $($_.Exception.Message)"); continue }
        $want = Get-PixelDigest (Join-Path $RenderRoot $target)
        if ($have.Width -ne $want.Width -or $have.Height -ne $want.Height -or $have.Sha256 -ne $want.Sha256) {
            $findings.Add("$target differs from its render: committed $($have.Width) x $($have.Height) pixels $($have.Sha256.Substring(0, 12)), render $($want.Width) x $($want.Height) pixels $($want.Sha256.Substring(0, 12))")
            continue
        }
        Write-Host "PASS ${target}: $($have.Width) x $($have.Height), pixels equal"
    }
    return , $findings
}

if (-not $Check) {
    Save-StoreGraphics -RenderRoot $Root
    foreach ($target in $targets) {
        $path = Join-Path $Root $target
        $img = [System.Drawing.Image]::FromFile($path)
        Write-Host ("{0}: {1} x {2}, {3} bytes" -f $target, $img.Width, $img.Height, (Get-Item $path).Length)
        $img.Dispose()
    }
    return
}

# Check: the render goes to a scratch folder of the operating system; the repository is only read.
$scratch = Join-Path ([System.IO.Path]::GetTempPath()) ('deviceinfo-store-check-' + [guid]::NewGuid().ToString('N'))
$code = 0
try {
    Save-StoreGraphics -RenderRoot $scratch
    $findings = Compare-StoreGraphics -CommittedRoot $Root -RenderRoot $scratch
    if ($findings.Count -eq 0) {
        Write-Host "store-graphics-check: PASS ($($targets.Count) targets, pixels equal to the render)"
    }
    else {
        foreach ($finding in $findings) { Write-Host "FAIL $finding" }
        Write-Host "store-graphics-check: FAIL ($($findings.Count) of $($targets.Count) target(s) differ or are missing; re-run scripts/store/render-store-assets.ps1 on the owner's machine, never edit a PNG)"
        $code = 1
    }
}
catch {
    Write-Host "store-graphics-check: COULD NOT VERIFY (the render or the comparison could not run: $($_.Exception.Message))"
    $code = 2
}
finally {
    if (Test-Path -LiteralPath $scratch) { Remove-FileDoItem -Path $scratch -Permanent }
}
exit $code
