#requires -Version 7.0
<#
.SYNOPSIS
    Static Play listing screenshot & manifest checker (DEVINF-0065).

.DESCRIPTION
    Validates scripts/store/captures/screenshots-manifest.json and its referenced PNG images against
    scripts/store/play-capture-recipes.json: required listing locales (en-US, ru-RU, uk), both modules
    (phone store flavor, wear), Play Console geometry/aspect/count/byte/24bppRgb constraints, non-sentinel
    versions, SHA-256 digests, recipe input hashes, and UI-dump PII check verdicts.

    Carry-forward (DEVINF-0123, PRODUCT-IDENTITY 0.10 section 11): scripts/store/captures/carry-forward.json may attest
    that the screenshots of a listing locale (slice "<listingLocale>") still show the product after their inputs changed
    or for a later release version (format in scripts/help/_carry-forward.ps1). It holds only while the current input
    hash equals the attested one and, under -ExpectVersion, targets that version; any further edit to a hashed input
    lapses it. It waives no other check; a malformed attestation fails the gate.

    By default, when no manifest exists yet, reports NOT HELD and exits 0 (just like check-help-captures.ps1).
    Pass -Require (for release readiness checks) to fail with exit 1 when captures are missing.

.PARAMETER Root
    Repository root (defaults to two levels above this script).

.PARAMETER ExpectVersion
    Optional exact versionName required across every manifest entry.

.PARAMETER Require
    Fail (exit 1) when screenshots-manifest.json does not exist yet.

.PARAMETER Json
    Output structured JSON verdict instead of plain text lines.

.NOTES
    Exit codes: 0 PASS or NOT HELD; 1 validation failed (or missing under -Require); 2 could not verify.
#>
[CmdletBinding(PositionalBinding = $false)]
param(
    [string] $Root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path,
    [string] $ExpectVersion,
    [switch] $Require,
    [switch] $Json
)

$ErrorActionPreference = 'Stop'

try {
    . (Join-Path $PSScriptRoot '_play-capture.ps1')

    $result = Invoke-PlayValidation -Root $Root -ExpectVersion $ExpectVersion -Require:$Require

    if ($Json) {
        $result | ConvertTo-Json -Depth 6
        exit $result.ExitCode
    }

    foreach ($v in @($result.Violations)) {
        Write-Host "  - $v" -ForegroundColor Red
    }
    Write-Host $result.SummaryLine
    exit $result.ExitCode
}
catch {
    if ($Json) {
        [pscustomobject]@{
            Status        = 'ERROR'
            ExitCode      = 2
            Violations    = @($_.Exception.Message)
            CheckedCount  = 0
            ExpectedCount = 0
            SummaryLine   = "play-captures: COULD NOT VERIFY ($($_.Exception.Message))"
        } | ConvertTo-Json -Depth 4
        exit 2
    }
    Write-Host "check-play-screenshots: $($_.Exception.Message)" -ForegroundColor Red
    Write-Host 'play-captures: COULD NOT VERIFY (missing recipe or unreadable manifest)'
    exit 2
}
