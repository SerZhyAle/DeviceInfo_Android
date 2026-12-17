#requires -Version 7.0
<#
.SYNOPSIS
    Hash-bound carry-forward attestations of screenshot records (DEVINF-0123; CONTEXT-HELP 0.8 section 13 item S,
    PRODUCT-IDENTITY 0.10 section 11). Dot-sourced by scripts/help/check-help-captures.ps1 and
    scripts/store/_play-capture.ps1.

.DESCRIPTION
    A carry-forward file sits beside the capture records it attests (scripts/help/captures/carry-forward.json,
    scripts/store/captures/carry-forward.json):

        {
          "schemaVersion": 1,
          "attestations": [
            {
              "slice": "system-info/en",            help: "<page>/<locale>"; Play: "<listingLocale>"
              "priorVersion": "2.61.2030.023",      the version the record was captured against (record.version)
              "priorInputsHash": "<hex>",           the record's inputsHash
              "targetVersion": "2.61.2100.001",     the release the record is carried to
              "inputsHash": "<hex>",                the current input hash being attested
              "changedInputs": ["phone/src/main/res/values/strings.xml"],   the changed input paths (git diff scope)
              "reason": "only a string no capture shows changed",           why nothing visible changed
              "date": "2026-12-17"
            }
          ]
        }

    An attestation holds only while the current computed input hash equals its inputsHash: any further edit to a
    hashed input invalidates it. It never waives a missing record or image, an altered image, a wrong size, a sentinel
    version or an unbaselined absent element - the gates keep those checks unconditionally.
#>

$script:CarryForwardFileName = 'carry-forward.json'
$script:CarryForwardFields = @('slice', 'priorVersion', 'priorInputsHash', 'targetVersion', 'inputsHash', 'changedInputs', 'reason', 'date')

function Read-CarryForward {
    <#
    .SYNOPSIS
        Read a carry-forward file. Returns @{ Attestations = <list>; Problems = <list of strings> }; no file is an
        empty list. A file that is not JSON or has another schemaVersion throws (the gate cannot verify).
    #>
    param(
        [Parameter(Mandatory)][string] $Path,
        [string[]] $Sentinels = @()
    )
    $attestations = [System.Collections.Generic.List[hashtable]]::new()
    $problems = [System.Collections.Generic.List[string]]::new()
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) {
        return @{ Attestations = $attestations; Problems = $problems }
    }
    $loaded = [System.IO.File]::ReadAllText($Path) | ConvertFrom-Json -AsHashtable
    if ($null -eq $loaded -or -not ($loaded -is [hashtable]) -or $loaded['schemaVersion'] -ne 1) {
        throw "$($script:CarryForwardFileName): schemaVersion is not 1"
    }
    $n = 0
    foreach ($entry in @($loaded['attestations'] | Where-Object { $null -ne $_ })) {
        $n++
        if (-not ($entry -is [hashtable])) { $problems.Add("carry-forward #${n}: not an object"); continue }
        $label = "carry-forward #$n ($([string]$entry['slice']))"
        $bad = $false
        foreach ($field in $script:CarryForwardFields) {
            $value = $entry[$field]
            $empty = if ($field -eq 'changedInputs') {
                @($value | Where-Object { -not [string]::IsNullOrWhiteSpace([string]$_) }).Count -eq 0
            } else { [string]::IsNullOrWhiteSpace([string]$value) }
            if ($empty) { $problems.Add("${label}: missing '$field'"); $bad = $true }
        }
        if ($bad) { continue }
        $parsedDate = [datetime]::MinValue
        if (-not [datetime]::TryParseExact([string]$entry['date'], 'yyyy-MM-dd', [cultureinfo]::InvariantCulture, 'None', [ref]$parsedDate)) {
            $problems.Add("${label}: date '$($entry['date'])' is not a yyyy-MM-dd date"); continue
        }
        $sentinelHit = $false
        foreach ($field in 'priorVersion', 'targetVersion') {
            $plain = ([string]$entry[$field]).Trim() -replace '-DEBUG$', ''
            if ($Sentinels -contains $plain) { $problems.Add("${label}: $field '$($entry[$field])' is the build sentinel"); $sentinelHit = $true }
        }
        if ($sentinelHit) { continue }
        $attestations.Add($entry)
    }
    @{ Attestations = $attestations; Problems = $problems }
}

function Find-CarryForward {
    <#
    .SYNOPSIS
        The attestation that carries a record of this slice, or $null. It must name the record's version and hash
        as its prior state, attest exactly the current input hash, and - when a target version is asked - carry the
        record to that version.
    #>
    param(
        [AllowEmptyCollection()] $Attestations,
        [Parameter(Mandatory)][string] $Slice,
        [string] $RecordVersion,
        [string] $RecordHash,
        [string] $CurrentHash,
        [string] $TargetVersion = ''
    )
    foreach ($entry in @($Attestations)) {
        if ($null -eq $entry) { continue }
        if ([string]$entry['slice'] -ne $Slice) { continue }
        if ([string]$entry['priorVersion'] -ne $RecordVersion) { continue }
        if ([string]$entry['priorInputsHash'] -ne $RecordHash) { continue }
        if ([string]$entry['inputsHash'] -ne $CurrentHash) { continue }
        if ($TargetVersion -ne '' -and [string]$entry['targetVersion'] -ne $TargetVersion) { continue }
        return $entry
    }
    $null
}

function Get-CarryForwardLapse {
    <#
    .SYNOPSIS
        A note for a slice whose attestation no longer holds because an input changed after it, or ''.
    #>
    param(
        [AllowEmptyCollection()] $Attestations,
        [Parameter(Mandatory)][string] $Slice,
        [string] $RecordVersion,
        [string] $RecordHash,
        [string] $CurrentHash
    )
    foreach ($entry in @($Attestations)) {
        if ($null -eq $entry) { continue }
        if ([string]$entry['slice'] -eq $Slice -and [string]$entry['priorVersion'] -eq $RecordVersion -and
            [string]$entry['priorInputsHash'] -eq $RecordHash -and [string]$entry['inputsHash'] -ne $CurrentHash) {
            return " (the carry-forward to $($entry['targetVersion']) of $($entry['date']) no longer holds: an input changed after it)"
        }
    }
    ''
}
