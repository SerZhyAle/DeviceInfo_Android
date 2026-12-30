#requires -Version 7.0
<#
.SYNOPSIS
    The screenshot generator of the help pages (S0032, CONTEXT-HELP rule 8 item 3 and rule 14): takes the real build on a
    device or an emulator, per page, per locale and per theme, and records the pictures and where each part of the screen is.

.DESCRIPTION
    For every page of the help map and every locale it installs the package, clears the app's data, sets the app's language
    and the night mode, starts the app, brings the screen into the state of the recipe, then takes a screenshot and a UI
    dump (`uiautomator dump`). The pin of each element comes from the bounds of its node in the dump, never from a person's
    pointer: the phone locators are the `view` ids of the help map, the watch locators are in capture-recipes.ps1's JSON.
    A recipe may declare further pictures (`shots`, DEVINF-0090: the phone's overflow menu), each taken the same way from a
    cleared state with its own steps, language proof, locators and permissions left revoked. An element is pinned on the
    first picture that shows it; a part no picture shows is recorded as absent (CONTEXT-HELP 0.2 item C).

    Each capture proves itself before it is kept (rule 14, a screenshot in another language is a defect):
      - the dump must show the text of the page's `languageProof` strings in the asked locale;
      - the mean brightness of the image must match the theme asked for;
      - the phone is not a watch and the watch is one, by `ro.build.characteristics`;
      - with two themes, the pins of the two must agree (a layout does not move with the theme).
    Nothing is written unless every requested capture passes; then the images and the records land in scripts/help/captures/
    (images scaled to at most scaleMaxWidth pixels of width) and `render-help.ps1` turns them into the pages.

    Demo content: the clean state of the system image (app data cleared, no account, nothing else changed but the recipe's
    steps). The build sentinel version is never recorded; -ProductVersion carries the version name of the pin.

    A device run: release tier, not between releases. It needs the packages built (`.\gradlew.bat :phone:assembleDebug
    :wear:assembleDebug`), a phone or emulator on API 33 or newer for the per-app language, and a Wear OS device for the watch.

.PARAMETER PhoneSerial
    adb serial of the phone or emulator (`adb devices`). Required for a phone page.

.PARAMETER WearSerial
    adb serial of the Wear OS device or emulator. Required for a watch page.

.PARAMETER ProductVersion
    The version name the pages are captured against (the pin's). Required while the installed build carries the sentinel.

.PARAMETER Page
    Only these help ids (default: every page). A partial run merges its records into the committed ones.

.PARAMETER Locale
    Only these locales (default: en, ru, uk).

.PARAMETER Adb
    Path of adb. Default: platform-tools of the sdk.dir in local.properties.

.PARAMETER NoInstall
    Do not install the packages; the ones on the device are captured.

.PARAMETER DryRun
    Touch no device: print what would be captured, the locators, the packages and the input hashes, and exit.

.NOTES
    Exit codes: 0 captured (or a dry run that holds together); 1 the run was refused or a capture failed its own proof
    (a missing serial, a device that does not match the page, an app language that did not take, a wrong theme, a recipe
    that is incomplete), and nothing was written; 2 the tool could not run (a missing file, an unreadable source).
#>
[CmdletBinding(PositionalBinding = $false)]
param(
    [string] $Root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path,
    [string] $PhoneSerial = '',
    [string] $WearSerial = '',
    [string] $ProductVersion = '',
    [string[]] $Page = @(),
    [string[]] $Locale = @(),
    [string] $Adb = '',
    [switch] $NoInstall,
    [switch] $DryRun
)

$ErrorActionPreference = 'Stop'
$script:failed = $false
trap {
    Write-Host "capture-help: could not run: $($_.Exception.Message)" -ForegroundColor Red
    exit 2
}

. (Join-Path $PSScriptRoot '_help.ps1')

# The pause between two looks at the screen; a self-test declares its own Wait-WalkPause before it calls this script.
if (-not (Get-Command Wait-WalkPause -ErrorAction SilentlyContinue)) {
    function Wait-WalkPause { Wait-FileDoDuration -Duration '1s' }
}

$map = Get-HelpMap -Root $Root
$pages = Get-HelpPageSources -Root $Root -Map $map
$recipes = Read-CaptureRecipes -Root $Root
$locales = @(if ($Locale.Count -gt 0) { $Locale } else { $script:HelpLocales })
foreach ($l in $locales) { if ($l -notin $script:HelpLocales) { throw "Locale '$l' is not shipped (en, ru, uk)" } }
$selected = @(if ($Page.Count -gt 0) { $Page } else { $pages.Keys })
foreach ($p in $selected) { if (-not $pages.Contains($p)) { throw "Page '$p' is not in the help map" } }

$mapRows = @{}
foreach ($row in $map.surfaces) { if ($row.ContainsKey('help')) { $mapRows[[string]$row.help] = $row } }

# The locator of every element of a page: the recipe's own, else the view id of the map's element row (phone).
function Get-ElementLocators {
    param([hashtable] $PageSource, [hashtable] $Recipe, [hashtable] $MapRow)
    $locators = [ordered]@{}
    foreach ($element in $PageSource.elements) {
        $id = [string]$element.id
        $locators[$id] = $null
        if ($Recipe.locate.ContainsKey($id)) { $locators[$id] = $Recipe.locate[$id]; continue }
        if ($MapRow.ContainsKey('elements')) {
            foreach ($mapElement in $MapRow.elements) {
                if ([string]$mapElement.id -eq $id) { $locators[$id] = @{ by = 'id'; value = [string]$mapElement.view } }
            }
        }
    }
    $locators
}

# Validates a recipe-level or shot-level pinRightInset object (DEVINF-0147, DEVINF-0242).
function Test-PinRightInset {
    param([object] $Map, [string[]] $AllowedIds, [string[]] $PageElementIds, [string] $OwnerTag, [System.Collections.Generic.List[string]] $Problems)
    if ($Map -isnot [System.Collections.IDictionary]) {
        $Problems.Add("$OwnerTag pinRightInset must be an object mapping element id to percent")
        return
    }
    foreach ($key in $Map.Keys) {
        $inset = $Map[$key]
        if ($key -notin $PageElementIds) { $Problems.Add("$OwnerTag pinRightInset names '$key', which is not an element of the page") }
        elseif ($null -ne $AllowedIds -and $key -notin $AllowedIds) { $Problems.Add("$OwnerTag pinRightInset names '$key', which the shot does not locate") }
        elseif (($inset -is [bool]) -or ($inset -isnot [ValueType]) -or [double]$inset -lt 0 -or [double]$inset -gt 100) { $Problems.Add("$OwnerTag pinRightInset for '$key' must be a number in 0..100") }
    }
}

# The further pictures of a recipe, checked: each has a name of its own, steps, a language proof and locators of elements
# of the page.
function Get-RecipeShots {
    param([hashtable] $Recipe, [string] $PageId, [string[]] $ElementIds, [System.Collections.Generic.List[string]] $Problems)
    $names = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
    foreach ($shot in @(Get-Shots $Recipe)) {
        $id = [string]$shot['id']
        $tag = "shot '$id' of page '$PageId'"
        if ($id -cnotmatch '^[a-z][a-z0-9-]*$' -or -not $names.Add($id)) { $Problems.Add("$tag has no kebab-case id of its own"); continue }
        if (-not ($shot.ContainsKey('steps') -and $shot.ContainsKey('languageProof') -and $shot.ContainsKey('locate'))) { $Problems.Add("$tag needs steps, languageProof and locate"); continue }
        if ($shot.ContainsKey('pin') -and $shot.pin -ne 'before') { $Problems.Add("$tag has the unknown pin placement '$($shot.pin)'") }
        foreach ($element in $shot.locate.Keys) {
            if ($element -notin $ElementIds) { $Problems.Add("$tag locates '$element', which is not an element of the page") }
        }
        if ($shot.ContainsKey('pinRightInset')) {
            Test-PinRightInset -Map $shot.pinRightInset -AllowedIds @($shot.locate.Keys) -PageElementIds $ElementIds -OwnerTag $tag -Problems $Problems
        }
        if ($shot.ContainsKey('pinBeforeOffset')) {
            if (-not ($shot.ContainsKey('pin') -and $shot['pin'] -eq 'before')) { $Problems.Add("$tag pinBeforeOffset requires pin 'before'") }
            elseif (($shot.pinBeforeOffset -is [bool]) -or ($shot.pinBeforeOffset -isnot [ValueType]) -or [double]$shot.pinBeforeOffset -lt 0 -or [double]$shot.pinBeforeOffset -gt 100) {
                $Problems.Add("$tag pinBeforeOffset must be a number in 0..100")
            }
        }
        $shot
    }
}

# ------------------------------------------------------------------------------------------------ the plan
$plan = [System.Collections.Generic.List[hashtable]]::new()
$inputCache = @{}
$incomplete = [System.Collections.Generic.List[string]]::new()
foreach ($pageId in $selected) {
    $recipe = $recipes.pages[[string]$pageId]
    if ($null -eq $recipe) { throw "capture-recipes.json has no recipe for page '$pageId'" }
    $source = $pages[$pageId]
    $elementIds = Get-PageElementIds $source
    $locators = Get-ElementLocators -PageSource $source -Recipe $recipe -MapRow $mapRows[$pageId]
    $shots = @(Get-RecipeShots -Recipe $recipe -PageId $pageId -ElementIds $elementIds -Problems $incomplete)
    if ($recipe.ContainsKey('pinRightInset')) {
        Test-PinRightInset -Map $recipe.pinRightInset -AllowedIds $null -PageElementIds $elementIds -OwnerTag "page '$pageId'" -Problems $incomplete
    }
    foreach ($id in $locators.Keys) {
        if ($null -eq $locators[$id] -and @($shots | Where-Object { $_.locate.ContainsKey($id) }).Count -eq 0) { $incomplete.Add("page '$pageId' element '$id' has no locator (no recipe entry and no view in the help map)") }
    }
    $apk = Join-Path $Root ([string]$recipe.apk)
    $hashes = @{}
    foreach ($l in $locales) { $hashes[$l] = Get-CaptureInputHash -Root $Root -Recipe $recipe -Locale $l -Cache $inputCache }
    $plan.Add(@{ PageId = $pageId; Recipe = $recipe; Source = $source; Locators = $locators; Shots = $shots; Apk = $apk; Hashes = $hashes })
}

# Resolves every locator and proof string of a planned page in one locale, so a wrong key fails before a device is touched.
function Test-ItemStrings {
    param([hashtable] $Item, [string] $Locale)
    $recipe = $Item.Recipe
    $locators = @($Item.Locators.Values) + @($Item.Shots | ForEach-Object { $_.locate.Values })
    foreach ($picture in @($recipe) + @($Item.Shots)) {
        $locators += @($picture.steps | ForEach-Object { $_.find; if ($_.ContainsKey('unless')) { $_.unless } })
    }
    foreach ($locator in $locators) {
        if ($null -ne $locator) { [void](Resolve-Locator -Root $Root -Module $recipe.module -Locale $Locale -Locator $locator) }
    }
    $keys = @($recipe.languageProof) + @($Item.Shots | ForEach-Object { $_.languageProof; if ($_.ContainsKey('launchProof')) { $_.launchProof } })
    foreach ($key in $keys) { [void](Resolve-StringRef -Root $Root -Module $recipe.module -Locale $Locale -Key ([string]$key)) }
}

if ($DryRun) {
    foreach ($item in $plan) {
        $recipe = $item.Recipe
        Write-Host "page $($item.PageId): module $($recipe.module), package $($recipe.package), profile $($recipe.deviceProfile), themes $(@($recipe.themes) -join '+'), locales $($locales -join '+')"
        Write-Host "  package file: $($recipe.apk) ($(if (Test-FileDoPath -Path $item.Apk) { 'present, ' + (Get-FileDoFileInfo -Path $item.Apk).LastWriteTime.ToString('yyyy-MM-dd HH:mm') } else { 'not built yet' }))"
        foreach ($l in $locales) { Write-Host "  inputs $l`: $($item.Hashes[$l].Count) files, hash $($item.Hashes[$l].Hash.Substring(0, 16))" }
        foreach ($id in $item.Locators.Keys) {
            $loc = $item.Locators[$id]
            Write-Host "  element $id`: $(if ($null -eq $loc) { '(none)' } else { $loc.by + ' ' + $loc.value })"
        }
        foreach ($shot in $item.Shots) {
            Write-Host "  shot $($shot.id): $(@($shot.steps).Count) step(s), proof $(@($shot.languageProof) -join '+')$(if ($shot.ContainsKey('revoke')) { ', revoked ' + (@($shot.revoke) -join ' ') })"
            foreach ($id in $shot.locate.Keys) { Write-Host "    element $id`: $($shot.locate[$id].by) $(@($shot.locate[$id].value) -join '+')" }
        }
        foreach ($l in $locales) { Test-ItemStrings -Item $item -Locale $l }
    }
    foreach ($line in $incomplete) { Write-Host "incomplete: $line" -ForegroundColor Red }
    if ($incomplete.Count -gt 0) { Write-Host "capture-help: FAIL dry run ($($incomplete.Count) recipe problem(s))"; exit 1 }
    Write-Host "capture-help: DRY RUN ok ($($plan.Count) page(s), $($locales.Count) locale(s); no device touched)"
    exit 0
}

if ($incomplete.Count -gt 0) {
    foreach ($line in $incomplete) { Write-Host "incomplete: $line" -ForegroundColor Red }
    Write-Host "capture-help: FAIL ($($incomplete.Count) recipe problem(s))"
    exit 1
}

# ------------------------------------------------------------------------------------------------ the device
if ($Adb -eq '') {
    $properties = Join-Path $Root 'local.properties'
    if (-not (Test-FileDoPath -Path $properties)) { throw 'No -Adb and no local.properties with sdk.dir' }
    $line = Read-FileDoLines -Path $properties | Where-Object { $_ -match '^\s*sdk\.dir\s*=' } | Select-Object -First 1
    if (-not $line) { throw 'local.properties has no sdk.dir' }
    $sdk = ([regex]::Replace(($line -split '=', 2)[1].Trim(), '\\(.)', '$1'))
    $Adb = Join-Path $sdk 'platform-tools/adb.exe'
}
if (-not (Test-FileDoPath -Path $Adb)) { throw "adb not found at $Adb" }
Add-Type -AssemblyName System.Drawing

function Invoke-Adb {
    param([string] $Serial, [string[]] $Arguments, [switch] $AllowFail)
    $output = & $Adb -s $Serial @Arguments 2>&1
    if ($LASTEXITCODE -ne 0 -and -not $AllowFail) { throw "adb -s $Serial $($Arguments -join ' ') failed with $LASTEXITCODE`: $(($output | Out-String).Trim())" }
    ($output | Out-String)
}

$scratch = Join-Path $Root 'temp/S0032/capture'
if (Test-FileDoPath -Path $scratch) { Remove-FileDoItem -Path $scratch -Permanent }
New-FileDoDirectory -Path $scratch

function Get-DeviceDump {
    param([string] $Serial, [string] $Name)
    # uiautomator refuses a dump while the screen animates ("could not get idle state") or returns a null root node
    # ("null root node returned by UiTestAutomationBridge"), on some images with exit 0 and no file: try the whole step
    # again, carry uiautomator's output into the error, and never read the dump of an earlier screen.
    $local = Join-Path $scratch "$Name.xml"
    for ($try = 1; $true; $try++) {
        $dumpOutput = ''
        $dumpExit = 0
        try {
            [void](Invoke-Adb $Serial @('shell', 'rm', '-f', '/sdcard/deviceinfo-help-dump.xml'))
            $dumpOutput = (Invoke-Adb $Serial @('shell', 'uiautomator', 'dump', '/sdcard/deviceinfo-help-dump.xml') -AllowFail).Trim()
            $dumpExit = $LASTEXITCODE
            if ($dumpExit -ne 0 -or $dumpOutput -match '(?m)(^|\s)ERROR:') {
                $said = if ($dumpOutput -ne '') { $dumpOutput } else { '<no output>' }
                throw "uiautomator dump failed for '$Name' (exit $dumpExit): $said"
            }
            [void](Invoke-Adb $Serial @('pull', '/sdcard/deviceinfo-help-dump.xml', $local))
            return , (ConvertFrom-UiDump -Xml ((Read-FileDoText -Path $local)))
        } catch {
            $detail = $_.Exception.Message
            if ($dumpOutput -ne '' -and -not $detail.Contains($dumpOutput)) {
                $detail = "$detail (uiautomator dump exit $dumpExit`: $dumpOutput)"
            } elseif ($dumpOutput -eq '' -and $detail -notmatch 'uiautomator dump') {
                $detail = "$detail (uiautomator dump exit $dumpExit printed nothing)"
            }
            if ($try -ge 6) { throw $detail }
            Wait-WalkPause
        }
    }
}

function Get-SettledDump {
    param([string] $Serial, [string] $Name)
    # Report rows fade in after the title is drawn, and a dump taken meanwhile omits the ones not yet visible, so a tap
    # would land on another section: two equal dumps in a row mean the screen has settled.
    $previous = $null
    for ($attempt = 1; $attempt -le 10; $attempt++) {
        $nodes = Get-DeviceDump $Serial $Name
        $text = (Read-FileDoText -Path (Join-Path $scratch "$Name.xml"))
        if ($text -ceq $previous) { return , $nodes }
        $previous = $text
        Wait-WalkPause
    }
    throw "The screen of '$Serial' never settled ($Name)"
}

function Get-MeanBrightness {
    param([string] $PngPath)
    $bitmap = [System.Drawing.Bitmap]::new($PngPath)
    try {
        $sum = 0.0; $count = 0
        for ($i = 0; $i -lt 24; $i++) {
            for ($j = 0; $j -lt 24; $j++) {
                $c = $bitmap.GetPixel([int](($i + 0.5) * $bitmap.Width / 24), [int](($j + 0.5) * $bitmap.Height / 24))
                $sum += (0.299 * $c.R + 0.587 * $c.G + 0.114 * $c.B) / 255; $count++
            }
        }
        $sum / $count
    } finally { $bitmap.Dispose() }
}

function Save-ScaledPng {
    param([string] $From, [string] $To, [int] $MaxWidth)
    $source = [System.Drawing.Bitmap]::new($From)
    try {
        $width = [Math]::Min($MaxWidth, $source.Width)
        $height = [int][Math]::Round($source.Height * $width / $source.Width)
        $target = [System.Drawing.Bitmap]::new($width, $height)
        try {
            $graphics = [System.Drawing.Graphics]::FromImage($target)
            try {
                $graphics.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
                $graphics.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::HighQuality
                $graphics.DrawImage($source, 0, 0, $width, $height)
            } finally { $graphics.Dispose() }
            $target.Save($To, [System.Drawing.Imaging.ImageFormat]::Png)
        } finally { $target.Dispose() }
        @{ Width = $width; Height = $height }
    } finally { $source.Dispose() }
}

# One picture: the app from a cleared state in the asked locale and theme, brought to the picture's state by its steps, then
# the screenshot and the dump of what it shows, both proved. The main picture is described by the recipe itself, a further
# one by its shot.
function Get-Picture {
    param([string] $Serial, [hashtable] $Recipe, [hashtable] $Picture, [string] $Locale, [string] $Theme, [string] $Tag, [string] $Stem, [int] $ScreenWidth, [int] $ScreenHeight)
    $package = [string]$Recipe.package
    $revoked = @(if ($Picture.ContainsKey('revoke')) { $Picture.revoke })
    [void](Invoke-Adb $Serial @('shell', 'am', 'force-stop', $package) -AllowFail)
    [void](Invoke-Adb $Serial @('shell', 'pm', 'clear', $package))
    # pm clear revokes the runtime grants of install -g, and the phone's notification explanation (S0011) would then cover
    # the screen; demo content is the app as used, so the grant is restored unless the picture is of the state without it.
    # The watch declares no such permission, hence AllowFail.
    if ('android.permission.POST_NOTIFICATIONS' -notin $revoked) { [void](Invoke-Adb $Serial @('shell', 'pm', 'grant', $package, 'android.permission.POST_NOTIFICATIONS') -AllowFail) }
    foreach ($permission in $revoked) { [void](Invoke-Adb $Serial @('shell', 'pm', 'revoke', $package, [string]$permission) -AllowFail) }
    [void](Invoke-Adb $Serial @('shell', 'cmd', 'locale', 'set-app-locales', $package, '--locales', $Locale))
    $applied = Invoke-Adb $Serial @('shell', 'cmd', 'locale', 'get-app-locales', $package)
    if ($applied -notmatch "\[\s*$Locale\b") { throw "$Tag`: the app language did not take effect (get-app-locales: $($applied.Trim()))" }
    if ($Recipe.themes.Count -gt 1) { [void](Invoke-Adb $Serial @('shell', 'cmd', 'uimode', 'night', $(if ($Theme -eq 'dark') { 'yes' } else { 'no' }))) }
    [void](Invoke-Adb $Serial @('shell', 'monkey', '-p', $package, '-c', 'android.intent.category.LAUNCHER', '1'))

    $launchKeys = if ($Picture.ContainsKey('launchProof')) { $Picture.launchProof } else { $Recipe.languageProof }
    $launchProof = @($launchKeys | ForEach-Object { Resolve-StringRef -Root $Root -Module $Recipe.module -Locale $Locale -Key ([string]$_) })
    $nodes = $null
    for ($attempt = 1; $attempt -le 10; $attempt++) {
        Wait-WalkPause
        $nodes = Get-DeviceDump $Serial "$Stem-start"
        if (Test-UiDumpShowsText -Nodes $nodes -Texts $launchProof) { break }
        $nodes = $null
    }
    if ($null -eq $nodes) { throw "$Tag`: the screen never showed the $Locale text '$($launchProof -join "' or '")' (is the app language applied, did the app start?)" }

    $stepIndex = 0
    foreach ($step in @($Picture.steps)) {
        $stepIndex++
        if ($step.op -ne 'tap') { throw "$Tag step $stepIndex`: unknown step '$($step.op)'" }
        $stepTag = "$Tag step $stepIndex ($($step.op) $($step.find.by) $(@($step.find.value) -join '+'))"
        # The language proof is met by the title and the search hint, which are drawn before the report is
        # gathered, so the step waits for its target (or for the state that makes it needless).
        $skip = $false
        $target = $null
        try {
            $nodes = Get-SettledDump $Serial "$Stem-step$stepIndex-settle"
            for ($attempt = 1; $attempt -le 10; $attempt++) {
                if ($step.ContainsKey('unless')) {
                    $unless = Resolve-Locator -Root $Root -Module $Recipe.module -Locale $Locale -Locator $step.unless
                    if ($null -ne (Find-UiNode -Nodes $nodes -Resolved $unless -ScreenWidth $ScreenWidth -ScreenHeight $ScreenHeight)) { $skip = $true; break }
                }
                $target = Find-UiNode -Nodes $nodes -Resolved (Resolve-Locator -Root $Root -Module $Recipe.module -Locale $Locale -Locator $step.find) -ScreenWidth $ScreenWidth -ScreenHeight $ScreenHeight
                if ($null -ne $target) { break }
                Wait-WalkPause
                $nodes = Get-SettledDump $Serial "$Stem-step$stepIndex-wait"
            }
            if ($skip) { continue }
            if ($null -eq $target) { throw 'target is not on the screen' }
            $cx = [int](($target.Bounds[0] + $target.Bounds[2]) / 2); $cy = [int](($target.Bounds[1] + $target.Bounds[3]) / 2)
            [void](Invoke-Adb $Serial @('shell', 'input', 'tap', "$cx", "$cy"))
            Wait-WalkPause
            $nodes = Get-SettledDump $Serial "$Stem-step$stepIndex-after"
        } catch {
            throw "$stepTag`: $($_.Exception.Message)"
        }
    }

    [void](Get-SettledDump $Serial "$Stem-shot")
    [void](Invoke-Adb $Serial @('shell', 'screencap', '-p', '/sdcard/deviceinfo-help-shot.png'))
    $rawPng = Join-Path $scratch "$Stem-raw.png"
    [void](Invoke-Adb $Serial @('pull', '/sdcard/deviceinfo-help-shot.png', $rawPng))
    $nodes = Get-DeviceDump $Serial "$Stem-final"
    $proof = @($Picture.languageProof | ForEach-Object { Resolve-StringRef -Root $Root -Module $Recipe.module -Locale $Locale -Key ([string]$_) })
    if (-not (Test-UiDumpShowsText -Nodes $nodes -Texts $proof)) { throw "$Tag`: the final screen does not show the $Locale text '$($proof -join "' or '")'" }

    if ($Recipe.themes.Count -gt 1) {
        $brightness = Get-MeanBrightness $rawPng
        if ($Theme -eq 'dark' -and $brightness -ge 0.35) { throw "$Tag`: asked for the dark theme, the image is bright (mean $([Math]::Round($brightness, 2)))" }
        if ($Theme -eq 'light' -and $brightness -le 0.6) { throw "$Tag`: asked for the light theme, the image is dark (mean $([Math]::Round($brightness, 2)))" }
    }
    @{ Raw = $rawPng; Nodes = $nodes }
}

# The pin of every listed element the picture shows, in the order of the ids.
function Get-Pins {
    param([string[]] $Ids, [System.Collections.IDictionary] $Locators, [object[]] $Nodes, [string] $Module, [string] $Locale, [int] $ScreenWidth, [int] $ScreenHeight, [switch] $Before, [System.Collections.IDictionary] $RightInsets = $null, [double] $BeforeOffsetPercent = -1)
    $pins = [ordered]@{}
    foreach ($id in $Ids) {
        if (-not $Locators.Contains($id) -or $null -eq $Locators[$id]) { continue }
        $node = Find-UiNode -Nodes $Nodes -Resolved (Resolve-Locator -Root $Root -Module $Module -Locale $Locale -Locator $Locators[$id]) -ScreenWidth $ScreenWidth -ScreenHeight $ScreenHeight
        if ($null -eq $node) { continue }
        $rightInset = if ($null -ne $RightInsets -and $RightInsets.Contains($id)) { [double]$RightInsets[$id] } else { -1 }
        $position = ConvertTo-PinPosition -Bounds $node.Bounds -ScreenWidth $ScreenWidth -ScreenHeight $ScreenHeight -Before:$Before -RightInsetPercent $rightInset -BeforeOffsetPercent $BeforeOffsetPercent
        if ($null -ne $position) { $pins[$id] = $position }
    }
    $pins
}

# Two themes of one picture must show the same parts at the same places.
function Assert-SamePins {
    param([System.Collections.IDictionary] $First, [System.Collections.IDictionary] $Other, [string] $Tag)
    $a = @($First.Keys) -join ','; $b = @($Other.Keys) -join ','
    if ($a -cne $b) { throw "$Tag`: the themes show different parts ($a against $b)" }
    foreach ($id in $First.Keys) {
        if ([Math]::Abs($First[$id].x - $Other[$id].x) -gt $script:PinThemeTolerance -or [Math]::Abs($First[$id].y - $Other[$id].y) -gt $script:PinThemeTolerance) {
            throw "$Tag`: the pin of '$id' moves with the theme ($($First[$id].x),$($First[$id].y) against $($Other[$id].x),$($Other[$id].y))"
        }
    }
}

$sentinel = ''
$gradleProperties = Join-Path $Root 'gradle.properties'
if (Test-FileDoPath -Path $gradleProperties) {
    $line = Read-FileDoLines -Path $gradleProperties | Where-Object { $_ -match '^\s*deviceinfo\.sentinel\.versionName\s*=' } | Select-Object -First 1
    if ($line) { $sentinel = ($line -split '=', 2)[1].Trim() }
}

$animationScaleKeys = @('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale')
$savedAnimations = [ordered]@{}
$results = [System.Collections.Generic.List[hashtable]]::new()
$touched = [System.Collections.Generic.List[hashtable]]::new()
try {
    foreach ($item in $plan) {
        $recipe = $item.Recipe
        $pageId = $item.PageId
        $package = [string]$recipe.package
        $serial = if ($recipe.module -eq 'wear') { $WearSerial } else { $PhoneSerial }
        if ($serial -eq '') { throw "Page '$pageId' is a $($recipe.module) page: pass -$(if ($recipe.module -eq 'wear') { 'WearSerial' } else { 'PhoneSerial' })" }
        $state = (Invoke-Adb $serial @('get-state') -AllowFail).Trim()
        if ($state -ne 'device') { throw "Device '$serial' is not there (adb get-state says '$state')" }
        $touched.Add(@{ Serial = $serial; Package = $package; Night = ($recipe.themes.Count -gt 1) })
        if (-not $savedAnimations.Contains($serial)) {
            $prior = @{}
            foreach ($key in $animationScaleKeys) {
                $val = (Invoke-Adb $serial @('shell', 'settings', 'get', 'global', $key) -AllowFail).Trim()
                $prior[$key] = $val
                [void](Invoke-Adb $serial @('shell', 'settings', 'put', 'global', $key, '0') -AllowFail)
            }
            $savedAnimations[$serial] = $prior
        }

        $sdkLevel = [int](Invoke-Adb $serial @('shell', 'getprop', 'ro.build.version.sdk')).Trim()
        if ($sdkLevel -lt 33) { throw "Device '$serial' runs API $sdkLevel; the per-app language needs API 33 or newer" }
        $characteristics = (Invoke-Adb $serial @('shell', 'getprop', 'ro.build.characteristics')).Trim()
        $isWatch = $characteristics -match 'watch'
        if (($recipe.module -eq 'wear') -ne $isWatch) { throw "Device '$serial' ($characteristics) does not match the $($recipe.module) page '$pageId'" }

        if (-not $NoInstall) {
            if (-not (Test-FileDoPath -Path $item.Apk)) { throw "The package $($recipe.apk) is not built (.\gradlew.bat :phone:assembleDebug :wear:assembleDebug)" }
            $newestInput = [datetime]::MinValue
            foreach ($l in $locales) {
                foreach ($relative in $item.Hashes[$l].Files) {
                    $time = (Get-FileDoFileInfo -Path (Join-Path $Root $relative)).LastWriteTime
                    if ($time -gt $newestInput) { $newestInput = $time }
                }
            }
            if ((Get-FileDoFileInfo -Path $item.Apk).LastWriteTime -lt $newestInput) {
                throw "The package $($recipe.apk) is older than its inputs (newest change $($newestInput.ToString('yyyy-MM-dd HH:mm:ss'))): rebuild it"
            }
            [void](Invoke-Adb $serial @('install', '-r', '-g', $item.Apk))
        }
        $dumpsys = Invoke-Adb $serial @('shell', 'dumpsys', 'package', $package)
        $installed = [regex]::Match($dumpsys, 'versionName=(\S+)').Groups[1].Value
        if ($installed -eq '') { throw "Package $package is not installed on '$serial'" }
        $installedBase = $installed -replace '-DEBUG$', ''
        if ($installedBase -eq $sentinel -and $ProductVersion -eq '') { throw "The installed build carries the sentinel version $installed, which is never recorded: pass -ProductVersion with the version name of the pin" }
        if ($ProductVersion -ne '' -and $installedBase -ne $sentinel -and $installedBase -ne $ProductVersion) { throw "The installed build is $installed, not $ProductVersion" }
        $version = if ($ProductVersion -ne '') { $ProductVersion } else { $installedBase }

        $size = [regex]::Matches((Invoke-Adb $serial @('shell', 'wm', 'size')), '(\d+)x(\d+)') | Select-Object -Last 1
        $screenW = [int]$size.Groups[1].Value; $screenH = [int]$size.Groups[2].Value
        $density = [regex]::Matches((Invoke-Adb $serial @('shell', 'wm', 'density')), '(\d+)\s*$', 'Multiline') | Select-Object -Last 1
        $model = (Invoke-Adb $serial @('shell', 'getprop', 'ro.product.model')).Trim()
        $release = (Invoke-Adb $serial @('shell', 'getprop', 'ro.build.version.release')).Trim()
        $deviceText = "$model, Android $release (API $sdkLevel), $($screenW)x$screenH, $($density.Groups[1].Value) dpi"

        foreach ($l in $locales) {
            $themeResults = [ordered]@{}
            $elementIds = @($item.Locators.Keys)
            foreach ($theme in @($recipe.themes)) {
                $tag = "$pageId/$l/$theme"
                $onDevice = @{ Serial = $serial; Recipe = $recipe; Locale = $l; Theme = $theme; ScreenWidth = $screenW; ScreenHeight = $screenH }
                $onScreen = @{ Module = $recipe.module; Locale = $l; ScreenWidth = $screenW; ScreenHeight = $screenH }

                $rightInsets = if ($recipe.ContainsKey('pinRightInset')) { $recipe.pinRightInset } else { $null }
                $main = Get-Picture @onDevice -Picture $recipe -Tag $tag -Stem "$pageId-$l-$theme"
                $pins = Get-Pins @onScreen -Ids $elementIds -Locators $item.Locators -Nodes $main.Nodes -RightInsets $rightInsets
                $absent = @($elementIds | Where-Object { -not $pins.Contains($_) })
                $scaled = Join-Path $scratch "$pageId-$l-$theme.png"
                $dimensions = Save-ScaledPng -From $main.Raw -To $scaled -MaxWidth ([int]$recipes.scaleMaxWidth)

                $missing = $absent
                $shotPictures = [ordered]@{}
                foreach ($shot in $item.Shots) {
                    $shotId = [string]$shot.id
                    $further = Get-Picture @onDevice -Picture $shot -Tag "$tag/$shotId" -Stem "$pageId-$l-$theme-$shotId"
                    $shotRightInsets = if ($shot.ContainsKey('pinRightInset')) { $shot.pinRightInset } else { $null }
                    $shotBeforeOffset = if ($shot.ContainsKey('pinBeforeOffset')) { [double]$shot.pinBeforeOffset } else { -1 }
                    $found = Get-Pins @onScreen -Ids $missing -Locators $shot.locate -Nodes $further.Nodes -Before:($shot.ContainsKey('pin') -and $shot['pin'] -eq 'before') -RightInsets $shotRightInsets -BeforeOffsetPercent $shotBeforeOffset
                    if ($found.Count -eq 0) { throw "$tag/$shotId`: the picture shows none of the parts it is taken for ($($missing -join ', '))" }
                    $missing = @($missing | Where-Object { -not $found.Contains($_) })
                    $shotScaled = Join-Path $scratch "$pageId-$l-$theme-$shotId.png"
                    $shotDimensions = Save-ScaledPng -From $further.Raw -To $shotScaled -MaxWidth ([int]$recipes.scaleMaxWidth)
                    $shotPictures[$shotId] = @{ Png = $shotScaled; Dimensions = $shotDimensions; Pins = $found }
                    Write-Host "  captured $tag/$shotId ($($found.Count) pinned)"
                }
                $themeResults[$theme] = @{ Png = $scaled; Dimensions = $dimensions; Pins = $pins; Absent = $absent; Shots = $shotPictures }
                Write-Host "  captured $tag ($($pins.Count) pinned on the main picture, $($missing.Count) absent from every picture: $($missing -join ', '))"
            }

            $firstTheme = [string]@($recipe.themes)[0]
            $first = $themeResults[$firstTheme]
            foreach ($theme in (@($recipe.themes) | Select-Object -Skip 1)) {
                $other = $themeResults[[string]$theme]
                Assert-SamePins -First $first.Pins -Other $other.Pins -Tag "$pageId/$l"
                foreach ($shotId in $first.Shots.Keys) { Assert-SamePins -First $first.Shots[$shotId].Pins -Other $other.Shots[$shotId].Pins -Tag "$pageId/$l/$shotId" }
            }
            $shotResults = @(foreach ($shot in $item.Shots) {
                    $shotId = [string]$shot.id
                    $perTheme = [ordered]@{}
                    foreach ($theme in @($recipe.themes)) { $perTheme[[string]$theme] = $themeResults[[string]$theme].Shots[$shotId] }
                    @{ Id = $shotId; Themes = $perTheme; First = $perTheme[$firstTheme] }
                })
            $current = Get-CaptureInputHash -Root $Root -Recipe $recipe -Locale $l
            if ($current.Hash -ne $item.Hashes[$l].Hash) { throw "$pageId/$l`: an input changed while the capture ran; run it again" }
            $results.Add(@{ PageId = $pageId; Locale = $l; Recipe = $recipe; Version = $version; Device = $deviceText; Themes = $themeResults; First = $first; Shots = $shotResults; Hash = $item.Hashes[$l].Hash; Elements = $item.Locators.Keys })
        }
    }
} catch {
    $script:failed = $true
    Write-Host "capture-help: FAIL - $($_.Exception.Message)" -ForegroundColor Red
} finally {
    foreach ($serial in $savedAnimations.Keys) {
        foreach ($key in $animationScaleKeys) {
            $val = [string]$savedAnimations[$serial][$key]
            if ($val -eq 'null') {
                [void](Invoke-Adb $serial @('shell', 'settings', 'delete', 'global', $key) -AllowFail)
            } elseif ($val -match '^\d+(\.\d+)?$') {
                [void](Invoke-Adb $serial @('shell', 'settings', 'put', 'global', $key, $val) -AllowFail)
            }
        }
    }
    foreach ($device in $touched) {
        [void](Invoke-Adb $device.Serial @('shell', 'am', 'force-stop', $device.Package) -AllowFail)
        if ($device.Night) { [void](Invoke-Adb $device.Serial @('shell', 'cmd', 'uimode', 'night', 'auto') -AllowFail) }
        [void](Invoke-Adb $device.Serial @('shell', 'cmd', 'locale', 'set-app-locales', $device.Package, '--locales', '') -AllowFail)
        [void](Invoke-Adb $device.Serial @('shell', 'rm', '-f', '/sdcard/deviceinfo-help-dump.xml', '/sdcard/deviceinfo-help-shot.png') -AllowFail)
    }
}
if ($script:failed) { Write-Host 'capture-help: nothing was written'; exit 1 }

# ------------------------------------------------------------------------------------------------ the records
Save-CaptureResults -Root $Root -Results $results -Date (Get-Date).ToString('yyyy-MM-dd')
Write-Host "capture-help: PASS ($($results.Count) record(s) written to $($script:CaptureRecordsRelative); next: render-help.ps1, then check-help-captures.ps1 -Require)"
exit 0
