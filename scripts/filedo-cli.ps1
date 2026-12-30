#requires -Version 7.0
<#
.SYNOPSIS
    Shared FileDO CLI wrapper for DeviceInfo repository automation scripts (DEVINF-0121 / FILEDO-0312).

.DESCRIPTION
    Dot-sourced helper library. Probes `filedo commands --json` once per process, appends `nohist` only
    for operations that advertise it in `commands --json`, passes `--json`, checks for CLI/JSON friction
    (with optional JSONL logging via FILEDO_CLI_FRICTION_LOG), and falls back cleanly to native PowerShell/.NET
    when `filedo.exe` is absent (for example on CI runners), disabled via FILEDO_CLI_DISABLE=1, or lacks
    the requested operation.

    Every helper step appends one statistics row (step, way filedo|fallback, ms, exit code, fallback reason) in the
    canon helper's format (CANONR-0751), so `filedo-stats report -Repo deviceinfo_mob` reads it. The log is
    FILEDO_CLI_STATS_LOG, else filedo-stats.jsonl under SZA_PORTFOLIO_ROOT or ~/.sza/portfolio when that folder
    exists; set the variable to 0/off/none/false to disable. scripts/measure-filedo.ps1 times both ways on demand.

    Verified by: scripts/test-filedo-cli.ps1
#>

if (-not (Get-Variable -Name 'FileDoCliProbed' -Scope Script -ErrorAction SilentlyContinue)) {
    $script:FileDoCliProbed = $false
}
if (-not (Get-Variable -Name 'FileDoCliCache' -Scope Script -ErrorAction SilentlyContinue)) {
    $script:FileDoCliCache = $null
}

function Reset-FileDoCliCache {
    $script:FileDoCliCache = $null
    $script:FileDoCliProbed = $false
}

function Resolve-FileDoStatsLogPath {
    $override = $env:FILEDO_CLI_STATS_LOG
    if (-not [string]::IsNullOrWhiteSpace($override)) {
        if ($override.Trim() -iin @('0', 'off', 'none', 'false')) { return '' }
        return $override.Trim()
    }
    $root = $env:SZA_PORTFOLIO_ROOT
    if ([string]::IsNullOrWhiteSpace($root)) {
        $profileDir = [Environment]::GetFolderPath('UserProfile')
        if ([string]::IsNullOrWhiteSpace($profileDir)) { return '' }
        $root = [IO.Path]::Combine($profileDir, '.sza', 'portfolio')
    }
    if (-not [IO.Directory]::Exists($root)) { return '' }
    return [IO.Path]::Combine($root, 'filedo-stats.jsonl')
}

function Write-FileDoStatRecord {
    param(
        [Parameter(Mandatory)][string]$Step,
        [Parameter(Mandatory)][ValidateSet('filedo', 'fallback')][string]$Way,
        [Parameter(Mandatory)][double]$Ms,
        [int]$ExitCode = 0,
        [string]$Reason = '',
        [string]$Operation = ''
    )
    try {
        $logPath = Resolve-FileDoStatsLogPath
        if ([string]::IsNullOrWhiteSpace($logPath)) { return }
        $row = [ordered]@{
            timestampUtc = [DateTime]::UtcNow.ToString('o')
            step         = $Step
            operation    = $Operation
            way          = $Way
            ms           = [Math]::Round([Math]::Max(0.0, $Ms), 2)
            exitCode     = $ExitCode
            reason       = $Reason
            repo         = [IO.Path]::GetFileName([IO.Path]::GetDirectoryName($PSScriptRoot))
            pid          = $PID
        }
        $line = ($row | ConvertTo-Json -Compress -Depth 3) + [Environment]::NewLine
        $dir = [IO.Path]::GetDirectoryName($logPath)
        if ($dir -and -not [IO.Directory]::Exists($dir)) { [void][IO.Directory]::CreateDirectory($dir) }
        foreach ($attempt in 1, 2) {
            try { [IO.File]::AppendAllText($logPath, $line, [Text.UTF8Encoding]::new($false)); break }
            catch [IO.IOException] { [Threading.Thread]::Sleep(15) }
        }
    } catch {
        # Statistics telemetry must never fail the caller.
    }
}

# The step in progress, found through PowerShell's dynamic scoping: nested steps each see their own.
function Get-FileDoStat {
    return (Get-Variable -Name 'FileDoStat' -ValueOnly -ErrorAction SilentlyContinue)
}

function Set-FileDoStatNative {
    # Marks the current step as answered natively.
    param([string]$Reason = '')
    $stat = Get-FileDoStat
    if ($null -eq $stat) { return }
    $stat.Way = 'fallback'
    $stat.ExitCode = 0
    $stat.Reason = $Reason
}

function Complete-FileDoStat {
    $stat = Get-FileDoStat
    if ($null -eq $stat -or $stat.Done) { return }
    $stat.Done = $true
    $stat.Watch.Stop()
    $reason = $stat.Reason
    if ($stat.Way -eq 'fallback' -and -not $reason) {
        $reason = if ($env:FILEDO_CLI_DISABLE -eq '1') { 'disabled' } elseif ($null -eq (Resolve-FileDoCli)) { 'exe-missing' } else { 'op-missing' }
    }
    Write-FileDoStatRecord -Step $stat.Step -Way $stat.Way -Ms $stat.Watch.Elapsed.TotalMilliseconds -ExitCode $stat.ExitCode -Reason $reason -Operation $stat.Operation
}

function Invoke-FileDoStep {
    param(
        [Parameter(Mandatory)][string]$Step,
        [Parameter(Mandatory)][string]$Operation,
        [Parameter(Mandatory)][scriptblock]$Body,
        [switch]$NoStat
    )
    $FileDoStat = @{
        Step = $Step; Operation = $Operation; Way = 'fallback'; ExitCode = 0; Reason = ''
        Done = [bool]$NoStat; Watch = [Diagnostics.Stopwatch]::StartNew()
    }
    try {
        & $Body
    } catch {
        if ($FileDoStat.ExitCode -eq 0) { $FileDoStat.ExitCode = 1 }
        throw
    } finally {
        Complete-FileDoStat
    }
}

function Write-FileDoFrictionRecord {
    param(
        [Parameter(Mandatory)][string]$Operation,
        [Parameter(Mandatory)][string[]]$Arguments,
        [Parameter(Mandatory)][int]$ExitCode,
        [Parameter(Mandatory)][string]$Friction,
        [string]$FixHint = '',
        [string]$RawTail = ''
    )

    $logPath = $env:FILEDO_CLI_FRICTION_LOG
    if ([string]::IsNullOrWhiteSpace($logPath)) { return }

    try {
        $dir = Split-Path -Parent $logPath
        if ($dir -and -not [IO.Directory]::Exists($dir)) {
            [void][IO.Directory]::CreateDirectory($dir)
        }
        $tail = if ($RawTail.Length -gt 600) { $RawTail.Substring($RawTail.Length - 600) } else { $RawTail }
        $row = [ordered]@{
            timestampUtc = [DateTime]::UtcNow.ToString('o')
            operation    = $Operation
            arguments    = @($Arguments)
            exitCode     = $ExitCode
            friction     = $Friction
            fixHint      = $FixHint
            outputTail   = $tail
        }
        $line = ($row | ConvertTo-Json -Compress -Depth 4) + "`n"
        [IO.File]::AppendAllText($logPath, $line, [Text.UTF8Encoding]::new($false))
    } catch {
        # Friction telemetry must never fail the caller.
    }
}

function Get-FileDoFrictionFixHint {
    param(
        [string]$Operation,
        [int]$ExitCode,
        [string]$FrictionText,
        [string]$RawText
    )

    $combined = "$FrictionText $RawText"
    if ($combined -match 'nohist|Expected --name with one non-empty value') {
        return "Accept/ignore 'nohist' across all FileDO command families or gate by 'commands --json' options."
    }
    if ($combined -match 'non-JSON|JSON parse|empty output') {
        return "Ensure 'filedo $Operation --json' emits a single valid JSON object on stdout even on errors."
    }
    if ($combined -match 'ExitCode mismatch') {
        return "Align process exitCode with the JSON payload 'exitCode' field for 'filedo $Operation'."
    }
    if ($ExitCode -eq 10) {
        return "Verify CLI argument order/flags for 'filedo $Operation' against 'filedo commands --json'."
    }
    return "Inspect 'filedo $Operation' failure (exit $ExitCode) and log a FileDO fix ticket if unexpected."
}

function Invoke-FileDoExe {
    # FileDO writes UTF-8, while PowerShell decodes native stdout with console encoding.
    param(
        [Parameter(Mandatory)][string]$Exe,
        [Parameter(Mandatory)][string[]]$Arguments,
        [AllowNull()][object]$StdinText = $null
    )
    $saved = $null
    try {
        $saved = [Console]::OutputEncoding
        [Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
    } catch {
        $saved = $null
    }
    try {
        if ($null -ne $StdinText) { [string]$StdinText | & $Exe @Arguments 2>&1 } else { & $Exe @Arguments 2>&1 }
    } finally {
        if ($null -ne $saved) {
            try { [Console]::OutputEncoding = $saved } catch { }
        }
    }
}

function Resolve-FileDoCli {
    if ($env:FILEDO_CLI_DISABLE -eq '1') {
        return $null
    }
    $probedVar = Get-Variable -Name 'FileDoCliProbed' -Scope Script -ErrorAction SilentlyContinue
    if ($null -ne $probedVar -and $probedVar.Value) {
        $cacheVar = Get-Variable -Name 'FileDoCliCache' -Scope Script -ErrorAction SilentlyContinue
        return $(if ($null -ne $cacheVar) { $cacheVar.Value } else { $null })
    }
    $script:FileDoCliProbed = $true

    $candidates = [System.Collections.Generic.List[string]]::new()
    if (-not [string]::IsNullOrWhiteSpace($env:FILEDO_CLI_EXE)) {
        $candidates.Add($env:FILEDO_CLI_EXE)
    }
    # On Windows a PATH entry may hold an extensionless 'filedo' (a Git Bash shim in ~/bin). PowerShell
    # resolves it first and calling it opens the "Select an app" dialog, which blocks the caller.
    $cmd = Get-Command filedo -CommandType Application -All -ErrorAction SilentlyContinue |
        Where-Object { $env:OS -ne 'Windows_NT' -or [IO.Path]::GetExtension($_.Source) } |
        Select-Object -First 1
    if ($cmd -and $cmd.Source) {
        $candidates.Add($cmd.Source)
    }
    if (-not [string]::IsNullOrWhiteSpace($env:SZA_DELIVERY_ROOT)) {
        $candidates.Add((Join-Path $env:SZA_DELIVERY_ROOT 'filedo.exe'))
    }
    $candidates.Add('C:\GD\tc\SZA\_APP\filedo.exe')

    $exe = $null
    foreach ($c in $candidates) {
        if ($c -and (Test-Path -LiteralPath $c -PathType Leaf)) {
            $exe = $c
            break
        }
    }
    if (-not $exe) {
        $script:FileDoCliCache = $null
        return $null
    }

    $ops = [System.Collections.Generic.HashSet[string]]::new([System.StringComparer]::OrdinalIgnoreCase)
    $noHistOps = [System.Collections.Generic.HashSet[string]]::new([System.StringComparer]::OrdinalIgnoreCase)
    $options = [hashtable]::new([System.StringComparer]::OrdinalIgnoreCase)
    try {
        $raw = Invoke-FileDoExe -Exe $exe -Arguments @('commands', '--json')
        $code = $LASTEXITCODE
        $text = ($raw | Out-String).Trim()
        if ($code -ne 0 -or -not $text) {
            $friction = "friction on 'commands --json': exit=$code"
            $hint = "Ensure 'filedo commands --json' returns exit 0 and valid JSON."
            Write-Warning "[filedo-cli] $friction | fix: $hint"
            Write-FileDoFrictionRecord -Operation 'commands' -Arguments @('commands', '--json') -ExitCode $code -Friction $friction -FixHint $hint -RawTail $text
            $script:FileDoCliCache = $null
            return $null
        }
        $manifest = $text | ConvertFrom-Json
        if ($manifest.PSObject.Properties['families']) {
            foreach ($fam in @($manifest.families)) {
                if ($null -eq $fam -or -not $fam.PSObject.Properties['operations']) { continue }
                foreach ($op in @($fam.operations)) {
                    if ($null -ne $op -and $op.PSObject.Properties['name'] -and $op.name) {
                        $opName = [string]$op.name
                        [void]$ops.Add($opName)
                        if ($op.PSObject.Properties['options']) {
                            $optArr = [string[]]@($op.options)
                            $options[$opName] = $optArr
                            if ($optArr -contains 'nohist') {
                                [void]$noHistOps.Add($opName)
                            }
                        }
                    }
                }
            }
        }
        if ($manifest.PSObject.Properties['commands']) {
            foreach ($c in @($manifest.commands)) {
                if ($null -ne $c -and $c.PSObject.Properties['name'] -and $c.name) {
                    [void]$ops.Add([string]$c.name)
                }
            }
        }
    } catch {
        $friction = "friction probing '$exe commands --json': $($_.Exception.Message)"
        $hint = "Ensure 'filedo commands --json' outputs valid UTF-8 JSON."
        Write-Warning "[filedo-cli] $friction | fix: $hint"
        Write-FileDoFrictionRecord -Operation 'commands' -Arguments @('commands', '--json') -ExitCode -1 -Friction $friction -FixHint $hint -RawTail $_.Exception.Message
        $script:FileDoCliCache = $null
        return $null
    }

    $script:FileDoCliCache = @{
        Exe       = $exe
        Ops       = $ops
        NoHistOps = $noHistOps
        Options   = $options
    }
    return $script:FileDoCliCache
}

function Test-FileDoCliOption {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Operation,
        [Parameter(Mandatory)][string]$Option
    )
    $cli = Resolve-FileDoCli
    if ($null -eq $cli -or -not $cli.Options.ContainsKey($Operation)) { return $false }
    return ($cli.Options[$Operation] -contains $Option)
}

function Test-FileDoCliOperation {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Name
    )
    $cli = Resolve-FileDoCli
    if ($null -eq $cli) { return $false }
    return $cli.Ops.Contains($Name)
}

function Invoke-FileDoJson {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Operation,
        [Parameter(Mandatory)][string[]]$Arguments,
        [int[]]$AllowExitCodes = @(0),
        [AllowNull()][object]$StdinText = $null
    )
    $cli = Resolve-FileDoCli
    if ($null -eq $cli -or -not $cli.Ops.Contains($Operation)) {
        return [pscustomobject]@{
            Available = $false
            Ok        = $false
            ExitCode  = -1
            Json      = $null
            Raw       = ''
            Friction  = $null
            FixHint   = $null
        }
    }

    $argv = [System.Collections.Generic.List[string]]::new()
    foreach ($a in $Arguments) {
        if ($null -ne $a -and $a -ne '') { $argv.Add([string]$a) }
    }
    if ($cli.NoHistOps.Contains($Operation) -and ($argv -notcontains 'nohist') -and ($argv -notcontains 'no_history')) {
        $argv.Add('nohist')
    }
    if ($argv -notcontains '--json') {
        $argv.Add('--json')
    }

    $rawLines = @(Invoke-FileDoExe -Exe $cli.Exe -Arguments $argv.ToArray() -StdinText $StdinText)
    $exitCode = $LASTEXITCODE
    $rawText = ($rawLines | ForEach-Object { [string]$_ }) -join "`n"
    $lastLine = @($rawLines | ForEach-Object { ([string]$_).Trim() } | Where-Object { $_ }) | Select-Object -Last 1

    $parsed = $null
    $parseErr = $null
    if ($lastLine -and $lastLine.StartsWith('{')) {
        try {
            $parsed = $lastLine | ConvertFrom-Json
        } catch {
            $parseErr = $_.Exception.Message
        }
    } elseif ($lastLine) {
        $parseErr = "non-JSON output: $lastLine"
    } else {
        $parseErr = 'empty output'
    }

    $friction = $null
    if ($parseErr) {
        $friction = "JSON parse friction on '$Operation' (exit $exitCode): $parseErr"
    } elseif ($parsed.PSObject.Properties['exitCode'] -and [int]$parsed.exitCode -ne $exitCode) {
        $friction = "ExitCode mismatch on '$Operation': process=$exitCode json=$($parsed.exitCode)"
    } elseif ($AllowExitCodes -notcontains $exitCode) {
        $msg = if ($parsed.PSObject.Properties['message'] -and $parsed.message) { [string]$parsed.message } else { $lastLine }
        $friction = "Command '$Operation' exited ${exitCode}: $msg"
    }

    $fixHint = $null
    if ($friction) {
        $fixHint = Get-FileDoFrictionFixHint -Operation $Operation -ExitCode $exitCode -FrictionText $friction -RawText $rawText
        Write-Warning "[filedo-cli] $friction | fix: $fixHint"
        Write-FileDoFrictionRecord -Operation $Operation -Arguments $argv.ToArray() -ExitCode $exitCode -Friction $friction -FixHint $fixHint -RawTail $rawText
    }

    $stat = Get-FileDoStat
    if ($null -ne $stat) {
        $stat.Way = 'filedo'
        $stat.ExitCode = $exitCode
    }

    $ok = ($AllowExitCodes -contains $exitCode) -and ($null -ne $parsed)
    return [pscustomobject]@{
        Available = $true
        Ok        = $ok
        ExitCode  = $exitCode
        Json      = $parsed
        Raw       = $rawText
        Friction  = $friction
        FixHint   = $fixHint
    }
}

function ConvertTo-FileDoFullPath {
    param([Parameter(Mandatory)][string]$Path)
    if ([IO.Path]::IsPathRooted($Path)) {
        return [IO.Path]::GetFullPath($Path)
    }
    return [IO.Path]::GetFullPath((Join-Path (Get-Location).Path $Path))
}

function ConvertTo-FileDoTimeoutMs {
    param([string]$Timeout = '10s')
    if ($Timeout -match '^(\d+)ms$') { return [int]$Matches[1] }
    if ($Timeout -match '^(\d+)s$') { return [int]$Matches[1] * 1000 }
    if ($Timeout -match '^(\d+)m$') { return [int]$Matches[1] * 60000 }
    return 10000
}

# $true/$false as `filedo exists` answers it, or $null when only Test-Path can answer.
function Get-FileDoExistsAnswer {
    param([string]$Path, [string]$PathType)
    $provider = $null
    $drive = $null
    try {
        $full = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($Path, [ref]$provider, [ref]$drive)
    } catch { return $null }
    if ($provider.Name -ne 'FileSystem' -or [string]::IsNullOrWhiteSpace($full)) { return $null }
    # A trailing separator or a quote would not reach the exe as written.
    if ($full -ne $full.Trim() -or $full -match '["\r\n]' -or $full -match '[\\/]$') { return $null }
    $res = Invoke-FileDoJson -Operation 'exists' -Arguments @('exists', $full) -AllowExitCodes @(0, 10)
    if (-not $res.Available -or -not $res.Ok -or -not $res.Json.PSObject.Properties['data']) { return $null }
    $entry = @($res.Json.data.paths) | Select-Object -First 1
    if ($null -eq $entry -or $null -eq $entry.exists) { return $null }
    if (-not $entry.exists) { return $false }
    if ($PathType -eq 'Any') { return $true }
    if ($entry.kind -eq 'file') { return ($PathType -eq 'Leaf') }
    if ($entry.kind -eq 'folder') { return ($PathType -eq 'Container') }
    return $null
}

# The answer of Test-Path -LiteralPath [-PathType].
function Test-FileDoPath {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [ValidateSet('Any', 'Leaf', 'Container')][string]$PathType = 'Any'
    )
    Invoke-FileDoStep 'exists' 'exists' {
        if (-not [string]::IsNullOrWhiteSpace($Path)) {
            $answer = Get-FileDoExistsAnswer -Path $Path -PathType $PathType
            if ($null -ne $answer) { return $answer }
        }
        if ((Get-FileDoStat).Way -eq 'filedo') { Set-FileDoStatNative 'unknown-answer' }
        elseif (Test-FileDoCliOperation 'exists') { Set-FileDoStatNative 'not-applicable' }
        return Test-Path -LiteralPath $Path -PathType $PathType
    }
}

# Exact bytes of a file; anything FileDO does not answer is left to .NET, which also raises its usual errors.
function Get-FileDoRawByte {
    param([Parameter(Mandatory)][string]$Full, [long]$Offset = 0)
    if (Test-FileDoCliOption -Operation 'read-text' -Option '--base64') {
        $argsList = [System.Collections.Generic.List[string]]@('read-text', $Full, '--base64')
        if ($Offset -gt 0) {
            $argsList.Add('--offset')
            $argsList.Add([string]$Offset)
        }
        $info = [IO.FileInfo]::new($Full)
        if ($info.Exists -and $info.Length -gt 1MB) {
            $argsList.Add('--max-bytes')
            $argsList.Add([string]($info.Length + 4096))
        }
        $res = Invoke-FileDoJson -Operation 'read-text' -Arguments $argsList.ToArray() -AllowExitCodes @(0, 10, 11)
        if ($res.Ok -and $res.ExitCode -eq 0 -and $res.Json.data.endOfFile) {
            return , [Convert]::FromBase64String([string]$res.Json.data.base64)
        }
        Set-FileDoStatNative 'filedo-failed'
    }
    # Shared with writers: a tail read meets a file its producer still holds open.
    $stream = [IO.File]::Open($Full, 'Open', 'Read', 'ReadWrite')
    try {
        [void]$stream.Seek([Math]::Min($Offset, $stream.Length), 'Begin')
        $buffer = [IO.MemoryStream]::new()
        $stream.CopyTo($buffer)
        return , $buffer.ToArray()
    } finally { $stream.Dispose() }
}

# The bytes from -Offset to the end; past the end the answer is empty. -NoStat is for a polling caller.
function Read-FileDoBytes {
    [CmdletBinding()]
    param([Parameter(Mandatory)][string]$Path, [long]$Offset = 0, [switch]$NoStat)
    $full = ConvertTo-FileDoFullPath $Path
    Invoke-FileDoStep 'read-bytes' 'read-text' -NoStat:$NoStat {
        return , (Get-FileDoRawByte -Full $full -Offset $Offset)
    }
}

# The text [IO.File]::ReadAllText gives: UTF-8 unless a byte order mark says otherwise, line endings untouched.
# Decoded here because FileDO guesses a legacy code page for bytes that are not UTF-8.
function Read-FileDoText {
    [CmdletBinding()]
    param([Parameter(Mandatory)][string]$Path)
    $full = ConvertTo-FileDoFullPath $Path
    Invoke-FileDoStep 'read-text' 'read-text' {
        $bytes = Get-FileDoRawByte -Full $full
        $reader = [IO.StreamReader]::new([IO.MemoryStream]::new($bytes), [Text.UTF8Encoding]::new($false), $true)
        try { return $reader.ReadToEnd() } finally { $reader.Dispose() }
    }
}

# The lines Get-Content and [IO.File]::ReadAllLines give: no terminators, no empty line after a final one.
function Read-FileDoLines {
    [CmdletBinding()]
    param([Parameter(Mandatory)][string]$Path)
    $text = Read-FileDoText -Path $Path
    if ([string]::IsNullOrEmpty($text)) { return }
    ($text -replace '(\r\n|\n|\r)\z', '') -split '\r\n|\n|\r'
}

function Set-FileDoRawByte {
    param(
        [Parameter(Mandatory)][string]$Full,
        [Parameter(Mandatory)][AllowEmptyCollection()][byte[]]$Bytes
    )
    if (Test-FileDoCliOption -Operation 'write-text' -Option '--base64') {
        $info = [IO.FileInfo]::new($Full)
        # FileDO replaces through a new file; .NET keeps or refuses a marked one, so those stay native.
        $marked = [IO.FileAttributes]'Hidden, System, ReadOnly, ReparsePoint'
        if (-not $info.Exists -or -not ($info.Attributes -band $marked)) {
            $argsList = [System.Collections.Generic.List[string]]@('write-text', $Full, '--stdin', '--base64')
            if ($info.Exists) { $argsList.Add('--replace') }
            $res = Invoke-FileDoJson -Operation 'write-text' -Arguments $argsList.ToArray() -AllowExitCodes @(0, 10, 11, 12) -StdinText ([Convert]::ToBase64String($Bytes))
            if ($res.Ok -and $res.ExitCode -eq 0) { return }
            Set-FileDoStatNative 'filedo-failed'
        } else {
            Set-FileDoStatNative 'not-applicable'
        }
    }
    [IO.File]::WriteAllBytes($Full, $Bytes)
}

function Write-FileDoBytes {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [Parameter(Mandatory)][AllowEmptyCollection()][byte[]]$Bytes
    )
    $full = ConvertTo-FileDoFullPath $Path
    Invoke-FileDoStep 'write-bytes' 'write-text' {
        Set-FileDoRawByte -Full $full -Bytes $Bytes
    }
}

# Writes -Text verbatim (no added line break). The default matches [IO.File]::WriteAllText: UTF-8 without a BOM;
# -Encoding adds its own preamble, -Bom the UTF-8 one.
function Write-FileDoText {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [Parameter(Mandatory)][AllowEmptyString()][string]$Text,
        [Text.Encoding]$Encoding,
        [switch]$Bom
    )
    $full = ConvertTo-FileDoFullPath $Path
    if ($null -eq $Encoding) { $Encoding = [Text.UTF8Encoding]::new([bool]$Bom) }
    $bytes = [byte[]]($Encoding.GetPreamble() + $Encoding.GetBytes($Text))
    Invoke-FileDoStep 'write-text' 'write-text' {
        Set-FileDoRawByte -Full $full -Bytes $bytes
    }
}

# Appends each line and a line break as Add-Content does to a UTF-8 file: in place, no BOM added.
function Add-FileDoLines {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [Parameter(Mandatory)][AllowEmptyCollection()][AllowEmptyString()][string[]]$Lines
    )
    if ($Lines.Count -eq 0) { return }
    $full = ConvertTo-FileDoFullPath $Path
    $text = ($Lines -join [Environment]::NewLine) + [Environment]::NewLine
    $utf8 = [Text.UTF8Encoding]::new($false)
    Invoke-FileDoStep 'append-text' 'write-text' {
        if (Test-FileDoCliOption -Operation 'write-text' -Option '--append') {
            $res = Invoke-FileDoJson -Operation 'write-text' -Arguments @('write-text', $full, '--append', '--stdin', '--base64') -AllowExitCodes @(0, 10, 11, 12) -StdinText ([Convert]::ToBase64String($utf8.GetBytes($text)))
            # The exit code alone decides: a second append after a done one would double the lines.
            if ($res.ExitCode -eq 0) { return }
            Set-FileDoStatNative 'filedo-failed'
        }
        [IO.File]::AppendAllText($full, $text, $utf8)
    }
}

# Length and write times of one file, as Get-Item reports them.
function Get-FileDoFileInfo {
    [CmdletBinding()]
    param([Parameter(Mandatory)][string]$Path)
    $full = ConvertTo-FileDoFullPath $Path
    Invoke-FileDoStep 'file-info' 'info' {
        if (Test-FileDoCliOperation 'info') {
            $res = Invoke-FileDoJson -Operation 'info' -Arguments @('info', $full) -AllowExitCodes @(0, 10, 11, 12)
            if ($res.Ok -and $res.ExitCode -eq 0 -and $res.Json.data.type -eq 'file' -and $res.Raw -match '"modTime":"([^"]+)"') {
                # Taken from the raw text: ConvertFrom-Json turns the offset into a local time on its own.
                $utc = [DateTimeOffset]::Parse($Matches[1], [cultureinfo]::InvariantCulture).UtcDateTime
                return [pscustomobject]@{ Length = [long]$res.Json.data.sizeBytes; LastWriteTime = $utc.ToLocalTime(); LastWriteTimeUtc = $utc }
            }
            Set-FileDoStatNative 'filedo-failed'
        }
        $item = Get-Item -LiteralPath $full
        return [pscustomobject]@{ Length = [long]$item.Length; LastWriteTime = $item.LastWriteTime; LastWriteTimeUtc = $item.LastWriteTimeUtc }
    }
}

# A fixed pause: <n>ms, <n>s or <n>m.
function Wait-FileDoDuration {
    [CmdletBinding()]
    param([Parameter(Mandatory)][ValidatePattern('^\d+(ms|s|m)$')][string]$Duration)
    Invoke-FileDoStep 'wait-for' 'wait' {
        if (Test-FileDoCliOption -Operation 'wait' -Option '--for') {
            $res = Invoke-FileDoJson -Operation 'wait' -Arguments @('wait', '--for', $Duration) -AllowExitCodes @(0)
            if ($res.Ok) { return }
            Set-FileDoStatNative 'filedo-failed'
        }
        Start-Sleep -Milliseconds (ConvertTo-FileDoTimeoutMs $Duration)
    }
}

function Get-FileDoSha256 {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [switch]$Upper
    )
    $full = ConvertTo-FileDoFullPath $Path
    Invoke-FileDoStep 'hash' 'hash' {
        $res = Invoke-FileDoJson -Operation 'hash' -Arguments @('hash', $full)
        if ($res.Available) {
            $data = if ($res.Json -and $res.Json.PSObject.Properties['data']) { $res.Json.data } else { $null }
            $hashVal = if ($data -and $data.PSObject.Properties['hash']) { [string]$data.hash } else { '' }
            if (-not $res.Ok -or -not $hashVal) {
                throw "filedo hash failed for '$Path' (exit $($res.ExitCode)): $($res.Friction)"
            }
            if ($Upper) { return $hashVal.ToUpperInvariant() }
            return $hashVal.ToLowerInvariant()
        }
        $hex = (Get-FileHash -LiteralPath $full -Algorithm SHA256).Hash
        if ($Upper) { return $hex.ToUpperInvariant() }
        return $hex.ToLowerInvariant()
    }
}

function Get-FileDoDirSha256Map {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [switch]$Upper
    )
    $full = ConvertTo-FileDoFullPath $Path
    $map = [hashtable]::new([System.StringComparer]::OrdinalIgnoreCase)
    if (-not (Test-Path -LiteralPath $full -PathType Container)) {
        return $map
    }
    Invoke-FileDoStep 'hash-dir' 'hash' {
    $res = Invoke-FileDoJson -Operation 'hash' -Arguments @('hash', $full)
    if ($res.Available) {
        $data = if ($res.Json -and $res.Json.PSObject.Properties['data']) { $res.Json.data } else { $null }
        if (-not $res.Ok -or $null -eq $data) {
            throw "filedo hash failed for folder '$Path' (exit $($res.ExitCode)): $($res.Friction)"
        }
        $files = if ($data.PSObject.Properties['files'] -and $null -ne $data.files) { @($data.files) } else { @() }
        foreach ($entry in $files) {
            if ($null -eq $entry) { continue }
            $rawPath = if ($entry.PSObject.Properties['path']) { [string]$entry.path } else { '' }
            $rawHash = if ($entry.PSObject.Properties['hash']) { [string]$entry.hash } else { '' }
            if (-not $rawPath -or -not $rawHash) { continue }
            $rel = $rawPath.Replace('\', '/')
            $hex = if ($Upper) { $rawHash.ToUpperInvariant() } else { $rawHash.ToLowerInvariant() }
            $map[$rel] = $hex
            $abs = [IO.Path]::GetFullPath((Join-Path $full ($rel.Replace('/', '\'))))
            $map[$abs] = $hex
        }
        return $map
    }

    $basePrefix = $full.TrimEnd('\', '/') + '\'
    foreach ($f in (Get-ChildItem -LiteralPath $full -Recurse -File)) {
        $rel = if ($f.FullName.StartsWith($basePrefix, [System.StringComparison]::OrdinalIgnoreCase)) {
            $f.FullName.Substring($basePrefix.Length).Replace('\', '/')
        } else {
            $f.Name
        }
        $hex = (Get-FileHash -LiteralPath $f.FullName -Algorithm SHA256).Hash
        $hex = if ($Upper) { $hex.ToUpperInvariant() } else { $hex.ToLowerInvariant() }
        $map[$rel] = $hex
        $map[$f.FullName] = $hex
    }
    return $map
    }
}

function Copy-FileDoItem {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Source,
        [Parameter(Mandatory)][string]$Destination,
        [switch]$Replace,
        [switch]$Permanent
    )
    $srcFull = ConvertTo-FileDoFullPath $Source
    $dstFull = ConvertTo-FileDoFullPath $Destination
    $srcIsDir = Test-Path -LiteralPath $srcFull -PathType Container

    Invoke-FileDoStep 'copy' 'copy' {
    if (Test-FileDoCliOperation 'copy') {
        if ($srcIsDir) {
            New-FileDoDirectory -Path $dstFull
        } else {
            $dstParent = if (Test-Path -LiteralPath $dstFull -PathType Container) { $dstFull } else { Split-Path -Parent $dstFull }
            if ($dstParent) { New-FileDoDirectory -Path $dstParent }
        }

        $argsList = [System.Collections.Generic.List[string]]::new()
        $argsList.Add('copy')
        $argsList.Add($srcFull)
        $argsList.Add($dstFull)
        if ($Replace) { $argsList.Add('replace') }
        $hasKeepEmptyDirs = $srcIsDir -and (Test-FileDoCliOption -Operation 'copy' -Option '--keep-empty-dirs')
        if ($hasKeepEmptyDirs) { $argsList.Add('--keep-empty-dirs') }
        if ($Permanent) { $argsList.Add('--permanent') }
        $allow = if ($Replace) { @(0) } else { @(0, 2) }
        $res = Invoke-FileDoJson -Operation 'copy' -Arguments $argsList.ToArray() -AllowExitCodes $allow
        if (-not $res.Ok) {
            throw "filedo copy failed '$Source' -> '$Destination' (exit $($res.ExitCode)): $($res.Friction)"
        }
        # Mirror empty subdirectories only on older FileDO builds without --keep-empty-dirs.
        if ($srcIsDir -and -not $hasKeepEmptyDirs) {
            $prefixLen = $srcFull.TrimEnd('\', '/').Length + 1
            foreach ($sub in [IO.Directory]::EnumerateDirectories($srcFull, '*', [IO.SearchOption]::AllDirectories)) {
                $targetSub = Join-Path $dstFull $sub.Substring($prefixLen)
                if (-not [IO.Directory]::Exists($targetSub)) {
                    [void][IO.Directory]::CreateDirectory($targetSub)
                }
            }
        }
        return
    }

    if ($srcIsDir) {
        if (-not (Test-Path -LiteralPath $dstFull -PathType Container)) {
            [void][IO.Directory]::CreateDirectory($dstFull)
        }
        foreach ($child in @(Get-ChildItem -LiteralPath $srcFull -Force)) {
            Copy-Item -LiteralPath $child.FullName -Destination $dstFull -Recurse -Force:$Replace
        }
    } else {
        $dstParent = if (Test-Path -LiteralPath $dstFull -PathType Container) { $dstFull } else { Split-Path -Parent $dstFull }
        if ($dstParent -and -not (Test-Path -LiteralPath $dstParent -PathType Container)) {
            [void][IO.Directory]::CreateDirectory($dstParent)
        }
        Copy-Item -LiteralPath $srcFull -Destination $dstFull -Force:$Replace
    }
    }
}

function Move-FileDoItem {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Source,
        [Parameter(Mandatory)][string]$Destination,
        [switch]$Replace,
        [switch]$Permanent
    )
    $srcFull = ConvertTo-FileDoFullPath $Source
    $dstFull = ConvertTo-FileDoFullPath $Destination
    $dstParent = if (Test-Path -LiteralPath $dstFull -PathType Container) { $dstFull } else { Split-Path -Parent $dstFull }
    if ($dstParent) { New-FileDoDirectory -Path $dstParent }

    Invoke-FileDoStep 'move' 'move' {
    if (Test-FileDoCliOperation 'move') {
        $argsList = [System.Collections.Generic.List[string]]::new()
        $argsList.Add('move')
        $argsList.Add($srcFull)
        $argsList.Add($dstFull)
        if ($Replace) { $argsList.Add('--replace') }
        $argsList.Add('--yes')
        if ($Permanent) {
            $argsList.Add('--permanent')
            if (Test-FileDoCliOption -Operation 'move' -Option '--no-undo') { $argsList.Add('--no-undo') }
        }
        $res = Invoke-FileDoJson -Operation 'move' -Arguments $argsList.ToArray() -AllowExitCodes @(0)
        if (-not $res.Ok) {
            throw "filedo move failed '$Source' -> '$Destination' (exit $($res.ExitCode)): $($res.Friction)"
        }
        return
    }

    Move-Item -LiteralPath $srcFull -Destination $dstFull -Force:$Replace
    }
}

function Remove-FileDoItem {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [switch]$Permanent,
        [switch]$IgnoreErrors
    )
    $full = ConvertTo-FileDoFullPath $Path
    if (-not (Test-Path -LiteralPath $full)) {
        return
    }

    Invoke-FileDoStep 'delete' 'delete' {
    if (Test-FileDoCliOperation 'delete') {
        $argsList = [System.Collections.Generic.List[string]]::new()
        $argsList.Add('delete')
        $argsList.Add($full)
        $argsList.Add('--yes')
        if ($Permanent) {
            $argsList.Add('--permanent')
            if (Test-FileDoCliOption -Operation 'delete' -Option '--no-undo') { $argsList.Add('--no-undo') }
        }
        $res = Invoke-FileDoJson -Operation 'delete' -Arguments $argsList.ToArray() -AllowExitCodes @(0, 11)
        if (($res.Ok -or $res.ExitCode -eq 11) -and -not (Test-Path -LiteralPath $full)) {
            return
        }
        if ($IgnoreErrors) {
            Set-FileDoStatNative 'filedo-failed'
            Remove-Item -LiteralPath $full -Recurse -Force -ErrorAction SilentlyContinue
            return
        }
        throw "filedo delete failed for '$Path' (exit $($res.ExitCode)): $($res.Friction)"
    }

    if ($IgnoreErrors) {
        Remove-Item -LiteralPath $full -Recurse -Force -ErrorAction SilentlyContinue
    } else {
        Remove-Item -LiteralPath $full -Recurse -Force
    }
    }
}

function New-FileDoZip {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Source,
        [Parameter(Mandatory)][string]$Destination,
        [switch]$IncludeRoot
    )
    $srcFull = ConvertTo-FileDoFullPath $Source
    $dstFull = ConvertTo-FileDoFullPath $Destination
    $dstParent = Split-Path -Parent $dstFull
    if ($dstParent) { New-FileDoDirectory -Path $dstParent }
    if (Test-Path -LiteralPath $dstFull) {
        Remove-FileDoItem -Path $dstFull -Permanent
    }

    Invoke-FileDoStep 'zip' 'backup' {
    # filedo backup packs directory contents at archive root unless --include-root is passed and supported,.
    if ((Test-FileDoCliOperation 'backup') -and (-not $IncludeRoot -or (Test-FileDoCliOption -Operation 'backup' -Option '--include-root'))) {
        $argsList = [System.Collections.Generic.List[string]]@('backup', $srcFull, 'to', $dstFull)
        if ($IncludeRoot) { $argsList.Add('--include-root') }
        $argsList.Add('y')
        $res = Invoke-FileDoJson -Operation 'backup' -Arguments $argsList.ToArray()
        if ($res.Ok -and (Test-Path -LiteralPath $dstFull -PathType Leaf)) {
            return
        }
        throw "filedo backup failed '$Source' -> '$Destination' (exit $($res.ExitCode)): $($res.Friction)"
    }

    if ($IncludeRoot -or -not (Test-Path -LiteralPath $srcFull -PathType Container)) {
        Compress-Archive -LiteralPath $srcFull -DestinationPath $dstFull -Force
    } else {
        $children = @(Get-ChildItem -LiteralPath $srcFull -Force | ForEach-Object { $_.FullName })
        Compress-Archive -LiteralPath $children -DestinationPath $dstFull -Force
    }
    }
}

function Expand-FileDoZip {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Archive,
        [Parameter(Mandatory)][string]$Destination,
        [switch]$Force
    )
    $arcFull = ConvertTo-FileDoFullPath $Archive
    $dstFull = ConvertTo-FileDoFullPath $Destination
    $dstParent = Split-Path -Parent $dstFull
    if ($dstParent) { New-FileDoDirectory -Path $dstParent }

    Invoke-FileDoStep 'unzip' 'restore' {
    if ((Test-FileDoCliOperation 'restore') -and (Test-FileDoCliOperation 'archive extract')) {
        $exists = Test-Path -LiteralPath $dstFull
        if ($exists -and $Force) {
            # `restore .. into-existing` never overwrites; `archive extract .. --replace` does, as -Force does.
            $res = Invoke-FileDoJson -Operation 'archive extract' -Arguments @('archive', 'extract', $arcFull, 'to', $dstFull, '--replace', '--permanent')
        } else {
            $argsList = [System.Collections.Generic.List[string]]@('restore', $arcFull, 'to', $dstFull)
            if ($exists) { $argsList.Add('into-existing') }
            $res = Invoke-FileDoJson -Operation 'restore' -Arguments $argsList.ToArray()
        }
        if ($res.Ok -and (Test-Path -LiteralPath $dstFull -PathType Container)) {
            return
        }
        throw "filedo restore failed '$Archive' -> '$Destination' (exit $($res.ExitCode)): $($res.Friction)"
    }

    Expand-Archive -LiteralPath $arcFull -DestinationPath $dstFull -Force:$Force
    }
}

function Test-FileDoProcessRunning {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Name
    )
    $exeName = if ($Name.EndsWith('.exe', [System.StringComparison]::OrdinalIgnoreCase)) { $Name } else { "$Name.exe" }
    Invoke-FileDoStep 'process-running' 'query processes' {
    $res = Invoke-FileDoJson -Operation 'query processes' -Arguments @('query', 'processes', '--name', $exeName)
    if ($res.Available -and $res.Ok -and $res.Json -and $res.Json.PSObject.Properties['data'] -and $res.Json.data -and $res.Json.data.PSObject.Properties['processes']) {
        return (@($res.Json.data.processes).Count -gt 0)
    }
    if ($res.Available) { Set-FileDoStatNative 'filedo-failed' }
    $short = [IO.Path]::GetFileNameWithoutExtension($Name)
    return [bool](Get-Process -Name $short -ErrorAction SilentlyContinue | Select-Object -First 1)
    }
}

function Wait-FileDoPid {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][int]$ProcessId,
        [string]$Timeout = '10s',
        [switch]$NoStat
    )
    Invoke-FileDoStep 'wait-pid' 'wait' -NoStat:$NoStat {
    $argsList = @('wait', '--pid', [string]$ProcessId, '--timeout', $Timeout, '--allow-missing')
    $res = Invoke-FileDoJson -Operation 'wait' -Arguments $argsList -AllowExitCodes @(0, 2)
    if ($res.Available) {
        return ($res.ExitCode -eq 0)
    }
    try {
        $p = Get-Process -Id $ProcessId -ErrorAction SilentlyContinue
        if (-not $p) { return $true }
        return $p.WaitForExit((ConvertTo-FileDoTimeoutMs $Timeout))
    } catch {
        return $true
    }
    }
}

function Wait-FileDoPath {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [Parameter(Mandatory)][ValidateSet('exists', 'absent', 'stable', 'unlocked')][string]$Condition,
        [string]$Timeout = '10s'
    )
    $full = ConvertTo-FileDoFullPath $Path
    Invoke-FileDoStep 'wait-path' 'wait' {
    $res = Invoke-FileDoJson -Operation 'wait' -Arguments @('wait', $full, "--$Condition", '--timeout', $Timeout) -AllowExitCodes @(0, 2)
    if ($res.Available) {
        return ($res.ExitCode -eq 0)
    }
    $deadline = [DateTime]::UtcNow.AddMilliseconds((ConvertTo-FileDoTimeoutMs $Timeout))
    while ([DateTime]::UtcNow -lt $deadline) {
        $exists = Test-Path -LiteralPath $full
        if ($Condition -eq 'exists' -and $exists) { return $true }
        if ($Condition -eq 'absent' -and -not $exists) { return $true }
        if ($Condition -in @('stable', 'unlocked') -and $exists) { return $true }
        Start-Sleep -Milliseconds 100
    }
    return $false
    }
}

function Get-FileDoProcessPath {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][int]$ProcessId
    )
    Invoke-FileDoStep 'process-path' 'query processes' {
    $res = Invoke-FileDoJson -Operation 'query processes' -Arguments @('query', 'processes', '--pid', [string]$ProcessId, '--details')
    if ($res.Available -and $res.ExitCode -eq 0 -and $res.Json -and $res.Json.PSObject.Properties['data'] -and $res.Json.data -and $res.Json.data.PSObject.Properties['processes']) {
        $proc = @($res.Json.data.processes) | Select-Object -First 1
        if ($null -ne $proc -and $proc.PSObject.Properties['path'] -and -not [string]::IsNullOrWhiteSpace([string]$proc.path)) {
            return [string]$proc.path
        }
    }
    if ($res.Available) { Set-FileDoStatNative 'filedo-failed' }
    try {
        $p = Get-Process -Id $ProcessId -ErrorAction SilentlyContinue
        if ($null -ne $p -and $p.PSObject.Properties['Path'] -and -not [string]::IsNullOrWhiteSpace([string]$p.Path)) {
            return [string]$p.Path
        }
    } catch {
        return $null
    }
    return $null
    }
}

function New-FileDoDirectory {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string[]]$Path
    )
    $missing = [System.Collections.Generic.List[string]]::new()
    $seen = [System.Collections.Generic.HashSet[string]]::new([System.StringComparer]::OrdinalIgnoreCase)
    foreach ($p in $Path) {
        if ([string]::IsNullOrWhiteSpace($p)) { continue }
        $full = ConvertTo-FileDoFullPath $p
        if ($seen.Add($full) -and -not [IO.Directory]::Exists($full)) {
            $missing.Add($full)
        }
    }
    if ($missing.Count -eq 0) {
        return
    }
    Invoke-FileDoStep 'mkdir' 'mkdir' {
    if (Test-FileDoCliOperation 'mkdir') {
        $argsList = [System.Collections.Generic.List[string]]::new()
        $argsList.Add('mkdir')
        foreach ($d in $missing) { $argsList.Add($d) }
        $argsList.Add('--permanent')
        if (Test-FileDoCliOption -Operation 'mkdir' -Option '--no-undo') {
            $argsList.Add('--no-undo')
        }
        $res = Invoke-FileDoJson -Operation 'mkdir' -Arguments $argsList.ToArray() -AllowExitCodes @(0)
        $allExist = $res.Ok
        if ($allExist) {
            foreach ($d in $missing) {
                if (-not [IO.Directory]::Exists($d)) { $allExist = $false; break }
            }
        }
        if ($allExist) {
            return
        }
        throw "filedo mkdir failed (exit $($res.ExitCode)): $($res.Friction)"
    }
    foreach ($d in $missing) {
        [void][IO.Directory]::CreateDirectory($d)
    }
    }
}

function Get-FileDoList {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [string]$Name = '',
        [switch]$Directories,
        [int]$Depth = 0
    )
    $full = ConvertTo-FileDoFullPath $Path
    if (-not (Test-Path -LiteralPath $full -PathType Container)) {
        return
    }
    $results = [System.Collections.Generic.List[object]]::new()
    Invoke-FileDoStep 'list' 'list' {
    $canUseFileDo = (Test-FileDoCliOperation 'list') -and
        (-not $Directories -or (Test-FileDoCliOption -Operation 'list' -Option '--dirs')) -and
        ($Depth -le 0 -or (Test-FileDoCliOption -Operation 'list' -Option '--depth'))

    if ($canUseFileDo) {
        $argsList = [System.Collections.Generic.List[string]]::new()
        $argsList.Add('list')
        $argsList.Add($full)
        if (-not [string]::IsNullOrWhiteSpace($Name)) {
            $argsList.Add('--name')
            $argsList.Add($Name)
        }
        if ($Directories) { $argsList.Add('--dirs') }
        if ($Depth -gt 0) {
            $argsList.Add('--depth')
            $argsList.Add([string]$Depth)
        }
        $res = Invoke-FileDoJson -Operation 'list' -Arguments $argsList.ToArray() -AllowExitCodes @(0)
        if (-not $res.Ok -or $null -eq $res.Json -or -not $res.Json.PSObject.Properties['data'] -or $null -eq $res.Json.data) {
            throw "filedo list failed for '$Path' (exit $($res.ExitCode)): $($res.Friction)"
        }
        $data = $res.Json.data
        $rawItems = if ($data.PSObject.Properties['entries'] -and $null -ne $data.entries) {
            @($data.entries)
        } elseif ($data.PSObject.Properties['files'] -and $null -ne $data.files) {
            @($data.files)
        } else {
            @()
        }
        foreach ($entry in $rawItems) {
            if ($null -eq $entry -or -not $entry.PSObject.Properties['path'] -or -not $entry.path) { continue }
            $rel = ([string]$entry.path).Replace('\', '/')
            $abs = [IO.Path]::GetFullPath((Join-Path $full ($rel.Replace('/', '\'))))
            $parent = [IO.Path]::GetDirectoryName($abs)
            $parentName = if ($parent) { [IO.Path]::GetFileName($parent) } else { '' }
            $lwt = [DateTime]::MinValue
            if ($entry.PSObject.Properties['modTime'] -and $entry.modTime) {
                $dto = [DateTimeOffset]::MinValue
                if ([DateTimeOffset]::TryParse([string]$entry.modTime, [ref]$dto)) {
                    $lwt = $dto.LocalDateTime
                }
            }
            $isDir = if ($entry.PSObject.Properties['isDir']) { [bool]$entry.isDir } else { [bool]$Directories }
            $sz = if ($entry.PSObject.Properties['sizeBytes']) { [long]$entry.sizeBytes } else { 0L }
            $results.Add([pscustomobject]@{
                FullName      = $abs
                RelativePath  = $rel
                Name          = [IO.Path]::GetFileName($abs)
                BaseName      = [IO.Path]::GetFileNameWithoutExtension($abs)
                DirectoryName = $parent
                Directory     = [pscustomobject]@{ Name = $parentName; FullName = $parent }
                IsDir         = $isDir
                SizeBytes     = $sz
                LastWriteTime = $lwt
            })
        }
        Complete-FileDoStat
        foreach ($item in ($results | Sort-Object RelativePath)) {
            $item
        }
        return
    }

    $gciParams = @{
        LiteralPath = $full
        ErrorAction = 'SilentlyContinue'
    }
    if ($Directories) { $gciParams['Directory'] = $true } else { $gciParams['File'] = $true }
    if (-not [string]::IsNullOrWhiteSpace($Name)) { $gciParams['Filter'] = $Name }
    if ($Depth -le 0) {
        $gciParams['Recurse'] = $true
    } elseif ($Depth -ge 2) {
        $gciParams['Recurse'] = $true
        $gciParams['Depth'] = ($Depth - 1)
    }

    $prefixLen = $full.TrimEnd('\', '/').Length + 1
    foreach ($item in @(Get-ChildItem @gciParams)) {
        $abs = $item.FullName
        $rel = if ($abs.Length -gt $prefixLen) { $abs.Substring($prefixLen).Replace('\', '/') } else { $item.Name }
        $parent = [IO.Path]::GetDirectoryName($abs)
        $parentName = if ($parent) { [IO.Path]::GetFileName($parent) } else { '' }
        $isDir = $item -is [IO.DirectoryInfo]
        $sz = if ($isDir) { 0L } else { [long]$item.Length }
        $results.Add([pscustomobject]@{
            FullName      = $abs
            RelativePath  = $rel
            Name          = $item.Name
            BaseName      = $item.BaseName
            DirectoryName = $parent
            Directory     = [pscustomobject]@{ Name = $parentName; FullName = $parent }
            IsDir         = $isDir
            SizeBytes     = $sz
            LastWriteTime = $item.LastWriteTime
        })
    }
    Complete-FileDoStat
    foreach ($item in ($results | Sort-Object RelativePath)) {
        $item
    }
    }
}

function Get-FileDoZipEntry {
    [CmdletBinding()]
    param([Parameter(Mandatory)][string]$Path)
    $full = ConvertTo-FileDoFullPath $Path
    Invoke-FileDoStep 'archive-list' 'archive list' {
    if (Test-FileDoCliOperation 'archive list') {
        $res = Invoke-FileDoJson -Operation 'archive list' -Arguments @('archive', 'list', $full) -AllowExitCodes @(0, 11)
        if (-not $res.Ok -or $res.ExitCode -ne 0) {
            $why = if ($res.Json -and $res.Json.PSObject.Properties['message']) { [string]$res.Json.message } else { [string]$res.Friction }
            throw "filedo archive list failed for '$Path' (exit $($res.ExitCode)): $why"
        }
        $data = if ($res.Json.PSObject.Properties['data']) { $res.Json.data } else { $null }
        $entries = if ($data -and $data.PSObject.Properties['entries']) { @($data.entries) } else { @() }
        foreach ($e in $entries) {
            if ($null -eq $e) { continue }
            $p = if ($e.PSObject.Properties['path']) { [string]$e.path } else { '' }
            $len = if ($e.PSObject.Properties['uncompressedSize']) { [long]$e.uncompressedSize } else { 0L }
            if ($p) { [pscustomobject]@{ Name = $p; Length = $len } }
        }
        return
    }
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [IO.Compression.ZipFile]::OpenRead($full)
    try {
        foreach ($e in $zip.Entries) { [pscustomobject]@{ Name = $e.FullName; Length = [long]$e.Length } }
    } finally {
        $zip.Dispose()
    }
    }
}

function Get-FileDoZipEntryText {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Path,
        [Parameter(Mandatory)][string]$Entry,
        [switch]$IgnoreCase,
        [object[]]$Listed
    )
    $full = ConvertTo-FileDoFullPath $Path
    $matching = { param($name) if ($IgnoreCase) { $name -ieq $Entry } else { $name -ceq $Entry } }
    $hasListed = $PSBoundParameters.ContainsKey('Listed')
    Invoke-FileDoStep 'archive-text' 'archive extract' {
    if ((Test-FileDoCliOperation 'archive list') -and (Test-FileDoCliOperation 'archive extract')) {
        # A listing is needed only to fold case (`--entry` is case-sensitive) or when the caller passed one.
        $stored = $Entry
        if ($IgnoreCase -or $hasListed) {
            if (-not $hasListed) { $Listed = @(Get-FileDoZipEntry -Path $full) }
            $stored = @($Listed | Where-Object { & $matching $_.Name } | ForEach-Object { $_.Name }) | Select-Object -First 1
            if (-not $stored) { return $null }
        }
        $tmp = Join-Path ([IO.Path]::GetTempPath()) ('deviceinfo-zip-entry-' + [guid]::NewGuid().ToString('N'))
        try {
            $res = Invoke-FileDoJson -Operation 'archive extract' -Arguments @('archive', 'extract', $full, '--entry', $stored, '--out', $tmp) -AllowExitCodes @(0, 11)
            # Exit 11 covers a missing archive too; only a missing entry is an answer.
            if ($res.ExitCode -eq 11 -and [string]$res.Json.message -like '*is not in*') { return $null }
            if (-not $res.Ok -or $res.ExitCode -ne 0) {
                throw "filedo archive extract failed for '$Entry' in '$Path' (exit $($res.ExitCode)): $($res.Friction)"
            }
            return [IO.File]::ReadAllText($tmp)
        } finally {
            if ([IO.File]::Exists($tmp)) { [IO.File]::Delete($tmp) }
        }
    }
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [IO.Compression.ZipFile]::OpenRead($full)
    try {
        $found = @($zip.Entries | Where-Object { & $matching $_.FullName }) | Select-Object -First 1
        if (-not $found) { return $null }
        $reader = [IO.StreamReader]::new($found.Open(), [Text.Encoding]::UTF8, $true)
        try { return $reader.ReadToEnd() } finally { $reader.Dispose() }
    } finally {
        $zip.Dispose()
    }
    }
}

# Runs a program under `filedo run --log`, streaming live output via `--echo` (stderr) and returning the child's own exit code.
function Invoke-FileDoRun {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$FilePath,
        [AllowEmptyCollection()][string[]]$Arguments = @(),
        [Parameter(Mandatory)][string]$LogPath,
        [switch]$Append,
        [switch]$Echo,
        [switch]$KeepDescendants,
        [string]$WorkingDirectory = '',
        [string]$Timeout = '',
        [string]$SilenceTimeout = ''
    )
    $fullLog = ConvertTo-FileDoFullPath $LogPath
    $logParent = [IO.Path]::GetDirectoryName($fullLog)
    if ($logParent -and -not [IO.Directory]::Exists($logParent)) {
        New-FileDoDirectory -Path $logParent
    }

    Invoke-FileDoStep 'run' 'run' {
        $cli = Resolve-FileDoCli
        $canUseFileDo = ($null -ne $cli) -and
            (Test-FileDoCliOperation 'run') -and
            (Test-FileDoCliOption -Operation 'run' -Option '--log') -and
            (-not $Echo -or (Test-FileDoCliOption -Operation 'run' -Option '--echo')) -and
            (-not $KeepDescendants -or (Test-FileDoCliOption -Operation 'run' -Option '--keep-descendants')) -and
            ([string]::IsNullOrWhiteSpace($WorkingDirectory) -or (Test-FileDoCliOption -Operation 'run' -Option '--cwd')) -and
            ([string]::IsNullOrWhiteSpace($Timeout) -or (Test-FileDoCliOption -Operation 'run' -Option '--timeout')) -and
            ([string]::IsNullOrWhiteSpace($SilenceTimeout) -or (Test-FileDoCliOption -Operation 'run' -Option '--silence-timeout'))

        if ($canUseFileDo) {
            $targetLog = if ($Append) {
                Join-Path ([IO.Path]::GetTempPath()) ('deviceinfo-run-' + [guid]::NewGuid().ToString('N') + '.log')
            } else {
                $fullLog
            }
            $argv = [System.Collections.Generic.List[string]]@('run', '--log', $targetLog)
            if ($Echo) { $argv.Add('--echo') }
            if ($KeepDescendants) { $argv.Add('--keep-descendants') }
            if (-not [string]::IsNullOrWhiteSpace($WorkingDirectory)) {
                $argv.Add('--cwd')
                $argv.Add((ConvertTo-FileDoFullPath $WorkingDirectory))
            }
            if (-not [string]::IsNullOrWhiteSpace($Timeout)) {
                $argv.Add('--timeout')
                $argv.Add($Timeout)
            }
            if (-not [string]::IsNullOrWhiteSpace($SilenceTimeout)) {
                $argv.Add('--silence-timeout')
                $argv.Add($SilenceTimeout)
            }
            if ($cli.NoHistOps.Contains('run')) { $argv.Add('nohist') }
            $argv.Add('--json')
            $argv.Add('--')
            $argv.Add($FilePath)
            foreach ($a in @($Arguments)) {
                if ($null -ne $a) { $argv.Add([string]$a) }
            }

            $savedEnc = $null
            $savedNativePref = $null
            $hasNativePref = (Get-Variable -Name 'PSNativeCommandUseErrorActionPreference' -ErrorAction SilentlyContinue)
            try {
                try {
                    $savedEnc = [Console]::OutputEncoding
                    [Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
                } catch {
                    $savedEnc = $null
                }
                if ($hasNativePref) {
                    $savedNativePref = $PSNativeCommandUseErrorActionPreference
                    $PSNativeCommandUseErrorActionPreference = $false
                }
                # Invoke without 2>&1 so --echo streams live to stderr while stdout carries only the JSON answer line.
                $stdoutLines = @(& $cli.Exe @($argv.ToArray()))
                $filedoExit = [int]$LASTEXITCODE
            } finally {
                if ($hasNativePref) { $PSNativeCommandUseErrorActionPreference = $savedNativePref }
                if ($null -ne $savedEnc) {
                    try { [Console]::OutputEncoding = $savedEnc } catch { }
                }
            }

            $lastLine = @($stdoutLines | ForEach-Object { ([string]$_).Trim() } | Where-Object { $_ }) | Select-Object -Last 1
            $parsed = $null
            if ($lastLine -and $lastLine.StartsWith('{')) {
                try { $parsed = $lastLine | ConvertFrom-Json } catch { $parsed = $null }
            }

            if ($filedoExit -eq 10 -or $null -eq $parsed) {
                $rawText = ($stdoutLines | ForEach-Object { [string]$_ }) -join "`n"
                $friction = if ($filedoExit -eq 10) {
                    "Command 'run' exited 10 (option/usage mismatch); falling back to native"
                } else {
                    "JSON parse friction on 'run' (exit $filedoExit): $(if ($lastLine) { $lastLine } else { 'empty output' })"
                }
                Write-FileDoFrictionRecord -Operation 'run' -Arguments $argv.ToArray() -ExitCode $filedoExit -Friction $friction -FixHint (Get-FileDoFrictionFixHint -Operation 'run' -ExitCode $filedoExit -FrictionText $friction -RawText $rawText) -RawTail $rawText
                Set-FileDoStatNative 'filedo-failed'
                if ($Append -and [IO.File]::Exists($targetLog)) {
                    try { [IO.File]::Delete($targetLog) } catch { }
                }
            } else {
                try {
                    $data = if ($parsed.PSObject.Properties['data']) { $parsed.data } else { $null }
                    if ($null -ne $data -and $data.PSObject.Properties['status'] -and ($data.status -in @('passed', 'failed')) -and $data.PSObject.Properties['exitCode']) {
                        $childExit = [int]$data.exitCode
                    } else {
                        $childExit = if ($filedoExit -ne 0) { [int]$filedoExit } else { 1 }
                        $msg = if ($parsed.PSObject.Properties['message'] -and $parsed.message) { [string]$parsed.message } else { '' }
                        if ($msg) {
                            if ($Echo) { [Console]::Error.WriteLine($msg) }
                            [IO.File]::AppendAllText($targetLog, $msg + [Environment]::NewLine, [Text.UTF8Encoding]::new($false))
                        }
                    }
                    if (-not $Append -and -not [IO.File]::Exists($fullLog)) {
                        [IO.File]::WriteAllBytes($fullLog, [byte[]]@())
                    }
                } finally {
                    if ($Append -and $targetLog -ne $fullLog -and [IO.File]::Exists($targetLog)) {
                        try {
                            $srcStream = [IO.File]::Open($targetLog, 'Open', 'Read', 'ReadWrite')
                            try {
                                $dstStream = [IO.File]::Open($fullLog, 'Append', 'Write', 'Read')
                                try {
                                    $srcStream.CopyTo($dstStream)
                                } finally {
                                    $dstStream.Dispose()
                                }
                            } finally {
                                $srcStream.Dispose()
                            }
                        } finally {
                            try { [IO.File]::Delete($targetLog) } catch { }
                        }
                    }
                }

                $stat = Get-FileDoStat
                if ($null -ne $stat) {
                    $stat.Way = 'filedo'
                    $stat.ExitCode = $childExit
                }
                $global:LASTEXITCODE = $childExit
                return [int]$childExit
            }
        }

        # Native fallback when filedo.exe is absent, disabled, older than requested options, or exited 10.
        $utf8 = [Text.UTF8Encoding]::new($false)
        $writer = [IO.StreamWriter]::new($fullLog, [bool]$Append, $utf8)
        $writer.AutoFlush = $true
        $pushed = $false
        $savedNativePref = $null
        $hasNativePref = (Get-Variable -Name 'PSNativeCommandUseErrorActionPreference' -ErrorAction SilentlyContinue)
        $code = 1
        try {
            if (-not [string]::IsNullOrWhiteSpace($WorkingDirectory)) {
                Push-Location -LiteralPath (ConvertTo-FileDoFullPath $WorkingDirectory)
                $pushed = $true
            }
            if ($hasNativePref) {
                $savedNativePref = $PSNativeCommandUseErrorActionPreference
                $PSNativeCommandUseErrorActionPreference = $false
            }
            $global:LASTEXITCODE = 0
            & $FilePath @Arguments 2>&1 | ForEach-Object {
                $s = "$_"
                $writer.WriteLine($s)
                if ($Echo) { [Console]::Error.WriteLine($s) }
            }
            $code = [int]$LASTEXITCODE
        } catch {
            $errMsg = $_.Exception.Message
            $writer.WriteLine($errMsg)
            if ($Echo) { [Console]::Error.WriteLine($errMsg) }
            $code = 1
        } finally {
            if ($hasNativePref) { $PSNativeCommandUseErrorActionPreference = $savedNativePref }
            if ($pushed) { Pop-Location }
            $writer.Dispose()
        }

        $stat = Get-FileDoStat
        if ($null -ne $stat) {
            $stat.ExitCode = $code
        }
        $global:LASTEXITCODE = $code
        return [int]$code
    }
}
