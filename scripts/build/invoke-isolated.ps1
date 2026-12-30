#requires -Version 7.0
<#
.SYNOPSIS
    Runs a repository script in a child process whose stdout and stderr are files, and streams those files back to
    the caller while they grow.

.DESCRIPTION
    A Gradle daemon born under an agent's tool call inherits that call's stdout handle and outlives the build. While
    that handle is a pipe the end of stream never arrives, and the call stays blocked until the tool's own timeout,
    long after the script finished (measured in FastMediaSorter, where this mechanism was ported from: nine minutes).
    The child is therefore handed files, never the caller's pipe, and whatever it spawns may hold those files for
    hours without the caller noticing: the caller sees end of stream the moment the child itself exits.

    Redirecting is necessary but not sufficient: .NET turns handle inheritance on precisely when a stream is
    redirected, so CreateProcess would copy the caller's pipe into the child as an unnamed extra handle and carry it
    on into gradlew and the daemon. Block-StdHandleInheritance clears the inherit flag of this process's own stdout
    and stderr handles before the start, which is the half that closes the hole. stdin is left alone on purpose.

    Colour is lost (the child's host is a file), which is why a.ps1 uses this only when its own stdout is already
    redirected, that is, when a pipe is what is being protected.

.PARAMETER ScriptPath
    Absolute path of the .ps1 to run.

.PARAMETER Arguments
    Already flattened argument list, handed to the child verbatim.

.PARAMETER LogDirectory
    Where the two stream files go. Default: temp/isolated-stdout under the repository root (ignored by git).

.PARAMETER WorkingDirectory
    Working directory of the child. Default: the caller's own.

.NOTES
    Exit codes: 2 the child could not be started, nothing ran; any other code is the child's own, forwarded verbatim.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$ScriptPath,
    [string[]]$Arguments = @(),
    [string]$LogDirectory,
    [string]$WorkingDirectory
)

$ErrorActionPreference = 'Stop'

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
. (Join-Path $repoRoot 'scripts\filedo-cli.ps1')
if (-not $LogDirectory) { $LogDirectory = Join-Path $repoRoot 'temp\isolated-stdout' }
New-FileDoDirectory -Path $LogDirectory
if (-not $WorkingDirectory) { $WorkingDirectory = (Get-Location).Path }

# Every run leaves two files behind; a day is long enough to still hold the log of the build being investigated.
foreach ($oldLog in @(Get-FileDoList -Path $LogDirectory -Name 'run-*.log' -Depth 1 |
    Where-Object { $_.LastWriteTime -lt (Get-Date).AddDays(-1) })) {
    Remove-FileDoItem -Path $oldLog.FullName -Permanent -IgnoreErrors
}

$stamp = Get-Date -Format 'yyyyMMdd-HHmmss-fff'
$outPath = Join-Path $LogDirectory "run-$stamp.out.log"
$errPath = Join-Path $LogDirectory "run-$stamp.err.log"
# Created up front: the reader opens them on its first poll, which can come before the child writes a byte.
Write-FileDoBytes -Path $outPath -Bytes ([byte[]]@())
Write-FileDoBytes -Path $errPath -Bytes ([byte[]]@())

# The running interpreter, not the name 'pwsh': a.ps1 may have been started by an absolute path or a shim.
$pwshExe = Get-FileDoProcessPath -ProcessId $PID
if (-not $pwshExe) { $pwshExe = 'pwsh' }

function ConvertTo-QuotedArgument {
    param([string]$Value)
    # Start-Process joins an argument array with plain spaces and quotes nothing, so one pre-quoted command line is
    # built here, following CommandLineToArgvW: a backslash run before a quote doubles, and so does a trailing one.
    if ($Value -eq '') { return '""' }
    if ($Value -notmatch '[\s"]') { return $Value }
    $escaped = $Value -replace '(\\*)"', '$1$1\"'
    $escaped = $escaped -replace '(\\+)$', '$1$1'
    return '"' + $escaped + '"'
}

$childArgs = @('-NoProfile', '-File', $ScriptPath) + $Arguments
$childCommandLine = (($childArgs | ForEach-Object { ConvertTo-QuotedArgument $_ }) -join ' ')

function Block-StdHandleInheritance {
    if (-not $IsWindows) { return }
    if (-not ('DeviceInfo.StdHandles' -as [type])) {
        Add-Type -Namespace DeviceInfo -Name StdHandles -MemberDefinition @'
[System.Runtime.InteropServices.DllImport("kernel32.dll", SetLastError = true)]
public static extern System.IntPtr GetStdHandle(int nStdHandle);
[System.Runtime.InteropServices.DllImport("kernel32.dll", SetLastError = true)]
public static extern bool SetHandleInformation(System.IntPtr hObject, uint dwMask, uint dwFlags);
'@
    }
    $handleFlagInherit = 1
    foreach ($stdHandleId in -11, -12) {
        $handle = [DeviceInfo.StdHandles]::GetStdHandle($stdHandleId)
        if ($handle -ne [IntPtr]::Zero -and $handle -ne [IntPtr](-1)) {
            # Best effort: a console handle in some hosts refuses the call, and that is the interactive case.
            [void][DeviceInfo.StdHandles]::SetHandleInformation($handle, $handleFlagInherit, 0)
        }
    }
}

Block-StdHandleInheritance

try {
    $proc = Start-Process -FilePath $pwshExe -ArgumentList $childCommandLine `
        -RedirectStandardOutput $outPath -RedirectStandardError $errPath `
        -WorkingDirectory $WorkingDirectory -NoNewWindow -PassThru
}
catch {
    Write-Error "invoke-isolated: could not start the child process - $($_.Exception.Message)" -ErrorAction Continue
    exit 2
}

# Read forward from a byte offset instead of re-reading the file: a long build writes tens of thousands of lines.
$offsets = @{ $outPath = 0L; $errPath = 0L }

function Write-NewText {
    param([string]$Path, [switch]$ToErrorStream, [switch]$NoStat)
    if (-not (Test-FileDoPath -Path $Path)) { return }
    # The child holds the same file open for writing for its whole life; the helper reads shared.
    $bytes = Read-FileDoBytes -Path $Path -Offset $offsets[$Path] -NoStat:$NoStat
    if ($bytes.Length -eq 0) { return }
    $offsets[$Path] += $bytes.Length
    $reader = [System.IO.StreamReader]::new([System.IO.MemoryStream]::new($bytes))
    $text = $reader.ReadToEnd()
    if ($text) {
        if ($ToErrorStream) { [Console]::Error.Write($text) } else { [Console]::Out.Write($text) }
    }
}

$ticks = 0
while (-not $proc.HasExited) {
    Write-NewText -Path $outPath -NoStat:($ticks -gt 0)
    Write-NewText -Path $errPath -ToErrorStream -NoStat:($ticks -gt 0)
    # One statistics row per run, not one per tick.
    $tick = [Diagnostics.Stopwatch]::StartNew()
    [void](Wait-FileDoPid -ProcessId $proc.Id -Timeout '200ms' -NoStat:($ticks++ -gt 0))
    # A refused or failed wait answers at once: keep the poll from spinning.
    if (-not $proc.HasExited -and $tick.ElapsedMilliseconds -lt 100) { Wait-FileDoDuration '200ms' }
}

# The child can write between the last poll and its exit; flush once more after the wait.
$proc.WaitForExit()
Write-NewText -Path $outPath
Write-NewText -Path $errPath -ToErrorStream

exit $proc.ExitCode
