function Read-IdentityMark {
    param([string]$Path)

    [xml]$svg = [IO.File]::ReadAllText($Path)
    $paths = $svg.SelectNodes("/*[local-name()='svg']/*[local-name()='path']")
    if ($svg.DocumentElement.GetAttribute('viewBox') -cne '0 0 24 24' -or $paths.Count -ne 1 -or
        -not $paths[0].GetAttribute('d') -or $svg.SelectSingleNode('//*[@transform]')) {
        throw "Expected one untransformed path on the 24-unit identity grid in $Path"
    }
    $paths[0].GetAttribute('d')
}

function Read-IdentityMaster {
    param([string]$Path)

    $inv = [Globalization.CultureInfo]::InvariantCulture
    [xml]$svg = [IO.File]::ReadAllText($Path)
    $vb = $svg.DocumentElement.GetAttribute('viewBox')
    if ($vb -cnotmatch '^0 0 (\d+(?:\.\d+)?) \1$' -or $svg.SelectSingleNode('//*[@transform]')) {
        throw "Expected an untransformed square viewBox in $Path (got '$vb')"
    }
    $size = [double]::Parse($Matches[1], $inv)
    $rect = $svg.SelectSingleNode("/*[local-name()='svg']/*[local-name()='rect']")
    if ($null -eq $rect) {
        throw "Expected background <rect> in $Path"
    }
    $plate = $rect.GetAttribute('fill')
    if ($plate -cnotmatch '^#[0-9A-Fa-f]{6}$') {
        throw "Invalid master plate color '$plate' in $Path"
    }
    $pathNodes = $svg.SelectNodes("/*[local-name()='svg']/*[local-name()='path']")
    if ($null -eq $pathNodes -or $pathNodes.Count -lt 1) {
        throw "Expected at least one <path> layer in $Path"
    }
    $layers = [System.Collections.Generic.List[object]]::new()
    foreach ($node in $pathNodes) {
        $d = $node.GetAttribute('d')
        $fill = $node.GetAttribute('fill')
        if (-not $d -or -not $fill) {
            throw "Each master <path> must declare 'd' and 'fill' in $Path"
        }
        $opRaw = $node.GetAttribute('fill-opacity')
        $opacity = if ($opRaw) { [double]::Parse($opRaw, $inv) } else { 1.0 }
        $frRaw = $node.GetAttribute('fill-rule')
        $fillRule = if ($frRaw) { $frRaw } else { 'nonzero' }
        $layers.Add([pscustomobject]@{
            D        = $d
            Fill     = $fill
            Opacity  = $opacity
            FillRule = $fillRule
        })
    }
    [pscustomobject]@{
        Size   = $size
        Plate  = $plate
        Layers = @($layers)
    }
}

function Format-SvgNum {
    param([double]$Value)
    $Value.ToString('0.##', [Globalization.CultureInfo]::InvariantCulture)
}

function New-CirclePathData {
    param([double]$Cx, [double]$Cy, [double]$R)

    $k = 0.55228475 * $R
    $x0 = Format-SvgNum ($Cx - $R)
    $x1 = Format-SvgNum ($Cx + $R)
    $cxS = Format-SvgNum $Cx
    $y0 = Format-SvgNum ($Cy - $R)
    $y1 = Format-SvgNum ($Cy + $R)
    $cyS = Format-SvgNum $Cy
    $kx0 = Format-SvgNum ($Cx - $k)
    $kx1 = Format-SvgNum ($Cx + $k)
    $ky0 = Format-SvgNum ($Cy - $k)
    $ky1 = Format-SvgNum ($Cy + $k)
    "M$cxS $y0 C$kx1 $y0 $x1 $ky0 $x1 $cyS C$x1 $ky1 $kx1 $y1 $cxS $y1 C$kx0 $y1 $x0 $ky1 $x0 $cyS C$x0 $ky0 $kx0 $y0 $cxS $y0 Z"
}

function New-RingPathData {
    param([double]$Cx, [double]$Cy, [double]$OuterR, [double]$InnerR)

    $outer = New-CirclePathData -Cx $Cx -Cy $Cy -R $OuterR
    $inner = New-CirclePathData -Cx $Cx -Cy $Cy -R $InnerR
    "$outer $inner"
}

function New-RoundRectPathData {
    param([double]$X, [double]$Y, [double]$W, [double]$H, [double]$R)

    $r = [Math]::Min($R, [Math]::Min($W, $H) / 2.0)
    $x0 = Format-SvgNum $X
    $y0 = Format-SvgNum $Y
    $x1 = Format-SvgNum ($X + $W)
    $y1 = Format-SvgNum ($Y + $H)
    if ($r -le 0.01) {
        return "M$x0 $y0 H$x1 V$y1 H$x0 Z"
    }
    $k = 0.55228475 * $r
    $xr0 = Format-SvgNum ($X + $r)
    $xr1 = Format-SvgNum ($X + $W - $r)
    $yr0 = Format-SvgNum ($Y + $r)
    $yr1 = Format-SvgNum ($Y + $H - $r)
    $xc0 = Format-SvgNum ($X + $r - $k)
    $xc1 = Format-SvgNum ($X + $W - $r + $k)
    $yc0 = Format-SvgNum ($Y + $r - $k)
    $yc1 = Format-SvgNum ($Y + $H - $r + $k)
    "M$xr0 $y0 H$xr1 C$xc1 $y0 $x1 $yc0 $x1 $yr0 V$yr1 C$x1 $yc1 $xc1 $y1 $xr1 $y1 H$xr0 C$xc0 $y1 $x0 $yc1 $x0 $yr1 V$yr0 C$x0 $yc0 $xc0 $y0 $xr0 $y0 Z"
}

function New-RoundRectFramePathData {
    param(
        [double]$OuterX, [double]$OuterY, [double]$OuterW, [double]$OuterH, [double]$OuterR,
        [double]$InnerX, [double]$InnerY, [double]$InnerW, [double]$InnerH, [double]$InnerR
    )

    $outer = New-RoundRectPathData -X $OuterX -Y $OuterY -W $OuterW -H $OuterH -R $OuterR
    $inner = New-RoundRectPathData -X $InnerX -Y $InnerY -W $InnerW -H $InnerH -R $InnerR
    "$outer $inner"
}

function New-ArcBandPathData {
    param([double]$Cx, [double]$Cy, [double]$OuterR, [double]$InnerR, [double]$StartDeg, [double]$EndDeg)

    $toRad = [Math]::PI / 180.0
    $sweep = $EndDeg - $StartDeg
    $segs = [Math]::Max(1, [int][Math]::Ceiling([Math]::Abs($sweep) / 90.0))

    function Format-ArcSegments([double]$r, [double]$aStartDeg, [double]$aEndDeg) {
        $step = ($aEndDeg - $aStartDeg) / $segs
        $parts = [System.Collections.Generic.List[string]]::new()
        for ($i = 0; $i -lt $segs; $i++) {
            $a0 = ($aStartDeg + $i * $step) * $toRad
            $a1 = ($aStartDeg + ($i + 1) * $step) * $toRad
            $delta = $a1 - $a0
            $alpha = (4.0 / 3.0) * [Math]::Tan($delta / 4.0)
            $p0x = $Cx + $r * [Math]::Cos($a0)
            $p0y = $Cy + $r * [Math]::Sin($a0)
            $p3x = $Cx + $r * [Math]::Cos($a1)
            $p3y = $Cy + $r * [Math]::Sin($a1)
            $c1x = $p0x - $alpha * $r * [Math]::Sin($a0)
            $c1y = $p0y + $alpha * $r * [Math]::Cos($a0)
            $c2x = $p3x + $alpha * $r * [Math]::Sin($a1)
            $c2y = $p3y - $alpha * $r * [Math]::Cos($a1)
            $parts.Add("C$(Format-SvgNum $c1x) $(Format-SvgNum $c1y) $(Format-SvgNum $c2x) $(Format-SvgNum $c2y) $(Format-SvgNum $p3x) $(Format-SvgNum $p3y)")
        }
        $parts -join ' '
    }

    $oStartX = Format-SvgNum ($Cx + $OuterR * [Math]::Cos($StartDeg * $toRad))
    $oStartY = Format-SvgNum ($Cy + $OuterR * [Math]::Sin($StartDeg * $toRad))
    $iEndX = Format-SvgNum ($Cx + $InnerR * [Math]::Cos($EndDeg * $toRad))
    $iEndY = Format-SvgNum ($Cy + $InnerR * [Math]::Sin($EndDeg * $toRad))
    $outerArc = Format-ArcSegments $OuterR $StartDeg $EndDeg
    $innerArc = Format-ArcSegments $InnerR $EndDeg $StartDeg
    "M$oStartX $oStartY $outerArc L$iEndX $iEndY $innerArc Z"
}

function New-IdentityGraphicsPath {
    param([string]$PathData, [string]$FillRule = 'nonzero')

    $number = '[-+]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][-+]?\d+)?'
    $tokens = [regex]::Matches($PathData, "$number|[A-Za-z]|[^\s,]")
    $sizes = @{ M = 2; L = 2; H = 1; V = 1; C = 6; S = 4; Z = 0 }
    $culture = [Globalization.CultureInfo]::InvariantCulture
    $fillMode = if ($FillRule -ieq 'evenodd') { [Drawing.Drawing2D.FillMode]::Alternate } else { [Drawing.Drawing2D.FillMode]::Winding }
    $drawing = [Drawing.Drawing2D.GraphicsPath]::new($fillMode)
    $current = [Drawing.PointF]::Empty
    $start = $current
    $control = $null
    $command = ''
    try {
        for ($i = 0; $i -lt $tokens.Count;) {
            if ($tokens[$i].Value -cmatch '^[A-Za-z]$') {
                $command = $tokens[$i].Value
                $i++
            }
            $kind = $command.ToUpperInvariant()
            if (-not $sizes.ContainsKey($kind) -or $i + $sizes[$kind] -gt $tokens.Count) {
                throw "Unsupported or incomplete identity path command '$command'"
            }
            $x = 0
            $y = 0
            if ($command -ceq $command.ToLowerInvariant()) {
                $x = $current.X
                $y = $current.Y
            }
            $values = for ($j = 0; $j -lt $sizes[$kind]; $j++) {
                [single]::Parse($tokens[$i].Value, $culture)
                $i++
            }
            switch ($kind) {
                'M' {
                    $drawing.StartFigure()
                    $current = [Drawing.PointF]::new(($x + $values[0]), ($y + $values[1]))
                    $start = $current
                    $command = if ($command -ceq 'm') { 'l' } else { 'L' }
                }
                'Z' {
                    $drawing.CloseFigure()
                    $current = $start
                    $command = ''
                }
                { $_ -in 'L', 'H', 'V' } {
                    $end = switch ($kind) {
                        'L' { [Drawing.PointF]::new(($x + $values[0]), ($y + $values[1])) }
                        'H' { [Drawing.PointF]::new(($x + $values[0]), $current.Y) }
                        'V' { [Drawing.PointF]::new($current.X, ($y + $values[0])) }
                    }
                    $drawing.AddLine($current, $end)
                    $current = $end
                }
                { $_ -in 'C', 'S' } {
                    $first = $current
                    $index = 0
                    if ($kind -eq 'C') {
                        $first = [Drawing.PointF]::new(($x + $values[0]), ($y + $values[1]))
                        $index = 2
                    } elseif ($null -ne $control) {
                        $first = [Drawing.PointF]::new((2 * $current.X - $control.X), (2 * $current.Y - $control.Y))
                    }
                    $control = [Drawing.PointF]::new(($x + $values[$index]), ($y + $values[$index + 1]))
                    $end = [Drawing.PointF]::new(($x + $values[$index + 2]), ($y + $values[$index + 3]))
                    $drawing.AddBezier($current, $first, $control, $end)
                    $current = $end
                }
            }
            if ($kind -notin 'C', 'S') { $control = $null }
        }
        return , $drawing
    }
    catch {
        $drawing.Dispose()
        throw
    }
}
