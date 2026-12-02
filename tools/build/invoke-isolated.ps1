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
if (-not $LogDirectory) { $LogDirectory = Join-Path $repoRoot 'temp\isolated-stdout' }
if (-not (Test-Path -LiteralPath $LogDirectory)) { New-Item -ItemType Directory -Path $LogDirectory -Force | Out-Null }
if (-not $WorkingDirectory) { $WorkingDirectory = (Get-Location).Path }

# Every run leaves two files behind; a day is long enough to still hold the log of the build being investigated.
Get-ChildItem -LiteralPath $LogDirectory -Filter 'run-*.log' -File -ErrorAction SilentlyContinue |
    Where-Object { $_.LastWriteTime -lt (Get-Date).AddDays(-1) } |
    Remove-Item -Force -ErrorAction SilentlyContinue

$stamp = Get-Date -Format 'yyyyMMdd-HHmmss-fff'
$outPath = Join-Path $LogDirectory "run-$stamp.out.log"
$errPath = Join-Path $LogDirectory "run-$stamp.err.log"
# Created up front: the reader opens them on its first poll, which can come before the child writes a byte.
New-Item -ItemType File -Path $outPath -Force | Out-Null
New-Item -ItemType File -Path $errPath -Force | Out-Null

# The running interpreter, not the name 'pwsh': a.ps1 may have been started by an absolute path or a shim.
$pwshExe = (Get-Process -Id $PID).Path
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
    param([string]$Path, [switch]$ToErrorStream)
    if (-not (Test-Path -LiteralPath $Path)) { return }
    # ReadWrite sharing: the child holds the same file open for writing for its whole life.
    $stream = [System.IO.File]::Open($Path, 'Open', 'Read', 'ReadWrite')
    try {
        if ($stream.Length -le $offsets[$Path]) { return }
        [void]$stream.Seek($offsets[$Path], 'Begin')
        $reader = New-Object System.IO.StreamReader($stream)
        $text = $reader.ReadToEnd()
        $offsets[$Path] = $stream.Length
        if ($text) {
            if ($ToErrorStream) { [Console]::Error.Write($text) } else { [Console]::Out.Write($text) }
        }
    }
    finally { $stream.Dispose() }
}

while (-not $proc.HasExited) {
    Write-NewText -Path $outPath
    Write-NewText -Path $errPath -ToErrorStream
    Start-Sleep -Milliseconds 200
}

# The child can write between the last poll and its exit; flush once more after the wait.
$proc.WaitForExit()
Write-NewText -Path $outPath
Write-NewText -Path $errPath -ToErrorStream

exit $proc.ExitCode
