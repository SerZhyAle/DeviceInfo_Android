#requires -Version 7.0
<#
.SYNOPSIS
    Lists the screenshot slices whose capture records are stale for a release version, and drafts carry-forward
    attestations for them (DEVINF-0127). Called by scripts/release/prepare.ps1 in its own process; prints one JSON
    object and changes no file.

.DESCRIPTION
    A slice is stale when its record's inputsHash differs from the current input hash, or its version is not the
    target version, and no carry-forward attestation in force covers it. Help slices are "<page>/<locale>"
    (scripts/help/captures/captures.json); Play slices are "<listingLocale>" (scripts/store/captures/
    screenshots-manifest.json). For every stale slice the output carries a draft attestation in the format of
    scripts/help/_carry-forward.ps1, with the changed input paths taken from Git (committed since the record's date,
    plus the working tree) and the reason left as a review marker. A draft is never written into a carry-forward
    file by this script: only the release session that looked at the change promotes it (prepare.ps1 -CarrySlice).

    Output: { "help": { "stale": [..], "drafts": [..] }, "store": { "stale": [..], "drafts": [..] } }

    Exit codes: 0 the JSON was printed; 1 a record or recipe could not be read (the message says which).
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string] $TargetVersion,
    [string] $Root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
)
$ErrorActionPreference = 'Stop'

. (Join-Path $PSScriptRoot '..\filedo-cli.ps1')
. (Join-Path $Root 'scripts/store/_play-capture.ps1')

$script:DraftReason = 'DRAFT - review: name why no changed input is visible in this slice, or recapture it'

function Get-ChangedInputs {
    param([string[]] $Files = @(), [string] $Since)
    $changed = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
    if ($null -eq $Files -or @($Files).Count -eq 0) { return , [string[]]@() }
    $Files = @($Files | ForEach-Object { ([string]$_).Replace('\', '/') })
    $sinceArg = if ($Since) { "--since=$Since" } else { '--since=1970-01-01' }
    $committed = @(& git -C $Root log $sinceArg --name-only --pretty=format: -- @Files 2>$null)
    $working = @(& git -C $Root diff HEAD --name-only -- @Files 2>$null)
    foreach ($p in @($committed + $working)) { if ($p -and $p.Trim()) { [void]$changed.Add($p.Trim()) } }
    $list = [string[]]@($changed)
    [Array]::Sort($list, [StringComparer]::Ordinal)
    , $list
}

function New-Draft {
    param([string] $Slice, [string] $PriorVersion, [string] $PriorHash, [string] $CurrentHash, [string[]] $Changed)
    [ordered]@{
        slice           = $Slice
        priorVersion    = $PriorVersion
        priorInputsHash = $PriorHash
        targetVersion   = $TargetVersion
        inputsHash      = $CurrentHash
        changedInputs   = @($Changed)
        reason          = $script:DraftReason
        date            = (Get-Date -Format 'yyyy-MM-dd')
    }
}

function Test-Covered {
    param($Attestations, [string] $Slice, [string] $RecordVersion, [string] $RecordHash, [string] $CurrentHash)
    $null -ne (Find-CarryForward -Attestations $Attestations -Slice $Slice -RecordVersion $RecordVersion `
            -RecordHash $RecordHash -CurrentHash $CurrentHash -TargetVersion $TargetVersion)
}

# ------------------------------------------------------------------------------------------------ help slices
$help = [ordered]@{ stale = [System.Collections.Generic.List[string]]::new(); drafts = [System.Collections.Generic.List[object]]::new() }
$map = Get-HelpMap -Root $Root
$pages = Get-HelpPageSources -Root $Root -Map $map
$recipes = Read-CaptureRecipes -Root $Root
$records = Read-CaptureRecords -Root $Root
$helpCarry = Read-CarryForward -Path (Join-Path $Root "scripts/help/captures/$($script:CarryForwardFileName)")
foreach ($pageId in $pages.Keys) {
    foreach ($locale in $script:HelpLocales) {
        $slice = "$pageId/$locale"
        if ($null -eq $records -or -not ($records.records.ContainsKey($pageId) -and $records.records[$pageId].ContainsKey($locale))) {
            $help.stale.Add($slice); continue   # no record: only a capture clears it, never an attestation
        }
        $record = $records.records[$pageId][$locale]
        $current = Get-CaptureInputHash -Root $Root -Recipe $recipes.pages[$pageId] -Locale $locale
        $stale = $current.Hash -ne [string]$record.inputsHash -or [string]$record.version -ne $TargetVersion
        if (-not $stale) { continue }
        if (Test-Covered $helpCarry.Attestations $slice ([string]$record.version) ([string]$record.inputsHash) $current.Hash) { continue }
        $help.stale.Add($slice)
        $help.drafts.Add((New-Draft $slice ([string]$record.version) ([string]$record.inputsHash) $current.Hash `
                    (Get-ChangedInputs -Files @($current.Files) -Since ([string]$record.date))))
    }
}

# ------------------------------------------------------------------------------------------------ Play slices
$store = [ordered]@{ stale = [System.Collections.Generic.List[string]]::new(); drafts = [System.Collections.Generic.List[object]]::new() }
$recipe = Read-PlayRecipe -Root $Root
$manifestPath = Join-Path $Root 'scripts/store/captures/screenshots-manifest.json'
$entries = if (Test-FileDoPath -Path $manifestPath) { @((Read-HelpJson $manifestPath).screenshots) } else { @() }
$storeCarry = Read-CarryForward -Path (Join-Path $Root "scripts/store/captures/$($script:CarryForwardFileName)")
foreach ($loc in @($recipe.locales)) {
    $slice = [string]$loc.listingLocale
    $current = Get-PlayRecipeInputHash -Root $Root -Recipe $recipe -AppLocale ([string]$loc.appLocale)
    $mine = @($entries | Where-Object { [string]$_.listingLocale -eq $slice })
    if ($mine.Count -eq 0) { $store.stale.Add($slice); continue }
    $first = $mine[0]
    $stale = @($mine | Where-Object { [string]$_.inputsHash -ne $current.Hash -or [string]$_.version -ne $TargetVersion }).Count -gt 0
    if (-not $stale) { continue }
    if (Test-Covered $storeCarry.Attestations $slice ([string]$first.version) ([string]$first.inputsHash) $current.Hash) { continue }
    $store.stale.Add($slice)
    $store.drafts.Add((New-Draft $slice ([string]$first.version) ([string]$first.inputsHash) $current.Hash `
                (Get-ChangedInputs -Files @($current.Files) -Since ([string]$first.capturedOn))))
}

[ordered]@{ help = $help; store = $store } | ConvertTo-Json -Depth 8
exit 0
