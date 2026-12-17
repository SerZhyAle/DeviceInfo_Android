#requires -Version 7.0
<#
.SYNOPSIS
    GOOGLE-PLAY rung-3 public store page read-back for com.sza.deviceinfo (rule 20).

.DESCRIPTION
    Fetches https://play.google.com/store/apps/details?id=com.sza.deviceinfo for the requested locales
    and reports the HTTP status. Exit 0 when all locales answer 200 (or 404 with -AllowNotPublished);
    exit 1 on unexpected status; exit 2 on network/curl failure.
#>
[CmdletBinding(PositionalBinding = $false)]
param(
    [string]$ApplicationId = 'com.sza.deviceinfo',
    [string[]]$Locales = @('en-US', 'ru-RU', 'uk'),
    [switch]$AllowNotPublished,
    [int]$TimeoutSeconds = 15
)

$ErrorActionPreference = 'Stop'
$failures = 0
$notLive = 0

foreach ($loc in $Locales) {
    $url = "https://play.google.com/store/apps/details?id=$ApplicationId&hl=$loc"
    $code = (& curl.exe -s -o NUL -m $TimeoutSeconds -w "%{http_code}" -L $url 2>$null)
    if ($LASTEXITCODE -ne 0 -or -not $code) {
        Write-Host "read-play-public: COULD NOT VERIFY ($loc - curl exit $LASTEXITCODE)" -ForegroundColor Yellow
        exit 2
    }
    if ($code -eq '200') {
        Write-Host "  200  $loc  $url" -ForegroundColor Green
    }
    elseif ($code -eq '404') {
        $notLive++
        Write-Host "  404  $loc  $url (not yet live / in review)" -ForegroundColor Yellow
        if (-not $AllowNotPublished) { $failures++ }
    }
    else {
        Write-Host "  $code  $loc  $url (unexpected status)" -ForegroundColor Red
        $failures++
    }
}

if ($failures -gt 0) {
    Write-Host "read-play-public: FAIL ($failures locale(s) not 200)" -ForegroundColor Red
    exit 1
}
if ($notLive -gt 0) {
    Write-Host "read-play-public: NOT PUBLISHED ($notLive of $($Locales.Count) returned 404)" -ForegroundColor Yellow
    exit 0
}
Write-Host "read-play-public: PASS ($($Locales.Count) of $($Locales.Count) live)" -ForegroundColor Green
exit 0
