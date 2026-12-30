#requires -Version 7.0
<#
.SYNOPSIS
    Renders site/whats-new.html from CHANGELOG.md (DEVINF-0064, DOCUMENTATION_CONCEPT section 4).

.DESCRIPTION
    Reads CHANGELOG.md, skips the [Unreleased] section, omits internal store-review rejection details from public
    release notes (owner decision, DEVINF-0064 2026-12-09), and renders site/whats-new.html in the SZA web kit
    with full SEO, Open Graph, Twitter Card and JSON-LD WebPage metadata.

    site/whats-new.html is a render target and is never edited by hand: edit CHANGELOG.md and render again.

.PARAMETER Check
    Render in memory and compare bytes with site/whats-new.html. Writes nothing.

.PARAMETER Root
    Repository root. Defaults to two levels above this script.

.NOTES
    Exit codes: 0 written or (with -Check) current; 1 out of date or source refused; 2 could not run.
#>
[CmdletBinding(PositionalBinding = $false)]
param(
    [switch] $Check,
    [string] $Root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
)

$ErrorActionPreference = 'Stop'
if (-not (Get-Variable -Name 'FileDoCliProbed' -Scope Script -ErrorAction SilentlyContinue)) {
    . (Join-Path (Split-Path -Parent $PSScriptRoot) 'filedo-cli.ps1')
}
trap {
    Write-Host "whats-new: COULD NOT VERIFY ($($_.Exception.Message))" -ForegroundColor Red
    exit 2
}

$site = 'https://serzhyale.github.io/DeviceInfo_Android/'
$repo = 'https://github.com/SerZhyAle/DeviceInfo_Android'
$pageUrl = $site + 'whats-new.html'
$socialImage = $site + 'assets/social-card-1200x630.png'
$changelogPath = Join-Path $Root 'CHANGELOG.md'
$outRel = 'site/whats-new.html'
$outPath = Join-Path $Root 'site\whats-new.html'

if (-not (Test-FileDoPath -Path $changelogPath)) {
    throw "Missing CHANGELOG.md at $changelogPath"
}

function Fail([string] $Message) {
    Write-Host "whats-new: FAIL ($Message)" -ForegroundColor Red
    exit 1
}

function Enc([string] $Text) {
    [System.Net.WebUtility]::HtmlEncode($Text)
}

function Convert-InlineMarkdown([string] $Text) {
    $escaped = Enc $Text
    # Inline code first, then bold text.
    $escaped = [regex]::Replace($escaped, '`([^`]+)`', '<code>$1</code>')
    $escaped = [regex]::Replace($escaped, '\*\*([^*]+)\*\*', '<strong>$1</strong>')
    $escaped
}

function Format-PublicIntro([string] $Text) {
    # Owner decision (DEVINF-0064, 2026-12-09): omit internal Google Play review rejection details from the public
    # What's new page while keeping the user-visible fact that later Play releases include prior GitHub changes.
    $clean = [regex]::Replace(
        $Text,
        'It takes the place of\s+([0-9.]+)\s+on Google Play,\s+whose review rejected that submission on \d{4}-\d{2}-\d{2};\s+for a Play user the changes of\s+\1\s+below arrive with this version\.',
        'For Google Play users, this release also includes the changes of $1 below.'
    )
    if ($clean -match '\brejected\b') {
        Fail 'rendered release intro still mentions an internal rejection; adjust Format-PublicIntro'
    }
    $clean
}

$raw = (Read-FileDoText -Path $changelogPath) -replace "`r`n", "`n"
$lines = @($raw -split "`n")

$releases = [System.Collections.Generic.List[hashtable]]::new()
$currentRelease = $null
$currentGroup = $null
$inUnreleased = $false
$introLines = [System.Collections.Generic.List[string]]::new()

function Flush-Intro {
    if ($null -ne $script:currentRelease -and $script:introLines.Count -gt 0) {
        $para = (($script:introLines -join ' ') -replace '\s+', ' ').Trim()
        if ($para -ne '') {
            $script:currentRelease.Intro.Add((Format-PublicIntro $para))
        }
        $script:introLines.Clear()
    }
}

foreach ($line in $lines) {
    if ($line -match '^##\s+\[([^\]]+)\](?:\s+-\s+(\d{4}-\d{2}-\d{2}))?\s*$') {
        Flush-Intro
        $ver = $Matches[1].Trim()
        $date = if ($Matches[2]) { $Matches[2].Trim() } else { '' }
        $currentGroup = $null
        if ($ver -ieq 'Unreleased') {
            $inUnreleased = $true
            $currentRelease = $null
            continue
        }
        $inUnreleased = $false
        if ($date -eq '') { Fail "release [$ver] has no yyyy-MM-dd date" }
        $currentRelease = @{
            Version = $ver
            Date    = $date
            Intro   = [System.Collections.Generic.List[string]]::new()
            Groups  = [System.Collections.Generic.List[hashtable]]::new()
        }
        $releases.Add($currentRelease)
        continue
    }

    if ($inUnreleased -or $null -eq $currentRelease) { continue }

    if ($line -match '^###\s+(.+?)\s*$') {
        Flush-Intro
        $currentGroup = @{
            Title = $Matches[1].Trim()
            Items = [System.Collections.Generic.List[string]]::new()
        }
        $currentRelease.Groups.Add($currentGroup)
        continue
    }

    if ($null -eq $currentGroup) {
        if ([string]::IsNullOrWhiteSpace($line)) {
            Flush-Intro
        } else {
            $introLines.Add($line.Trim())
        }
        continue
    }

    if ($line -match '^\-\s+(.+)$') {
        $currentGroup.Items.Add($Matches[1].Trim())
    } elseif ($line -match '^\s{2,}(.+)$' -and $currentGroup.Items.Count -gt 0) {
        $last = $currentGroup.Items.Count - 1
        $currentGroup.Items[$last] = ($currentGroup.Items[$last] + ' ' + $Matches[1].Trim())
    }
}
Flush-Intro

if ($releases.Count -eq 0) {
    Fail 'no dated releases found in CHANGELOG.md'
}

$title = "What's new - DeviceInfo"
$description = 'Release history of DeviceInfo for Android and Wear OS: dated versions, new features and fixes for the phone and watch apps.'

$ld = [ordered]@{
    '@context'    = 'https://schema.org'
    '@type'       = 'WebPage'
    name          = $title
    description   = $description
    url           = $pageUrl
    inLanguage    = 'en'
    isPartOf      = [ordered]@{ '@type' = 'WebPage'; url = $site; name = 'DeviceInfo' }
    breadcrumb    = [ordered]@{
        '@type'           = 'BreadcrumbList'
        itemListElement   = @(
            [ordered]@{ '@type' = 'ListItem'; position = 1; name = 'DeviceInfo'; item = $site },
            [ordered]@{ '@type' = 'ListItem'; position = 2; name = "What's new" }
        )
    }
    publisher     = [ordered]@{ '@type' = 'Person'; name = 'Serhii Zhyhunenko'; url = 'https://sza.od.ua' }
}
$jsonLd = $ld | ConvertTo-Json -Compress -Depth 6

$sectionsHtml = [System.Collections.Generic.List[string]]::new()
foreach ($rel in $releases) {
    $anchor = 'v' + ($rel.Version -replace '[^0-9A-Za-z]+', '-')
    $tagUrl = "$repo/releases/tag/v$($rel.Version)"
    $sectionsHtml.Add("  <section aria-labelledby=`"$anchor`">")
    $sectionsHtml.Add("    <h2 id=`"$anchor`" class=`"release-head`"><span>$(Enc $rel.Version) - $(Enc $rel.Date)</span><a class=`"release-tag`" href=`"$(Enc $tagUrl)`" rel=`"noopener`">v$(Enc $rel.Version)<span class=`"gi gi-external`" aria-hidden=`"true`"></span></a></h2>")
    foreach ($p in $rel.Intro) {
        $sectionsHtml.Add("    <p>$(Convert-InlineMarkdown $p)</p>")
    }
    foreach ($grp in $rel.Groups) {
        if ($grp.Items.Count -eq 0) { continue }
        $sectionsHtml.Add("    <h3>$(Enc $grp.Title)</h3>")
        $sectionsHtml.Add('    <ul>')
        foreach ($item in $grp.Items) {
            $sectionsHtml.Add("      <li>$(Convert-InlineMarkdown $item)</li>")
        }
        $sectionsHtml.Add('    </ul>')
    }
    $sectionsHtml.Add('  </section>')
}

$html = @"
<!doctype html>
<html lang="en" dir="ltr" data-theme="dark">
<!-- Generated by scripts/site/render-whats-new.ps1 from CHANGELOG.md (DEVINF-0064). Do not edit by hand: edit CHANGELOG.md and render again. -->
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>$(Enc $title)</title>
  <meta name="description" content="$(Enc $description)">
  <meta name="theme-color" content="#0a0f1a">
  <link rel="icon" type="image/svg+xml" href="assets/favicon.svg">
  <link rel="canonical" href="$(Enc $pageUrl)">
  <meta property="og:type" content="website">
  <meta property="og:site_name" content="DeviceInfo">
  <meta property="og:title" content="$(Enc $title)">
  <meta property="og:description" content="$(Enc $description)">
  <meta property="og:url" content="$(Enc $pageUrl)">
  <meta property="og:image" content="$(Enc $socialImage)">
  <meta property="og:image:width" content="1200">
  <meta property="og:image:height" content="630">
  <meta property="og:locale" content="en_US">
  <meta name="twitter:card" content="summary_large_image">
  <meta name="twitter:title" content="$(Enc $title)">
  <meta name="twitter:description" content="$(Enc $description)">
  <meta name="twitter:image" content="$(Enc $socialImage)">
  <script type="application/ld+json">$jsonLd</script>
  <!-- PAGE-STYLE section 7: theme and the touch profile are resolved before the first stylesheet, so nothing flashes.
       sza-theme holds exactly dark or light and is shared with every page of this origin. -->
  <script>
(function(){try{
  var h=document.documentElement,t=localStorage.getItem('sza-theme');
  if(t!=='dark'&&t!=='light')t=matchMedia('(prefers-color-scheme: light)').matches?'light':'dark';
  h.setAttribute('data-theme',t);
  h.setAttribute('data-ui-profile',matchMedia('(pointer: coarse)').matches?'touch':'pointer');
}catch(e){}})();
  </script>
  <link rel="stylesheet" href="assets/sza-kit.css">
  <link rel="stylesheet" href="assets/policy.css">
</head>
<body>
<div class="bg-blobs"><div class="blob blob-1"></div><div class="blob blob-2"></div><div class="blob blob-3"></div></div>
<header class="site-header">
  <a class="brand" href="./">DeviceInfo<span class="dot">.</span></a>
  <a class="nav-link" href="help/en/">Help</a>
  <button type="button" class="theme-btn" id="themeBtn" aria-label="Switch to light theme" title="Switch to light theme"><span class="gi gi-theme" aria-hidden="true"></span></button>
</header>
<main class="container" id="main">
  <article class="policy-card">
    <h1>What's new in DeviceInfo</h1>
    <p>Dated release history of DeviceInfo for Android phones and Wear OS watches, newest first. Releases are named by build instant and published on <a href="https://play.google.com/store/apps/details?id=com.sza.deviceinfo" rel="noopener">Google Play</a>, <a href="$repo/releases" rel="noopener">GitHub Releases</a> and <a href="https://sourceforge.net/projects/deviceinfo-android/files/" rel="noopener">SourceForge</a>. The full source ledger is <a href="$repo/blob/main/CHANGELOG.md" rel="noopener">CHANGELOG.md</a>.</p>
$($sectionsHtml -join "`n")
  </article>
</main>
<footer class="site-footer"><div class="container">
  <div class="footer-bottom">
    <span>&copy; 2026 <a href="https://sza.od.ua" rel="noopener">Serhii Zhyhunenko</a></span>
    <span><a href="./">Home</a> &middot; <a href="help/en/">Help</a> &middot; <a href="privacy.html">Privacy policy</a> &middot; <a href="$repo/issues" rel="noopener">Report a problem</a> &middot; <a href="https://sza.od.ua" rel="noopener">sza.od.ua</a> &middot; <a href="https://github.com/SerZhyAle" rel="noopener">GitHub</a> &middot; <a href="mailto:sza@ukr.net?subject=DeviceInfo">sza@ukr.net</a></span>
  </div>
</div></footer>
<button type="button" class="to-top" id="toTop" aria-label="Back to top" title="Back to top"><span class="gi gi-top" aria-hidden="true"></span></button>
<script>
(function(){
  var h=document.documentElement;
  var tb=document.getElementById('themeBtn'),labels={light:'Switch to dark theme',dark:'Switch to light theme'};
  function sync(){var l=labels[h.getAttribute('data-theme')==='light'?'light':'dark'];tb.setAttribute('aria-label',l);tb.setAttribute('title',l)}
  sync();
  tb.addEventListener('click',function(){
    var n=h.getAttribute('data-theme')==='light'?'dark':'light';
    h.setAttribute('data-theme',n);
    try{localStorage.setItem('sza-theme',n)}catch(e){}
    sync();
  });
  var top=document.getElementById('toTop');
  addEventListener('scroll',function(){top.classList.toggle('show',scrollY>600)},{passive:true});
  top.addEventListener('click',function(){scrollTo({top:0})});
})();
</script>
</body>
</html>
"@

$html = ($html -replace "`r`n", "`n").TrimEnd("`n") + "`n"

if ($html.Contains('...')) { Fail 'rendered HTML contains three dots (house style writes two)' }
if ($html.Contains([string][char]0x2013) -or $html.Contains([string][char]0x2014)) {
    Fail 'rendered HTML contains a long dash (house style writes a plain hyphen)'
}

$utf8 = [System.Text.UTF8Encoding]::new($false)
$bytes = $utf8.GetBytes($html)

if ($Check) {
    if (-not (Test-FileDoPath -Path $outPath)) {
        Fail "$outRel is missing; run scripts/site/render-whats-new.ps1"
    }
    $current = (Read-FileDoBytes -Path $outPath)
    if (-not [System.Linq.Enumerable]::SequenceEqual([byte[]]$current, [byte[]]$bytes)) {
        Fail "$outRel is out of date; run scripts/site/render-whats-new.ps1"
    }
    Write-Host "whats-new: PASS ($outRel current, $($releases.Count) releases)"
    exit 0
}

Write-FileDoBytes -Path $outPath -Bytes $bytes
Write-Host "whats-new: PASS ($outRel written, $($bytes.Length) bytes, $($releases.Count) releases)"
exit 0
