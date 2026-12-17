#requires -Version 7.0
<#
.SYNOPSIS
    Self-test of scripts/design/check-tokens.ps1 (S0022).

.DESCRIPTION
    Runs the check on the real tokens file (must exit 0) and on corrupted copies of it written under temp/S0022/
    (each must exit 1 and print the expected finding). Run it after editing the check. Exit 0 every expectation
    held; 1 an expectation failed.
#>
[CmdletBinding(PositionalBinding = $false)]
param()

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
if (-not (Get-Command New-FileDoDirectory -ErrorAction SilentlyContinue)) {
    . (Join-Path $repoRoot 'scripts\filedo-cli.ps1')
}
$check = Join-Path $PSScriptRoot 'check-tokens.ps1'
$tokens = Join-Path $repoRoot 'docs/design/tokens.json'
$scratch = Join-Path $repoRoot 'temp/S0022'
New-FileDoDirectory -Path $scratch
$text = Get-Content -LiteralPath $tokens -Raw -Encoding UTF8
$failed = 0
$total = 0

function Assert-Run {
    param([string] $Name, [string] $Content, [int] $ExpectedExit, [string[]] $ExpectedText)
    $script:total++
    $path = Join-Path $scratch "selftest-$Name.json"
    [System.IO.File]::WriteAllText($path, $Content, [System.Text.UTF8Encoding]::new($false))
    $output = (& pwsh -NoProfile -File $check -Tokens $path 2>&1) -join "`n"
    $exit = $LASTEXITCODE
    $ok = $exit -eq $ExpectedExit
    foreach ($expected in $ExpectedText) { if ($expected -and -not $output.Contains($expected)) { $ok = $false } }
    if ($ok) { Write-Host "  ok   $Name (exit $exit)" -ForegroundColor Green }
    else { $script:failed++; Write-Host "  FAIL $Name (exit $exit, expected $ExpectedExit; text '$ExpectedText')" -ForegroundColor Red; Write-Host $output }
}

Assert-Run 'real-tokens' $text 0 'check-tokens: OK'
Assert-Run 'night-accent-differs' $text.Replace('"night": "#9FA8DA"', '"night": "#9FA8DB"') 1 "token 'accent': phone night"
Assert-Run 'glyph-drawable-differs' $text.Replace('"drawable": "ic_wifi"', '"drawable": "ic_internet"') 1 'stands for two meanings'
Assert-Run 'low-contrast' $text.Replace('"day": "#43474E"', '"day": "#B0B4BB"') 1 'onSurfaceVariant on surfaceVariant in day'
Assert-Run 'meaning-not-in-vocabulary' $text.Replace('"meaning": "system.battery"', '"meaning": "system.batteryx"') 1 "is not in the vocabulary"
Assert-Run 'launcher-plate-differs' $text.Replace('"value": "#303F9F"', '"value": "#303F9E"') 1 'ic_launcher_background'
# S0035: the watch headers are one sibling set; a header glyph the table loses, a provisional id the proposal does not
# name and a watch-only meaning the vocabulary lacks are each a finding
Assert-Run 'watch-only-row-removed' ([regex]::Replace($text, '\{ "section": "system_info_section_environment"[^\n]*\n', '')) 1 'which the source does not give a glyph'
Assert-Run 'watch-only-proposal-lacks-id' $text.Replace('"meaning": "system.health"', '"provisional": "system.healthx"') 1 "the proposal does not name 'system.healthx'"
Assert-Run 'watch-only-meaning-not-in-vocabulary' $text.Replace('"meaning": "app.help"', '"meaning": "app.helpx"') 1 "meaning 'app.helpx' is not in the vocabulary"

# S0045: exercise both reference and inline-glyph records with one isolated catalog. A malformed or missing
# glyph must fail, as must different path data on either device and a differing explicit reference.
$previousCatalog = $env:DEVICEINFO_CONTRACTS_CATALOG
try {
    $catalog = $previousCatalog
    if (-not $catalog) {
        $rules = Get-Content -LiteralPath (Join-Path $repoRoot 'CLAUDE.md') -Raw -Encoding UTF8
        $catalogMatch = [regex]::Match($rules, 'catalog at [`]([^`]+)[`]')
        if (-not $catalogMatch.Success) { throw 'catalog pointer not found in CLAUDE.md' }
        $catalog = $catalogMatch.Groups[1].Value
    }
    $fixtureRoot = Join-Path $scratch 'catalog-s0045'
    $fixtureIcons = Join-Path $fixtureRoot 'iconography'
    New-FileDoDirectory -Path $fixtureIcons
    $fixtureLines = foreach ($line in Get-Content -LiteralPath (Join-Path $catalog 'iconography/vocabulary.jsonl') -Encoding UTF8) {
        if (-not $line.Trim()) { continue }
        $record = $line | ConvertFrom-Json -AsHashtable
        switch ($record.id) {
            'system.hardware' { $record.glyph.svg = $record.glyph.svg.Replace('M22,9', 'M22,8') }
            'system.memory' { $record.glyph.Remove('svg') | Out-Null }
            'system.health' { $record.glyph.svg = $record.glyph.svg.Replace('M2,14.1', 'M2,14.2') }
            'system.environment' { $record.glyph.svg = $record.glyph.svg.Replace('<path ', '<path transform="scale(2)" ') }
            'device.watch' { $record.ref.wear = 'ic_wrong' }
            'system.battery' { $record.ref.android = 'ic_wrong' }
        }
        $record | ConvertTo-Json -Compress -Depth 30
    }
    [System.IO.File]::WriteAllLines((Join-Path $fixtureIcons 'vocabulary.jsonl'), [string[]]$fixtureLines, [System.Text.UTF8Encoding]::new($false))
    $env:DEVICEINFO_CONTRACTS_CATALOG = $fixtureRoot
    Assert-Run 'catalog-glyph-and-reference-mismatches' $text 1 @(
        "'system.hardware' glyph path data differs",
        "'system.memory' has no supported single-path SVG glyph",
        "'system.health' glyph path data differs",
        "'system.environment' has no supported single-path SVG glyph",
        "'device.watch' has watch reference 'ic_wrong'",
        "'system.battery' has Android reference 'ic_wrong'"
    )
} finally {
    if ($null -eq $previousCatalog) { Remove-Item Env:DEVICEINFO_CONTRACTS_CATALOG -ErrorAction SilentlyContinue }
    else { $env:DEVICEINFO_CONTRACTS_CATALOG = $previousCatalog }
}

Write-Host ("test-check-tokens: {0} - {1} expectation(s), {2} failed" -f $(if ($failed -eq 0) { 'OK' } else { 'FAIL' }), $total, $failed)
exit $(if ($failed -eq 0) { 0 } else { 1 })
