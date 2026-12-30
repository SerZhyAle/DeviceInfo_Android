# Draw the splash wordmark face from the checkout, even on a host without Manrope.
function Draw-IdentityWordmark {
    param([Drawing.Graphics]$Graphics, [Drawing.RectangleF]$Bounds, [single]$PixelSize)

    $fonts = [Drawing.Text.PrivateFontCollection]::new()
    $path = [Drawing.Drawing2D.GraphicsPath]::new()
    $format = [Drawing.StringFormat]::GenericTypographic
    $transform = [Drawing.Drawing2D.Matrix]::new()
    $family = $null
    try {
        $fonts.AddFontFile((Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../../assets/identity/font/Manrope-ExtraBold.ttf') -ErrorAction Stop).Path)
        $family = $fonts.Families[0]
        $path.AddString('DeviceInfo', $family, [int][Drawing.FontStyle]::Regular, $PixelSize, [Drawing.PointF]::Empty, $format)

        # Fit a single line by its ink bounds, independent of the font's side bearings.
        $ink = $path.GetBounds()
        $scale = [Math]::Min(1.0, $Bounds.Width / $ink.Width)
        $transform.Translate($Bounds.X - $ink.X * $scale, $Bounds.Y + $Bounds.Height / 2 - ($ink.Y + $ink.Height / 2) * $scale)
        $transform.Scale($scale, $scale)
        $path.Transform($transform)
        $Graphics.FillPath([Drawing.Brushes]::White, $path)
    }
    finally {
        $transform.Dispose()
        $format.Dispose()
        $path.Dispose()
        if ($family) { $family.Dispose() }
        $fonts.Dispose()
    }
}
