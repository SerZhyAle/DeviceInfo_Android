#requires -Version 7.0
<#
Shared functions of the help screenshot tooling (S0032, CONTEXT-HELP rule 8 item 3, rule 14, section 4 rung 2):
the capture records, the hash of what a screenshot could show, the parser of an Android UI dump, the locator of one
element in it and the arithmetic of a marker. `render-help.ps1`, `check-help-captures.ps1`, `capture-help.ps1` and the
self-test dot-source it after `_help.ps1`; the functions that read UI strings call into `_help.ps1`. Not run on its own.
#>
Set-StrictMode -Version Latest
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'filedo-cli.ps1')

$script:CaptureThemes = @('dark', 'light')
$script:CapturesRelative = 'scripts/help/captures'
$script:CaptureRecordsRelative = 'scripts/help/captures/captures.json'
$script:CaptureBaselineRelative = 'scripts/help/captures/absent-baseline.json'
$script:CaptureRecipesRelative = 'scripts/help/capture-recipes.json'
# Half the width of a marker pin, as a percentage of the image width (help.css: 28 px on a frame of about 640 px).
$script:PinHalfPercent = 2.2
# Two themes of one layout must give the same pin; more than this many percent apart is a defect of the capture.
$script:PinThemeTolerance = 0.5

function Get-CaptureImageRelative {
    param([string] $HelpId, [string] $Locale, [string] $Theme, [string] $Shot = '')
    $suffix = if ($Shot -ne '') { "-$Shot" } else { '' }
    "$($script:CapturesRelative)/$HelpId/$Locale-$Theme$suffix.png"
}

# The further pictures of a page, in a recipe or in a record: the optional `shots` list (DEVINF-0090), nothing when the page
# has the one main picture. Wrap the call in @().
function Get-Shots {
    param([System.Collections.IDictionary] $Source)
    if ($Source.Contains('shots')) { $Source.shots }
}

function Get-FileSha256 {
    param([Parameter(Mandatory)][string] $Path)
    Get-FileDoSha256 -Path $Path
}

function Get-BytesSha256 {
    param([byte[]] $Bytes)
    [System.BitConverter]::ToString([System.Security.Cryptography.SHA256]::HashData($Bytes)).Replace('-', '').ToLowerInvariant()
}

# The records file, or $null when no capture has ever been recorded.
function Read-CaptureRecords {
    param([string] $Root)
    $path = Join-Path $Root $script:CaptureRecordsRelative
    if (-not (Test-FileDoPath -Path $path)) { return $null }
    Read-HelpJson $path
}

function Read-CaptureRecipes {
    param([string] $Root)
    Read-HelpJson (Join-Path $Root $script:CaptureRecipesRelative)
}

# Width and height of a PNG from its header, or $null when the bytes are not a PNG.
function Get-PngSize {
    param([byte[]] $Bytes)
    if ($Bytes.Length -lt 24) { return $null }
    $signature = @(137, 80, 78, 71, 13, 10, 26, 10)
    for ($i = 0; $i -lt 8; $i++) { if ($Bytes[$i] -ne $signature[$i]) { return $null } }
    $width = ([int]$Bytes[16] -shl 24) -bor ([int]$Bytes[17] -shl 16) -bor ([int]$Bytes[18] -shl 8) -bor [int]$Bytes[19]
    $height = ([int]$Bytes[20] -shl 24) -bor ([int]$Bytes[21] -shl 16) -bor ([int]$Bytes[22] -shl 8) -bor [int]$Bytes[23]
    @{ Width = $width; Height = $height }
}

# ----------------------------------------------------------------------------------------------- the input hash

$script:TextExtensions = @('.xml', '.kt', '.kts', '.json', '.txt', '.md')

function Get-NormalizedBytes {
    param([string] $Path)
    $bytes = (Read-FileDoBytes -Path $Path)
    if ([System.IO.Path]::GetExtension($Path).ToLowerInvariant() -notin $script:TextExtensions) { return , $bytes }
    # Latin-1 maps every byte to one character and back, so this drops byte 13 and nothing else, without a loop over the
    # bytes in the script (which took the gate past half a minute once the product had thirteen languages, DEVINF-0090).
    $latin1 = [System.Text.Encoding]::Latin1
    , $latin1.GetBytes($latin1.GetString($bytes).Replace("`r", ''))
}

# The files a capture of one page in one locale could show, and one hash over their paths and contents (CONTEXT-HELP 0.2
# item D). The recipe says which: `inputs.roots` are directories searched, `inputs.include` are regular expressions over
# the repository-relative path (forward slashes) in which {locale} is the capture's locale. The recipe file itself is an
# input, because what the driver does on the screen decides what the picture shows. Text files hash without carriage
# returns, so a checkout with other line endings gives the same hash.
function Get-CaptureInputHash {
    # -Cache: file hashes shared by the calls of one read-only pass, so a file common to the locales is read once.
    param([string] $Root, [hashtable] $Recipe, [string] $Locale, [hashtable] $Cache)
    $rootPrefix = $Root.TrimEnd('\', '/').Length + 1
    $regexes = @($Recipe.inputs.include | ForEach-Object { [regex]::new(([string]$_).Replace('{locale}', $Locale)) })
    $found = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
    foreach ($rootRelative in @($Recipe.inputs.roots)) {
        $dir = Join-Path $Root $rootRelative
        if (-not (Test-FileDoPath -Path $dir)) { continue }
        foreach ($file in @(Get-FileDoList -Path $dir)) {
            $relative = $file.FullName.Substring($rootPrefix).Replace('\', '/')
            foreach ($regex in $regexes) { if ($regex.IsMatch($relative)) { [void]$found.Add($relative); break } }
        }
    }
    if ($found.Count -eq 0) { throw "The capture inputs of the recipe match no file under $Root (roots: $(@($Recipe.inputs.roots) -join ', '))" }
    [void]$found.Add($script:CaptureRecipesRelative)
    $paths = [string[]]@($found)
    [Array]::Sort($paths, [StringComparer]::Ordinal)
    $lines = [System.Text.StringBuilder]::new()
    foreach ($relative in $paths) {
        $full = Join-Path $Root $relative
        $sha = if ($null -ne $Cache) { $Cache[$full] }
        if (-not $sha) {
            if (-not (Test-FileDoPath -Path $full)) { throw "A capture input is missing: $relative" }
            $sha = Get-BytesSha256 (Get-NormalizedBytes $full)
            if ($null -ne $Cache) { $Cache[$full] = $sha }
        }
        [void]$lines.Append($relative).Append('|').Append($sha).Append("`n")
    }
    @{ Hash = (Get-BytesSha256 ([System.Text.UTF8Encoding]::new($false).GetBytes($lines.ToString()))); Count = $paths.Count; Files = $paths }
}

# ----------------------------------------------------------------------------------------------- the UI dump

# The nodes of an `uiautomator dump`, in document order. Bounds are screen pixels: left, top, right, bottom.
function ConvertFrom-UiDump {
    param([Parameter(Mandatory)][string] $Xml)
    $start = $Xml.IndexOf('<?xml')
    if ($start -lt 0) { $start = $Xml.IndexOf('<hierarchy') }
    if ($start -lt 0) { throw 'The UI dump holds no hierarchy' }
    $end = $Xml.LastIndexOf('</hierarchy>')
    if ($end -lt 0) { throw 'The UI dump is cut short (no closing hierarchy)' }
    $document = [System.Xml.XmlDocument]::new()
    $document.LoadXml($Xml.Substring($start, $end + '</hierarchy>'.Length - $start))
    $nodes = [System.Collections.Generic.List[object]]::new()
    foreach ($node in $document.SelectNodes('//node')) {
        $bounds = @(0, 0, 0, 0)
        $m = [regex]::Match($node.GetAttribute('bounds'), '^\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]$')
        if ($m.Success) { $bounds = @(1..4 | ForEach-Object { [int]$m.Groups[$_].Value }) }
        $nodes.Add([pscustomobject]@{
                ResourceId  = $node.GetAttribute('resource-id')
                Text        = $node.GetAttribute('text')
                ContentDesc = $node.GetAttribute('content-desc')
                Clickable   = ($node.GetAttribute('clickable') -eq 'true')
                Bounds      = $bounds
            })
    }
    , $nodes.ToArray()
}

# A locator the driver can match, with the string references of the recipe turned into the texts of one locale:
#   id               a resource id (the package prefix is ignored)
#   textRef          the text of one UI string
#   textRefPrefix    the text of any UI string whose key starts with the prefix
#   textRefFormat    the text of one UI string with one number (%1$d) and a literal percent sign (%%), as a node text with a number in it
#   textRefAny       the text of any of the listed UI strings (a control whose name follows its state)
#   descPattern      a regular expression over the content description
#   rightOf          a clickable node in the row of the node with this resource id, starting at or after its right edge (a
#                    control with no id and a description the UI toolkit localizes, such as the overflow button)
# `nth` (default 0) picks the occurrence in view order; `clickable` (default any) narrows by the clickable flag.
function Resolve-Locator {
    param([string] $Root, [string] $Module, [string] $Locale, [hashtable] $Locator)
    $nth = if ($Locator.ContainsKey('nth')) { [int]$Locator.nth } else { 0 }
    $resolved = @{ Nth = $nth; Clickable = $null; Ids = @(); Texts = @(); DescPattern = $null; TextPattern = $null; RightOf = '' }
    if ($Locator.ContainsKey('clickable')) { $resolved.Clickable = [bool]$Locator.clickable }
    switch ([string]$Locator.by) {
        'id' { $resolved.Ids = @([string]$Locator.value) }
        'textRef' { $resolved.Texts = @(Resolve-StringRef -Root $Root -Module $Module -Locale $Locale -Key ([string]$Locator.value)) }
        'textRefPrefix' {
            $strings = (Get-ModuleStrings -Root $Root -Module $Module -Locale $Locale).Strings
            $resolved.Texts = @($strings.Keys | Where-Object { $_.StartsWith([string]$Locator.value) } | Sort-Object | ForEach-Object { $strings[$_] })
            if ($resolved.Texts.Count -eq 0) { throw "No $Module string of locale $Locale starts with '$($Locator.value)'" }
        }
        'textRefFormat' {
            # The format string is escaped first, so its own punctuation is literal; the escaped %1\$d becomes a number and %% a percent sign.
            $format = [string](Resolve-StringRef -Root $Root -Module $Module -Locale $Locale -Key ([string]$Locator.value))
            $body = [regex]::Escape($format) -replace '%1\\\$d', '\d+' -replace '%%', '%' -replace '\u00A0', '[ \u00A0]'
            $resolved.TextPattern = [regex]::new('^' + $body + '$')
        }
        'textRefAny' {
            $resolved.Texts = @($Locator.value | ForEach-Object { Resolve-StringRef -Root $Root -Module $Module -Locale $Locale -Key ([string]$_) })
            if ($resolved.Texts.Count -eq 0) { throw 'A textRefAny locator lists no string' }
        }
        'descPattern' { $resolved.DescPattern = [regex]::new([string]$Locator.value) }
        'rightOf' { $resolved.RightOf = [string]$Locator.value }
        default { throw "Unknown locator kind '$($Locator.by)'" }
    }
    $resolved
}

# Whether a node's bounds show something on a screen of the given size.
function Get-VisibleBounds {
    param([int[]] $Bounds, [int] $ScreenWidth, [int] $ScreenHeight)
    $l = [Math]::Max(0, $Bounds[0]); $t = [Math]::Max(0, $Bounds[1])
    $r = [Math]::Min($ScreenWidth, $Bounds[2]); $b = [Math]::Min($ScreenHeight, $Bounds[3])
    if ($r -le $l -or $b -le $t) { return $null }
    , @($l, $t, $r, $b)
}

function Test-UiNodeId {
    param([string] $ResourceId, [string] $Id)
    $ResourceId -eq $Id -or $ResourceId.EndsWith(":id/$Id", [StringComparison]::Ordinal)
}

# The node a resolved locator picks: the nth match in view order among the nodes that show on the screen, or $null.
function Find-UiNode {
    param([object[]] $Nodes, [hashtable] $Resolved, [int] $ScreenWidth, [int] $ScreenHeight)
    $anchor = $null
    if ($Resolved.RightOf -ne '') {
        $anchor = $Nodes | Where-Object { (Test-UiNodeId $_.ResourceId $Resolved.RightOf) -and $null -ne (Get-VisibleBounds -Bounds $_.Bounds -ScreenWidth $ScreenWidth -ScreenHeight $ScreenHeight) } | Select-Object -First 1
        if ($null -eq $anchor) { return $null }
    }
    $seen = 0
    foreach ($node in $Nodes) {
        if ($null -eq (Get-VisibleBounds -Bounds $node.Bounds -ScreenWidth $ScreenWidth -ScreenHeight $ScreenHeight)) { continue }
        if ($null -ne $Resolved.Clickable -and $node.Clickable -ne $Resolved.Clickable) { continue }
        $match = $false
        if ($Resolved.Ids.Count -gt 0) {
            foreach ($id in $Resolved.Ids) { if (Test-UiNodeId $node.ResourceId $id) { $match = $true } }
        }
        if ($null -ne $anchor -and $node.Clickable -and $node.Bounds[0] -ge $anchor.Bounds[2]) {
            $middle = ($node.Bounds[1] + $node.Bounds[3]) / 2
            if ($middle -ge $anchor.Bounds[1] -and $middle -le $anchor.Bounds[3]) { $match = $true }
        }
        if ($Resolved.Texts.Count -gt 0) {
            foreach ($text in $Resolved.Texts) {
                if ($node.Text.Trim() -ceq $text -or $node.ContentDesc.Trim() -ceq $text) { $match = $true }
                # A collapsible group header carries its row count after the title (COLLAPSIBLE-GROUP), "Device (7)".
                elseif ($node.Text.Trim() -cmatch ('^' + [regex]::Escape($text) + ' \(\d+\)$')) { $match = $true }
            }
        }
        if ($null -ne $Resolved.DescPattern -and $node.ContentDesc -ne '' -and $Resolved.DescPattern.IsMatch($node.ContentDesc)) { $match = $true }
        if ($null -ne $Resolved.TextPattern -and $Resolved.TextPattern.IsMatch($node.Text.Trim())) { $match = $true }
        if (-not $match) { continue }
        if ($seen -eq $Resolved.Nth) { return $node }
        $seen++
    }
    $null
}

# Whether any node of the dump carries the text of one of the strings (the proof that the screen is in the asked language).
function Test-UiDumpShowsText {
    param([object[]] $Nodes, [string[]] $Texts)
    foreach ($node in $Nodes) {
        foreach ($text in $Texts) { if ($node.Text.Trim() -ceq $text -or $node.ContentDesc.Trim() -ceq $text) { return $true } }
    }
    $false
}

# ----------------------------------------------------------------------------------------------- the marker

# Where a marker sits on the image, as percentages of the image: the vertical centre of the part, and horizontally its
# left edge plus half a pin or half the part's width, whichever is smaller. With -Before the pin stands left of the part
# (half a pin before its left edge, or -BeforeOffsetPercent when given and >= 0, never outside the image), so the title
# of a menu entry stays readable (DEVINF-0242). With -RightInsetPercent (0..100) the pin sits that many percent in from
# the part's right edge (clamped inside the part and frame, taking precedence over -Before), keeping leading icons and
# labels on full-width rows unobstructed (DEVINF-0147). $null when the part shows nothing.
function ConvertTo-PinPosition {
    param([int[]] $Bounds, [int] $ScreenWidth, [int] $ScreenHeight, [switch] $Before, [double] $RightInsetPercent = -1, [double] $BeforeOffsetPercent = -1)
    $visible = Get-VisibleBounds -Bounds $Bounds -ScreenWidth $ScreenWidth -ScreenHeight $ScreenHeight
    if ($null -eq $visible) { return $null }
    $widthPercent = ($visible[2] - $visible[0]) / $ScreenWidth * 100
    $left = $visible[0] / $ScreenWidth * 100
    $right = $visible[2] / $ScreenWidth * 100
    $x = if ($RightInsetPercent -ge 0) {
        $minX = $left + [Math]::Min($widthPercent / 2, $script:PinHalfPercent)
        [Math]::Max($minX, [Math]::Min(100 - $script:PinHalfPercent, $right - $RightInsetPercent))
    } elseif ($Before) {
        $offset = if ($BeforeOffsetPercent -ge 0) { $BeforeOffsetPercent } else { $script:PinHalfPercent }
        [Math]::Max($script:PinHalfPercent, $left - $offset)
    } else {
        $left + [Math]::Min($widthPercent / 2, $script:PinHalfPercent)
    }
    $y = ($visible[1] + $visible[3]) / 2 / $ScreenHeight * 100
    @{ x = [Math]::Round($x, 2); y = [Math]::Round($y, 2) }
}

# ----------------------------------------------------------------------------------------------- the records

# Copies one picture per theme into the captures folder; the hash of each, by theme.
function Copy-CaptureImages {
    param([string] $Root, [string] $HelpId, [string] $Locale, [System.Collections.IDictionary] $Themes, [string] $Shot = '')
    $hashes = @{}
    foreach ($theme in $Themes.Keys) {
        $destination = Join-Path $Root (Get-CaptureImageRelative -HelpId $HelpId -Locale $Locale -Theme $theme -Shot $Shot)
        $dir = Split-Path -Parent $destination
        New-FileDoDirectory -Path $dir
        Copy-FileDoItem -Source $Themes[$theme].Png -Destination $destination -Replace -Permanent
        $hashes[$theme] = Get-FileSha256 $destination
    }
    $hashes
}

# The pins of one captured picture, in the marker order of the page's elements.
function Get-PinsInMarkerOrder {
    param([object[]] $Elements, [System.Collections.IDictionary] $Pins)
    foreach ($id in $Elements) { if ($Pins.Contains($id)) { @{ id = [string]$id; x = $Pins[$id].x; y = $Pins[$id].y } } }
}

# The size, the image hashes and the pins of one picture of a record, each in the fixed key order of the file.
function ConvertTo-PictureRecord {
    param([System.Collections.IDictionary] $Picture)
    $images = [ordered]@{}
    foreach ($theme in $script:CaptureThemes) { if ($Picture.images.Contains($theme)) { $images[$theme] = [string]$Picture.images[$theme] } }
    @{
        Image  = [ordered]@{ width = [int]$Picture.image.width; height = [int]$Picture.image.height }
        Images = $images
        Pins   = @($Picture.pins | ForEach-Object { [ordered]@{ id = [string]$_.id; x = [double]$_.x; y = [double]$_.y } })
    }
}

# Writes what a successful capture run produced: the images into scripts/help/captures/<page>/ and one record per page and
# locale into captures.json, merged into the records already committed (a partial run keeps the others), every record
# rebuilt in one fixed key order so a rewrite shows only the real change in a diff. A result is a hashtable with PageId,
# Locale, Version, Device, Themes (theme -> @{ Png; Dimensions; Pins; Absent }), First (the first theme's entry, whose pins
# the page uses), Hash (the inputs hash taken before the run), Elements (the page's element ids in marker order) and, for a
# page with further pictures, Shots (each @{ Id; Themes (theme -> @{ Png; Dimensions; Pins }); First }). `Absent` of the
# main picture lists what it does not show; the record keeps as absent only what no picture shows.
function Save-CaptureResults {
    param([string] $Root, [object[]] $Results, [string] $Date)
    $existing = Read-CaptureRecords -Root $Root
    $store = @{}
    if ($null -ne $existing) {
        foreach ($pageId in $existing.records.Keys) {
            $store[$pageId] = @{}
            foreach ($locale in $existing.records[$pageId].Keys) { $store[$pageId][$locale] = $existing.records[$pageId][$locale] }
        }
    }
    foreach ($result in $Results) {
        $pageId = [string]$result.PageId
        $locale = [string]$result.Locale
        $elements = @($result.Elements)
        $shots = @(if ($result.ContainsKey('Shots')) {
                foreach ($shot in @($result.Shots)) {
                    @{
                        id     = [string]$shot.Id
                        image  = @{ width = $shot.First.Dimensions.Width; height = $shot.First.Dimensions.Height }
                        images = Copy-CaptureImages -Root $Root -HelpId $pageId -Locale $locale -Themes $shot.Themes -Shot $shot.Id
                        pins   = @(Get-PinsInMarkerOrder -Elements $elements -Pins $shot.First.Pins)
                    }
                }
            })
        $onShots = @($shots | ForEach-Object { $_.pins } | ForEach-Object { $_.id })
        if (-not $store.ContainsKey($pageId)) { $store[$pageId] = @{} }
        $store[$pageId][$locale] = @{
            version    = [string]$result.Version
            date       = $Date
            device     = [string]$result.Device
            themes     = @($result.Themes.Keys)
            image      = @{ width = $result.First.Dimensions.Width; height = $result.First.Dimensions.Height }
            images     = Copy-CaptureImages -Root $Root -HelpId $pageId -Locale $locale -Themes $result.Themes
            pins       = @(Get-PinsInMarkerOrder -Elements $elements -Pins $result.First.Pins)
            absent     = @($result.First.Absent | Where-Object { $_ -notin $onShots })
            inputsHash = [string]$result.Hash
        }
        if ($shots.Count -gt 0) { $store[$pageId][$locale].shots = $shots }
    }
    $pagesOut = [ordered]@{}
    foreach ($pageId in ($store.Keys | Sort-Object)) {
        $pagesOut[$pageId] = [ordered]@{}
        foreach ($locale in $script:HelpLocales) {
            if (-not $store[$pageId].ContainsKey($locale)) { continue }
            $r = $store[$pageId][$locale]
            $main = ConvertTo-PictureRecord $r
            $out = [ordered]@{
                version = [string]$r.version
                date    = [string]$r.date
                device  = [string]$r.device
                themes  = @($r.themes | ForEach-Object { [string]$_ })
                image   = $main.Image
                images  = $main.Images
                pins    = $main.Pins
            }
            $shots = @(foreach ($shot in @(Get-Shots $r)) {
                    $picture = ConvertTo-PictureRecord $shot
                    [ordered]@{ id = [string]$shot.id; image = $picture.Image; images = $picture.Images; pins = $picture.Pins }
                })
            if ($shots.Count -gt 0) { $out.shots = $shots }
            $out.absent = @($r.absent | ForEach-Object { [string]$_ })
            $out.inputsHash = [string]$r.inputsHash
            $pagesOut[$pageId][$locale] = $out
        }
    }
    $path = Join-Path $Root $script:CaptureRecordsRelative
    $dir = Split-Path -Parent $path
    New-FileDoDirectory -Path $dir
    $json = ([ordered]@{ schemaVersion = 1; records = $pagesOut } | ConvertTo-Json -Depth 10)
    Write-FileDoText -Path $path -Text ($json.Replace("`r`n", "`n") + "`n")
}

function Get-PageElementIds {
    param([hashtable] $Page)
    @($Page.elements | ForEach-Object { [string]$_.id })
}

# One picture of a record, the main one or a shot: an image per theme that is there, a PNG of the recorded size and
# unchanged since the capture, and every pin inside it.
function Test-CapturePicture {
    param([string] $Root, [string] $HelpId, [string] $Locale, [object[]] $Themes, [System.Collections.IDictionary] $Picture, [string] $Shot, [string] $Tag, [System.Collections.Generic.List[string]] $Problems)
    foreach ($theme in $Themes) {
        $relative = Get-CaptureImageRelative -HelpId $HelpId -Locale $Locale -Theme $theme -Shot $Shot
        $path = Join-Path $Root $relative
        if (-not (Test-FileDoPath -Path $path)) { $Problems.Add("$Tag has no image $relative"); continue }
        $bytes = (Read-FileDoBytes -Path $path)
        $size = Get-PngSize $bytes
        if ($null -eq $size) { $Problems.Add("$relative is not a PNG"); continue }
        if ($size.Width -ne [int]$Picture.image.width -or $size.Height -ne [int]$Picture.image.height) {
            $Problems.Add("$relative is $($size.Width)x$($size.Height), the record says $($Picture.image.width)x$($Picture.image.height)")
        }
        if (-not $Picture.images.Contains($theme) -or $Picture.images[$theme] -ne (Get-BytesSha256 $bytes)) {
            $Problems.Add("$relative differs from the hash of the record (the image was changed after the capture)")
        }
    }
    if ([int]$Picture.image.width -le 0 -or [int]$Picture.image.height -le 0) { $Problems.Add("$Tag image size is not positive") }
    foreach ($pin in $Picture.pins) {
        foreach ($axis in 'x', 'y') {
            if (-not $pin.Contains($axis) -or [double]$pin[$axis] -lt 0 -or [double]$pin[$axis] -gt 100) { $Problems.Add("$Tag pin '$($pin.id)' has $axis outside 0..100") }
        }
    }
}

# Everything the renderer and the gate rely on in the records file; the text of each refusal says what to fix. Records of a
# page the map does not have, or of a locale the product does not ship, are refused too.
function Test-CaptureRecords {
    param([string] $Root, [System.Collections.IDictionary] $Pages, [hashtable] $Records)
    $problems = [System.Collections.Generic.List[string]]::new()
    if (-not $Records.ContainsKey('schemaVersion') -or $Records.schemaVersion -ne 1) { $problems.Add("captures.json: schemaVersion is not 1"); return , $problems }
    if (-not $Records.ContainsKey('records')) { $problems.Add('captures.json has no records'); return , $problems }
    foreach ($helpId in $Records.records.Keys) {
        if (-not $Pages.Contains([string]$helpId)) { $problems.Add("captures.json: page '$helpId' is not in the help map"); continue }
        $elementIds = Get-PageElementIds $Pages[[string]$helpId]
        foreach ($locale in $Records.records[$helpId].Keys) {
            $tag = "captures.json $helpId/$locale"
            if ($locale -notin $script:HelpLocales) { $problems.Add("$tag`: '$locale' is not a shipped locale"); continue }
            $record = $Records.records[$helpId][$locale]
            foreach ($field in 'version', 'date', 'device', 'themes', 'image', 'images', 'pins', 'absent', 'inputsHash') {
                if (-not $record.ContainsKey($field)) { $problems.Add("$tag has no '$field'") }
            }
            if (@('version', 'date', 'device', 'themes', 'image', 'images', 'pins', 'absent', 'inputsHash' | Where-Object { -not $record.ContainsKey($_) }).Count -gt 0) { continue }
            if ([string]::IsNullOrWhiteSpace([string]$record.version)) { $problems.Add("$tag has an empty version") }
            if (([string]$record.date) -notmatch '^\d{4}-\d{2}-\d{2}$') { $problems.Add("$tag date '$($record.date)' is not a date") }
            if (([string]$record.inputsHash) -notmatch '^[0-9a-f]{64}$') { $problems.Add("$tag inputsHash is not a SHA-256") }
            $themes = @($record.themes)
            if ($themes.Count -eq 0 -or @($themes | Where-Object { $_ -notin $script:CaptureThemes }).Count -gt 0 -or @($themes | Select-Object -Unique).Count -ne $themes.Count) {
                $problems.Add("$tag themes '$($themes -join ',')' are not a non-empty set of dark and light")
            }
            Test-CapturePicture -Root $Root -HelpId $helpId -Locale $locale -Themes $themes -Picture $record -Shot '' -Tag $tag -Problems $problems
            $pinIds = @($record.pins | ForEach-Object { [string]$_.id })
            $shotIds = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
            foreach ($shot in @(Get-Shots $record)) {
                if ($shot -isnot [System.Collections.IDictionary] -or @('id', 'image', 'images', 'pins' | Where-Object { -not $shot.Contains($_) }).Count -gt 0) {
                    $problems.Add("$tag has a shot without an id, image, images or pins"); continue
                }
                $shotId = [string]$shot.id
                if ($shotId -cnotmatch '^[a-z][a-z0-9-]*$') { $problems.Add("$tag shot id '$shotId' is not kebab-case"); continue }
                if (-not $shotIds.Add($shotId)) { $problems.Add("$tag has the shot '$shotId' twice"); continue }
                Test-CapturePicture -Root $Root -HelpId $helpId -Locale $locale -Themes $themes -Picture $shot -Shot $shotId -Tag "$tag shot '$shotId'" -Problems $problems
                $pinIds += @($shot.pins | ForEach-Object { [string]$_.id })
            }
            $absentIds = @($record.absent | ForEach-Object { [string]$_ })
            foreach ($id in ($pinIds + $absentIds)) { if ($id -notin $elementIds) { $problems.Add("$tag names element '$id', which the page source does not have") } }
            if (@($pinIds | Select-Object -Unique).Count -ne $pinIds.Count) { $problems.Add("$tag pins an element twice") }
            foreach ($id in $pinIds) { if ($id -in $absentIds) { $problems.Add("$tag has '$id' both pinned and absent") } }
            foreach ($id in $elementIds) { if ($id -notin $pinIds -and $id -notin $absentIds) { $problems.Add("$tag neither pins nor records as absent the element '$id'") } }
        }
    }
    , $problems
}
