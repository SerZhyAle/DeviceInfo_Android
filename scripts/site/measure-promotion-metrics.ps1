#requires -Version 7.0
<#
.SYNOPSIS
    Measure read-only promotion metrics for DeviceInfo Android and write a dated JSON checkpoint (PROMOTION section 7).

.DESCRIPTION
    Reads public and owner-held counters without adding telemetry, analytics, or external writes:
    - GitHub repository metadata, stars, forks, and GraphQL usesCustomOpenGraphImage
    - GitHub 14-day traffic (views and clones)
    - GitHub release assets (download_count excluding .sha256 sidecars, plus sidecar count)
    - Live GitHub Pages root, product sitemap, host-root robots.txt sitemap line, and SourceForge slug status
    - Live Google Play public listing status across en-US, ru-RU, and uk via scripts/release/read-play-public.ps1

    Any metric that cannot be read is recorded literally as "unknown", never estimated.

.PARAMETER OutFile
    Output JSON path. Defaults to PLAN/DEVINF-0064_free-promotion-campaign/evidence/metrics-<yyyy-MM-dd>.json.

.PARAMETER NoWrite
    Emit the JSON checkpoint to stdout without writing a file.

.PARAMETER Root
    Repository root. Defaults to two levels above this script.

.NOTES
    Exit codes:
      0 - checkpoint measured and written (or printed with -NoWrite)
      1 - failed to write the output file
#>
[CmdletBinding()]
param(
    [string]$OutFile,
    [switch]$NoWrite,
    [string]$Root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
)

$ErrorActionPreference = 'Stop'
if (-not (Get-Variable -Name 'FileDoCliProbed' -Scope Script -ErrorAction SilentlyContinue)) {
    . (Join-Path $Root 'scripts\filedo-cli.ps1')
}

function Invoke-JsonCmd {
    param([string[]]$CommandArgs)
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $raw = & gh @CommandArgs 2>$null
        $code = $LASTEXITCODE
        if ($code -ne 0 -or -not $raw) { return $null }
        return ($raw -join "`n" | ConvertFrom-Json)
    } catch {
        return $null
    } finally {
        $ErrorActionPreference = $prev
    }
}

function Get-HttpStatus {
    param([string]$Url)
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $code = & curl.exe -sS -L -o NUL -w '%{http_code}' --max-time 15 $Url 2>$null
        if ($LASTEXITCODE -ne 0 -or -not $code) { return 'unknown' }
        return $code.Trim()
    } catch {
        return 'unknown'
    } finally {
        $ErrorActionPreference = $prev
    }
}

$measuredAt = (Get-Date).ToString('yyyy-MM-ddTHH:mm:sszzz')
$dateStamp = (Get-Date).ToString('yyyy-MM-dd')
$repoSlug = 'SerZhyAle/DeviceInfo_Android'

# 1. GitHub repository metadata
$repoObj = Invoke-JsonCmd @('api', "repos/$repoSlug")
$ghRepo = if ($null -ne $repoObj) {
    $topics = @($repoObj.topics)
    [ordered]@{
        full_name          = $repoObj.full_name
        visibility         = $repoObj.visibility
        license            = if ($repoObj.license) { $repoObj.license.spdx_id } else { 'unknown' }
        description        = $repoObj.description
        description_length = if ($null -ne $repoObj.description) { $repoObj.description.Length } else { 0 }
        homepage           = $repoObj.homepage
        topics             = $topics
        topics_count       = $topics.Count
        stargazers_count   = $repoObj.stargazers_count
        forks_count        = $repoObj.forks_count
    }
} else {
    'unknown'
}

# 2. GitHub custom OpenGraph flag
$ogObj = Invoke-JsonCmd @('api', 'graphql', '-f', 'query={ repository(owner:"SerZhyAle", name:"DeviceInfo_Android") { usesCustomOpenGraphImage } }')
$usesCustomOg = if ($null -ne $ogObj -and $null -ne $ogObj.data.repository) {
    [bool]$ogObj.data.repository.usesCustomOpenGraphImage
} else {
    'unknown'
}

# 3. GitHub 14-day traffic
$viewsObj = Invoke-JsonCmd @('api', "repos/$repoSlug/traffic/views")
$trafficViews = if ($null -ne $viewsObj) {
    $vArr = @($viewsObj.views)
    [ordered]@{
        count        = $viewsObj.count
        uniques      = $viewsObj.uniques
        window_start = if ($vArr.Count -gt 0) { $vArr[0].timestamp } else { $null }
        window_end   = if ($vArr.Count -gt 0) { $vArr[$vArr.Count - 1].timestamp } else { $null }
    }
} else {
    'unknown'
}

$clonesObj = Invoke-JsonCmd @('api', "repos/$repoSlug/traffic/clones")
$trafficClones = if ($null -ne $clonesObj) {
    $cArr = @($clonesObj.clones)
    [ordered]@{
        count        = $clonesObj.count
        uniques      = $clonesObj.uniques
        window_start = if ($cArr.Count -gt 0) { $cArr[0].timestamp } else { $null }
        window_end   = if ($cArr.Count -gt 0) { $cArr[$cArr.Count - 1].timestamp } else { $null }
    }
} else {
    'unknown'
}

# 4. GitHub releases (exclude .sha256 from binary downloads per PROMOTION section 7)
$relRaw = Invoke-JsonCmd @('api', "repos/$repoSlug/releases")
$releases = 'unknown'
if ($null -ne $relRaw) {
    $list = [System.Collections.Generic.List[object]]::new()
    foreach ($rel in @($relRaw)) {
        $allAssets = @($rel.assets)
        $shaAssets = @($allAssets | Where-Object { $_.name -like '*.sha256' })
        $binAssets = [System.Collections.Generic.List[object]]::new()
        $totalDl = 0
        foreach ($asset in @($allAssets | Where-Object { $_.name -notlike '*.sha256' })) {
            $dl = [int]$asset.download_count
            $totalDl += $dl
            $binAssets.Add([ordered]@{
                name           = $asset.name
                size           = $asset.size
                download_count = $dl
            })
        }
        $list.Add([ordered]@{
            tag_name        = $rel.tag_name
            name            = $rel.name
            prerelease      = [bool]$rel.prerelease
            published_at    = $rel.published_at
            sha256_sidecars = $shaAssets.Count
            binary_assets   = $binAssets
            total_downloads = $totalDl
        })
    }
    $releases = $list
}

# 5. Live web endpoints & host-root robots.txt
$pagesRootStatus = Get-HttpStatus 'https://serzhyale.github.io/DeviceInfo_Android/'
$sitemapStatus = Get-HttpStatus 'https://serzhyale.github.io/DeviceInfo_Android/sitemap.xml'
$sfStatus = Get-HttpStatus 'https://sourceforge.net/projects/deviceinfo-android/'

$hostRobotsStatus = 'unknown'
$hostRobotsListsProduct = 'unknown'
$prev = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
try {
    $robotsBody = & curl.exe -sS --max-time 15 -w "`n__HTTP__:%{http_code}" 'https://serzhyale.github.io/robots.txt' 2>$null
    if ($LASTEXITCODE -eq 0 -and $robotsBody) {
        $text = $robotsBody -join "`n"
        if ($text -match '__HTTP__:(\d{3})\s*$') {
            $hostRobotsStatus = $Matches[1]
            $bodyOnly = $text -replace '__HTTP__:\d{3}\s*$', ''
            $hostRobotsListsProduct = [bool]($bodyOnly -match 'Sitemap:\s*https://serzhyale\.github\.io/DeviceInfo_Android/sitemap\.xml')
        }
    }
} finally {
    $ErrorActionPreference = $prev
}

# 6. Google Play public listing status
$playStatus = [ordered]@{
    verdict = 'unknown'
    locales = [ordered]@{}
}
$playScript = Join-Path $Root 'scripts\release\read-play-public.ps1'
if (Test-Path $playScript) {
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $playLines = & pwsh -NoProfile -File $playScript -AllowNotPublished 2>&1
        foreach ($line in @($playLines)) {
            $s = [string]$line
            if ($s -match '^\s*(\d{3})\s+(\S+)\s+(https://\S+)') {
                $playStatus.locales[$Matches[2]] = [ordered]@{
                    http_code = $Matches[1]
                    url       = $Matches[3]
                }
            } elseif ($s -match '^read-play-public:\s*(.+)$') {
                $playStatus.verdict = $Matches[1].Trim()
            }
        }
    } finally {
        $ErrorActionPreference = $prev
    }
}

$checkpoint = [ordered]@{
    schemaVersion = 1
    product       = 'DeviceInfo Android'
    date          = $dateStamp
    measured_at   = $measuredAt
    github        = [ordered]@{
        repository               = $ghRepo
        usesCustomOpenGraphImage = $usesCustomOg
        traffic_14d              = [ordered]@{
            views  = $trafficViews
            clones = $trafficClones
        }
        releases                 = $releases
    }
    web           = [ordered]@{
        pages_root_http              = $pagesRootStatus
        sitemap_http                 = $sitemapStatus
        host_robots_http             = $hostRobotsStatus
        host_robots_lists_deviceinfo = $hostRobotsListsProduct
        sourceforge_project_http     = $sfStatus
    }
    google_play   = $playStatus
}

$json = $checkpoint | ConvertTo-Json -Depth 8

if ($NoWrite) {
    Write-Output $json
    exit 0
}

if (-not $OutFile) {
    $OutFile = Join-Path $Root "PLAN\DEVINF-0064_free-promotion-campaign\evidence\metrics-$dateStamp.json"
}

try {
    $parent = Split-Path -Parent $OutFile
    if ($parent) {
        New-FileDoDirectory -Path $parent
    }
    $utf8NoBom = [System.Text.UTF8Encoding]::new($false)
    [System.IO.File]::WriteAllText($OutFile, $json + "`n", $utf8NoBom)
    Write-Output "promotion-metrics: PASS ($OutFile)"
    exit 0
} catch {
    Write-Error "promotion-metrics: FAIL ($($_.Exception.Message))" -ErrorAction Continue
    exit 1
}
