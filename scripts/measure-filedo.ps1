#requires -Version 7.0
<#
.SYNOPSIS
    Times each helper step of scripts/filedo-cli.ps1 through FileDO and natively, and compares the two answers
    (DEVINF-0172).

.DESCRIPTION
    On demand only: live calls are never doubled. Every run works on a fresh fixture under the temp folder, calls the
    helper once with FileDO and once with FILEDO_CLI_DISABLE=1, and reads the result of each call natively. The helper
    writes its usual statistics rows, so the recorded log carries both ways. A median that is much slower, or a
    different answer, is reported to the filedo queue.

    All steps together can take longer than 5 s; between releases pass -Step.

    Exit codes: 0 both ways answered the same; 1 an answer differs or a step failed; 2 FileDO is not available or a
    step name is unknown.

.EXAMPLE
    pwsh -NoProfile -File scripts/measure-filedo.ps1 -Step hash,list -Runs 3
#>
[CmdletBinding()]
param(
    [string[]] $Step = @(),
    [ValidateRange(1, 50)][int] $Runs = 1,
    [switch] $Json
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

. (Join-Path $PSScriptRoot 'filedo-cli.ps1')

# Fixture setup and result reading stay native on purpose: they must not take the path under test.
function Get-TreeText([string] $Dir) {
    if (-not [IO.Directory]::Exists($Dir)) { return '<absent>' }
    $lines = foreach ($entry in [IO.Directory]::GetFileSystemEntries($Dir, '*', [IO.SearchOption]::AllDirectories)) {
        $rel = [IO.Path]::GetRelativePath($Dir, $entry).Replace('\', '/')
        if ([IO.File]::Exists($entry)) { "$rel=$([Convert]::ToHexString([Security.Cryptography.SHA256]::HashData([IO.File]::ReadAllBytes($entry))))" } else { "$rel/" }
    }
    return (@($lines) | Sort-Object) -join ';'
}

function Get-ZipNames([string] $Zip) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $archive = [IO.Compression.ZipFile]::OpenRead($Zip)
    try {
        # Folder entries and the separator differ between packers without changing what is extracted.
        return (@($archive.Entries | ForEach-Object { $_.FullName.Replace('\', '/') } | Where-Object { -not $_.EndsWith('/') }) | Sort-Object) -join ';'
    } finally { $archive.Dispose() }
}

function New-Fixture([string] $Dir) {
    $utf8 = [Text.UTF8Encoding]::new($false)
    [void][IO.Directory]::CreateDirectory((Join-Path $Dir 'src/nested'))
    [IO.File]::WriteAllText((Join-Path $Dir 'src/alpha.txt'), "alpha`n", $utf8)
    [IO.File]::WriteAllText((Join-Path $Dir 'src/nested/beta.txt'), "beta`n", $utf8)
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    [IO.Compression.ZipFile]::CreateFromDirectory((Join-Path $Dir 'src'), (Join-Path $Dir 'fixture.zip'))
}

# Each step: the timed call, given the fixture folder, and the text of what it answered or left behind.
$steps = [ordered]@{
    'hash'            = @{ Call = { param($d) Get-FileDoSha256 "$d/src/alpha.txt" }; Answer = { param($d, $r) $r } }
    'hash-dir'        = @{ Call = { param($d) Get-FileDoDirSha256Map "$d/src" }; Answer = { param($d, $r) $map = @($r)[0]; (@($map.Keys | Sort-Object | ForEach-Object { "$($_.Replace($d, ''))=$($map[$_])" })) -join ';' } }
    'copy'            = @{ Call = { param($d) Copy-FileDoItem "$d/src" "$d/out" -Replace -Permanent }; Answer = { param($d, $r) Get-TreeText "$d/out" } }
    'move'            = @{ Call = { param($d) Move-FileDoItem "$d/src/alpha.txt" "$d/src/nested/beta.txt" -Replace -Permanent }; Answer = { param($d, $r) Get-TreeText "$d/src" } }
    'delete'          = @{ Call = { param($d) Remove-FileDoItem "$d/src" -Permanent }; Answer = { param($d, $r) Get-TreeText "$d/src" } }
    'mkdir'           = @{ Call = { param($d) New-FileDoDirectory "$d/made/a/b" }; Answer = { param($d, $r) Get-TreeText "$d/made" } }
    'zip'             = @{ Call = { param($d) New-FileDoZip "$d/src" "$d/out.zip" }; Answer = { param($d, $r) Get-ZipNames "$d/out.zip" } }
    'unzip'           = @{ Call = { param($d) Expand-FileDoZip "$d/fixture.zip" "$d/out" }; Answer = { param($d, $r) Get-TreeText "$d/out" } }
    'list'            = @{ Call = { param($d) Get-FileDoList "$d/src" }; Answer = { param($d, $r) (@($r | ForEach-Object { "$($_.RelativePath)=$($_.SizeBytes)" }) | Sort-Object) -join ';' } }
    'archive-list'    = @{ Call = { param($d) Get-FileDoZipEntry "$d/fixture.zip" }; Answer = { param($d, $r) (@($r | ForEach-Object { "$($_.Name.Replace('\', '/'))=$($_.Length)" }) | Sort-Object) -join ';' } }
    'archive-text'    = @{ Call = { param($d) Get-FileDoZipEntryText "$d/fixture.zip" 'alpha.txt' }; Answer = { param($d, $r) $r } }
    'process-running' = @{ Call = { param($d) Test-FileDoProcessRunning 'pwsh.exe' }; Answer = { param($d, $r) "$r" } }
    'process-path'    = @{ Call = { param($d) Get-FileDoProcessPath $PID }; Answer = { param($d, $r) "$r".ToLowerInvariant() } }
    'wait-path'       = @{ Call = { param($d) Wait-FileDoPath "$d/fixture.zip" 'exists' '2s' }; Answer = { param($d, $r) "$r" } }
    'wait-pid'        = @{ Call = { param($d) Wait-FileDoPid 999999 '1s' }; Answer = { param($d, $r) "$r" } }
    'exists'          = @{ Call = { param($d) Test-FileDoPath "$d/fixture.zip" 'Leaf' }; Answer = { param($d, $r) "$r" } }
    'read-bytes'      = @{ Call = { param($d) , (Read-FileDoBytes "$d/fixture.zip") }; Answer = { param($d, $r) [string]([byte[]]$r).Length } }
    'read-text'       = @{ Call = { param($d) Read-FileDoText "$d/src/alpha.txt" }; Answer = { param($d, $r) $r } }
    'write-bytes'     = @{ Call = { param($d) Write-FileDoBytes "$d/src/alpha.txt" ([byte[]](1, 2, 3)) }; Answer = { param($d, $r) Get-TreeText "$d/src" } }
    'write-text'      = @{ Call = { param($d) Write-FileDoText "$d/made.txt" "a`r`n" -Bom }; Answer = { param($d, $r) [Convert]::ToHexString([IO.File]::ReadAllBytes("$d/made.txt")) } }
    'wait-for'        = @{ Call = { param($d) Wait-FileDoDuration '100ms' }; Answer = { param($d, $r) 'done' } }
}

# `-File` hands a comma list over as one string.
$wanted = @($Step | ForEach-Object { $_ -split ',' } | Where-Object { $_ })
if ($wanted.Count -eq 0) { $wanted = @($steps.Keys) }
$unknown = @($wanted | Where-Object { -not $steps.Contains($_) })
if ($unknown.Count -gt 0) { Write-Host "measure-filedo: unknown step(s) $($unknown -join ', ') (steps: $($steps.Keys -join ', '))"; exit 2 }

$savedDisable = $env:FILEDO_CLI_DISABLE
$work = Join-Path ([IO.Path]::GetTempPath()) ('deviceinfo-measure-filedo-' + [guid]::NewGuid().ToString('N').Substring(0, 8))
$results = [System.Collections.Generic.List[object]]::new()
try {
    $env:FILEDO_CLI_DISABLE = $null
    if ($null -eq (Resolve-FileDoCli)) { Write-Host 'measure-filedo: FileDO is not available'; exit 2 }

    foreach ($name in $wanted) {
        $times = @{ filedo = [System.Collections.Generic.List[double]]::new(); native = [System.Collections.Generic.List[double]]::new() }
        $answers = @{ filedo = ''; native = '' }
        $same = $true
        $failure = ''
        for ($run = 1; $run -le $Runs -and -not $failure; $run++) {
            foreach ($way in 'filedo', 'native') {
                $dir = [IO.Path]::Combine($work, "$name-$run-$way")
                New-Fixture $dir
                $env:FILEDO_CLI_DISABLE = if ($way -eq 'native') { '1' } else { $null }
                try {
                    $watch = [Diagnostics.Stopwatch]::StartNew()
                    $returned = & $steps[$name].Call $dir
                    $watch.Stop()
                    $times[$way].Add($watch.Elapsed.TotalMilliseconds)
                    $answers[$way] = [string](& $steps[$name].Answer $dir $returned)
                } catch {
                    $failure = "$way`: $($_.Exception.Message)"
                    break
                }
            }
            if (-not $failure -and $answers.filedo -cne $answers.native) { $same = $false }
        }
        $median = @{}
        foreach ($way in 'filedo', 'native') {
            $sorted = @($times[$way] | Sort-Object)
            $median[$way] = if ($sorted.Count) { [Math]::Round(($sorted[[Math]::Floor(($sorted.Count - 1) / 2)] + $sorted[[Math]::Ceiling(($sorted.Count - 1) / 2)]) / 2, 1) } else { $null }
        }
        $results.Add([pscustomobject]@{
            step     = $name
            runs     = $Runs
            filedoMs = $median.filedo
            nativeMs = $median.native
            answer   = if ($failure) { "FAILED $failure" } elseif ($same) { 'same' } else { "DIFFERENT filedo=[$($answers.filedo)] native=[$($answers.native)]" }
        })
    }
} finally {
    $env:FILEDO_CLI_DISABLE = $savedDisable
    if ([IO.Directory]::Exists($work)) { [IO.Directory]::Delete($work, $true) }
}

if ($Json) {
    ConvertTo-Json -InputObject @($results) -Depth 4
} else {
    Write-Host ('{0,-16} {1,9} {2,9}  {3}' -f 'step', 'filedo-ms', 'native-ms', 'answer')
    foreach ($r in $results) { Write-Host ('{0,-16} {1,9} {2,9}  {3}' -f $r.step, $r.filedoMs, $r.nativeMs, $r.answer) }
}
if (@($results | Where-Object { $_.answer -ne 'same' }).Count -gt 0) { exit 1 }
exit 0
