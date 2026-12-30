#requires -Version 7.0
<#
.SYNOPSIS
    Fast self-test of scripts/filedo-cli.ps1 covering live FileDO mode and native fallback mode (DEVINF-0121).
#>
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

. (Join-Path $PSScriptRoot 'filedo-cli.ps1')

$script:Passed = 0
$script:Failed = 0

function Assert-Eq {
    param([string]$Label, $Actual, $Expected)
    if ($Actual -ceq $Expected) {
        $script:Passed++
        Write-Host "  PASS $Label" -ForegroundColor Green
    } else {
        $script:Failed++
        Write-Host "  FAIL $Label (expected: '$Expected' | actual: '$Actual')" -ForegroundColor Red
    }
}

function Assert-True {
    param([string]$Label, [bool]$Condition, [string]$Detail = '')
    if ($Condition) {
        $script:Passed++
        Write-Host "  PASS $Label" -ForegroundColor Green
    } else {
        $script:Failed++
        Write-Host "  FAIL $Label$(if ($Detail) { ": $Detail" })" -ForegroundColor Red
    }
}

$work = Join-Path ([IO.Path]::GetTempPath()) ('deviceinfo-filedo-cli-' + [Guid]::NewGuid().ToString('N').Substring(0, 8))
$origDisable = $env:FILEDO_CLI_DISABLE
$origExe = $env:FILEDO_CLI_EXE

function Invoke-ModeSuite {
    param([string]$ModeName, [bool]$DisableCli)

    Write-Host "=== $ModeName ==="
    $env:FILEDO_CLI_DISABLE = if ($DisableCli) { '1' } else { $null }
    $env:FILEDO_CLI_EXE = $null
    Reset-FileDoCliCache

    $cli = Resolve-FileDoCli
    if ($DisableCli) {
        Assert-True "$ModeName`: Resolve-FileDoCli returns null when disabled" ($null -eq $cli)
        Assert-True "$ModeName`: Test-FileDoCliOperation returns false when disabled" (-not (Test-FileDoCliOperation 'hash'))
    } else {
        Assert-True "$ModeName`: Resolve-FileDoCli finds filedo" ($null -ne $cli -and (Test-Path -LiteralPath $cli.Exe -PathType Leaf))
        Assert-True "$ModeName`: hash operation advertised" (Test-FileDoCliOperation 'hash')
        Assert-True "$ModeName`: copy/move/delete/backup/restore/wait advertised" (
            (Test-FileDoCliOperation 'copy') -and (Test-FileDoCliOperation 'move') -and
            (Test-FileDoCliOperation 'delete') -and (Test-FileDoCliOperation 'backup') -and
            (Test-FileDoCliOperation 'restore') -and (Test-FileDoCliOperation 'wait')
        )
        Assert-True "$ModeName`: nohist advertised on hash and query processes, omitted on hist" (
            $cli.NoHistOps.Contains('hash') -and $cli.NoHistOps.Contains('query processes') -and (-not $cli.NoHistOps.Contains('hist'))
        )
        Assert-True "$ModeName`: new FileDO options advertised (copy --keep-empty-dirs, backup --include-root, list --dirs)" (
            (Test-FileDoCliOption 'copy' '--keep-empty-dirs') -and
            (Test-FileDoCliOption 'backup' '--include-root') -and
            (Test-FileDoCliOption 'list' '--dirs')
        )
        Assert-True "$ModeName`: mkdir and archive list/extract advertised" (
            (Test-FileDoCliOperation 'mkdir') -and
            (Test-FileDoCliOperation 'archive list') -and
            (Test-FileDoCliOperation 'archive extract')
        )
        Assert-True "$ModeName`: run with --echo and --keep-descendants advertised" (
            (Test-FileDoCliOperation 'run') -and
            (Test-FileDoCliOption 'run' '--echo') -and
            (Test-FileDoCliOption 'run' '--keep-descendants')
        )
    }

    $root = Join-Path $work $ModeName
    $srcDir = Join-Path $root 'src'
    $subDir = Join-Path $srcDir 'nested'
    $emptyDir = Join-Path $srcDir 'empty-sub'
    [void][IO.Directory]::CreateDirectory($subDir)
    [void][IO.Directory]::CreateDirectory($emptyDir)

    $f1 = Join-Path $srcDir 'alpha.txt'
    $f2 = Join-Path $subDir 'beta.txt'
    $utf8 = [Text.UTF8Encoding]::new($false)
    [IO.File]::WriteAllText($f1, "alpha-content`n", $utf8)
    [IO.File]::WriteAllText($f2, "beta-content`n", $utf8)

    $expectedF1 = (Get-FileHash -LiteralPath $f1 -Algorithm SHA256).Hash.ToLowerInvariant()
    $expectedF2 = (Get-FileHash -LiteralPath $f2 -Algorithm SHA256).Hash.ToLowerInvariant()

    Assert-Eq "$ModeName`: Get-FileDoSha256 lower" (Get-FileDoSha256 -Path $f1) $expectedF1
    Assert-Eq "$ModeName`: Get-FileDoSha256 upper" (Get-FileDoSha256 -Path $f1 -Upper) $expectedF1.ToUpperInvariant()

    $dirMap = Get-FileDoDirSha256Map -Path $srcDir
    Assert-Eq "$ModeName`: Get-FileDoDirSha256Map rel alpha" $dirMap['alpha.txt'] $expectedF1
    Assert-Eq "$ModeName`: Get-FileDoDirSha256Map rel nested/beta" $dirMap['nested/beta.txt'] $expectedF2
    Assert-Eq "$ModeName`: Get-FileDoDirSha256Map abs alpha" $dirMap[$f1] $expectedF1

    # Single-file copy and replace
    $copyFile = Join-Path $root 'copy/alpha-copy.txt'
    Copy-FileDoItem -Source $f1 -Destination $copyFile -Replace -Permanent
    Assert-Eq "$ModeName`: Copy-FileDoItem file hash matches" (Get-FileDoSha256 -Path $copyFile) $expectedF1

    # Directory copy preserves files and empty subdirectories
    $copyDir = Join-Path $root 'dir-copy'
    Copy-FileDoItem -Source $srcDir -Destination $copyDir -Replace -Permanent
    Assert-Eq "$ModeName`: Copy-FileDoItem dir nested file" (Get-FileDoSha256 -Path (Join-Path $copyDir 'nested/beta.txt')) $expectedF2
    Assert-True "$ModeName`: Copy-FileDoItem dir preserves empty subdir" (Test-Path -LiteralPath (Join-Path $copyDir 'empty-sub') -PathType Container)

    # Atomic move with replace
    $moveSrc = Join-Path $root 'move-src.txt'
    $moveDst = Join-Path $root 'move-dst.txt'
    [IO.File]::WriteAllText($moveSrc, "v2`n", $utf8)
    [IO.File]::WriteAllText($moveDst, "v1`n", $utf8)
    Move-FileDoItem -Source $moveSrc -Destination $moveDst -Replace -Permanent
    Assert-True "$ModeName`: Move-FileDoItem removes source and replaces target" (
        (-not (Test-Path -LiteralPath $moveSrc)) -and ([IO.File]::ReadAllText($moveDst) -eq "v2`n")
    )

    # Zip backup + restore (including .apks extension, -IncludeRoot, zip entry list/read, and overwrite of existing target)
    $zipPath = Join-Path $root 'bundle.zip'
    New-FileDoZip -Source $srcDir -Destination $zipPath
    Assert-True "$ModeName`: New-FileDoZip writes .zip archive" (Test-Path -LiteralPath $zipPath -PathType Leaf)

    $zipEntries = @(Get-FileDoZipEntry -Path $zipPath)
    Assert-True "$ModeName`: Get-FileDoZipEntry lists alpha.txt" (@($zipEntries | Where-Object { $_.Name -eq 'alpha.txt' }).Count -eq 1)
    Assert-Eq "$ModeName`: Get-FileDoZipEntryText reads alpha.txt" (Get-FileDoZipEntryText -Path $zipPath -Entry 'alpha.txt') "alpha-content`n"
    Assert-True "$ModeName`: Get-FileDoZipEntryText returns null on missing entry" ($null -eq (Get-FileDoZipEntryText -Path $zipPath -Entry 'no-such-entry.txt'))

    $zipWithRootPath = Join-Path $root 'bundle-root.zip'
    New-FileDoZip -Source $srcDir -Destination $zipWithRootPath -IncludeRoot
    $zipRootEntries = @(Get-FileDoZipEntry -Path $zipWithRootPath)
    Assert-True "$ModeName`: New-FileDoZip -IncludeRoot prefixes src/" (@($zipRootEntries | Where-Object { $_.Name -eq 'src/alpha.txt' }).Count -eq 1)

    $apksPath = Join-Path $root 'bundle.apks'
    Copy-FileDoItem -Source $zipPath -Destination $apksPath -Replace -Permanent

    $unzipDir = Join-Path $root 'unzipped'
    [void][IO.Directory]::CreateDirectory($unzipDir)
    [IO.File]::WriteAllText((Join-Path $unzipDir 'stale.txt'), 'stale', $utf8)
    Expand-FileDoZip -Archive $apksPath -Destination $unzipDir -Force
    Assert-Eq "$ModeName`: Expand-FileDoZip extracts .apks root file without nesting" (Get-FileDoSha256 -Path (Join-Path $unzipDir 'alpha.txt')) $expectedF1
    Assert-Eq "$ModeName`: Expand-FileDoZip extracts .apks nested file" (Get-FileDoSha256 -Path (Join-Path $unzipDir 'nested/beta.txt')) $expectedF2

    # Process query & executable path
    Assert-True "$ModeName`: Test-FileDoProcessRunning detects pwsh" (Test-FileDoProcessRunning -Name 'pwsh.exe')
    Assert-True "$ModeName`: Test-FileDoProcessRunning returns false for bogus process" (-not (Test-FileDoProcessRunning -Name 'nonexistent-deviceinfo-proc-xyz.exe'))
    $selfExe = Get-FileDoProcessPath -ProcessId $PID
    Assert-True "$ModeName`: Get-FileDoProcessPath returns existing pwsh.exe" ($selfExe -and ($selfExe -like '*pwsh.exe') -and (Test-Path -LiteralPath $selfExe -PathType Leaf))

    # Directory creation (nested + batch + already-existing no-op)
    $mkNested = Join-Path $root 'mk/a/b'
    $mkBatch1 = Join-Path $root 'mk-batch1'
    $mkBatch2 = Join-Path $root 'mk-batch2'
    New-FileDoDirectory -Path $mkNested
    New-FileDoDirectory -Path @($mkBatch1, $mkBatch2, $mkNested)
    Assert-True "$ModeName`: New-FileDoDirectory creates nested and batch dirs" (
        (Test-Path -LiteralPath $mkNested -PathType Container) -and
        (Test-Path -LiteralPath $mkBatch1 -PathType Container) -and
        (Test-Path -LiteralPath $mkBatch2 -PathType Container)
    )

    # List files and directories across depths
    $listAll = @(Get-FileDoList -Path $srcDir)
    $listDepth1 = @(Get-FileDoList -Path $srcDir -Depth 1)
    $listDepth2 = @(Get-FileDoList -Path $srcDir -Name '*.txt' -Depth 2)
    $listDirs1 = @(Get-FileDoList -Path $srcDir -Directories -Depth 1)
    $listMissing = @(Get-FileDoList -Path (Join-Path $root 'no-such-dir'))
    Assert-Eq "$ModeName`: Get-FileDoList recursive file count" $listAll.Count 2
    Assert-Eq "$ModeName`: Get-FileDoList depth 1 file count" $listDepth1.Count 1
    Assert-Eq "$ModeName`: Get-FileDoList depth 1 file Name" $listDepth1[0].Name 'alpha.txt'
    Assert-Eq "$ModeName`: Get-FileDoList depth 1 file BaseName" $listDepth1[0].BaseName 'alpha'
    Assert-Eq "$ModeName`: Get-FileDoList depth 2 wildcard count" $listDepth2.Count 2
    Assert-Eq "$ModeName`: Get-FileDoList depth 2 nested RelativePath" $listDepth2[1].RelativePath 'nested/beta.txt'
    Assert-Eq "$ModeName`: Get-FileDoList depth 2 nested Directory.Name" $listDepth2[1].Directory.Name 'nested'
    Assert-Eq "$ModeName`: Get-FileDoList dirs depth 1 count" $listDirs1.Count 2
    Assert-Eq "$ModeName`: Get-FileDoList missing dir returns empty" $listMissing.Count 0

    # Wait helpers
    Assert-True "$ModeName`: Wait-FileDoPath exists" (Wait-FileDoPath -Path $f1 -Condition 'exists' -Timeout '2s')
    Assert-True "$ModeName`: Wait-FileDoPath absent" (Wait-FileDoPath -Path (Join-Path $root 'no-such-file') -Condition 'absent' -Timeout '2s')
    Assert-True "$ModeName`: Wait-FileDoPid already-exited PID returns true" (Wait-FileDoPid -ProcessId 999999 -Timeout '1s')

    # Existence: the answer of Test-Path for each shape of path
    $odd = Join-Path $root 'odd dir [x] ё'
    [void][IO.Directory]::CreateDirectory($odd)
    $empty = Join-Path $odd 'пустой [1].txt'
    [IO.File]::WriteAllBytes($empty, [byte[]]@())
    $differs = foreach ($p in $empty, "$empty\", $odd, "$odd\", (Join-Path $odd 'nope'), 'NUL') {
        foreach ($type in 'Any', 'Leaf', 'Container') {
            if ((Test-FileDoPath -Path $p -PathType $type) -ne (Test-Path -LiteralPath $p -PathType $type)) { "$p ($type)" }
        }
    }
    Assert-True "$ModeName`: Test-FileDoPath answers as Test-Path" (-not $differs) "$differs"

    # Bytes and text, both directions, byte for byte
    $cases = [ordered]@{
        'empty'    = [byte[]]@()
        'bom crlf' = [byte[]](0xEF, 0xBB, 0xBF, 0x61, 0x0D, 0x0A, 0x62, 0x0A)
        'non-utf8' = [byte[]](0xC0, 0xC1, 0x00, 0xFF)
        'large'    = [byte[]]::new(1200000)
    }
    foreach ($case in $cases.Keys) {
        $file = Join-Path $odd "$case.bin"
        Write-FileDoBytes -Path $file -Bytes ([byte[]]@(1))
        Write-FileDoBytes -Path $file -Bytes $cases[$case]
        Assert-Eq "$ModeName`: Write-FileDoBytes $case" ([Convert]::ToHexString([IO.File]::ReadAllBytes($file))) ([Convert]::ToHexString($cases[$case]))
        $read = Read-FileDoBytes -Path $file
        Assert-True "$ModeName`: Read-FileDoBytes $case" ($read -is [byte[]] -and [Convert]::ToHexString($read) -ceq [Convert]::ToHexString($cases[$case]))
        Assert-Eq "$ModeName`: Read-FileDoText $case" (Read-FileDoText -Path $file) ([IO.File]::ReadAllText($file))
        Assert-Eq "$ModeName`: Read-FileDoLines $case" (@(Read-FileDoLines -Path $file) -join '|') (@([IO.File]::ReadAllLines($file)) -join '|')
    }
    $textFile = Join-Path $odd 'text.txt'
    Write-FileDoText -Path $textFile -Text "привет`r`nx`n"
    Assert-Eq "$ModeName`: Write-FileDoText without BOM" ([Convert]::ToHexString([IO.File]::ReadAllBytes($textFile))) ([Convert]::ToHexString($utf8.GetBytes("привет`r`nx`n")))
    Write-FileDoText -Path $textFile -Text 'a' -Bom
    Assert-Eq "$ModeName`: Write-FileDoText -Bom" ([Convert]::ToHexString([IO.File]::ReadAllBytes($textFile))) 'EFBBBF61'
    Write-FileDoText -Path $textFile -Text ''
    Assert-Eq "$ModeName`: Write-FileDoText empty" ([IO.FileInfo]::new($textFile).Length) 0
    $threw = $false
    try { Read-FileDoBytes -Path (Join-Path $odd 'nope') | Out-Null } catch { $threw = $true }
    Assert-True "$ModeName`: Read-FileDoBytes throws on a missing file" $threw

    # Tail read of a file its writer still holds open
    $live = Join-Path $odd 'live.log'
    $writer = [IO.FileStream]::new($live, 'Create', 'Write', 'Read')
    try {
        $liveBytes = $utf8.GetBytes("первая`r`nвторая`r`n")
        $writer.Write($liveBytes, 0, $liveBytes.Length)
        $writer.Flush()
        foreach ($offset in 0, 14, $liveBytes.Length, 1000) {
            $expected = if ($offset -lt $liveBytes.Length) { [Convert]::ToHexString($liveBytes, $offset, $liveBytes.Length - $offset) } else { '' }
            Assert-Eq "$ModeName`: Read-FileDoBytes -Offset $offset of a live file" ([Convert]::ToHexString((Read-FileDoBytes -Path $live -Offset $offset))) $expected
        }
    } finally { $writer.Dispose() }

    # Append against Add-Content: a new file, no final line break, a BOM; an empty list writes nothing
    $appendLines = @('q "w" [x] привет', '', "tail`r")
    foreach ($case in 'new', 'no-newline', 'bom') {
        $mine = Join-Path $odd "append-$case.log"
        $reference = Join-Path $odd "append-$case-reference.log"
        foreach ($f in $mine, $reference) {
            if ($case -eq 'no-newline') { [IO.File]::WriteAllText($f, 'a', $utf8) }
            elseif ($case -eq 'bom') { [IO.File]::WriteAllText($f, "a`r`n", [Text.UTF8Encoding]::new($true)) }
            elseif ([IO.File]::Exists($f)) { [IO.File]::Delete($f) }
        }
        Add-FileDoLines -Path $mine -Lines $appendLines
        Add-FileDoLines -Path $mine -Lines @()
        $appendLines | Add-Content -LiteralPath $reference
        Assert-Eq "$ModeName`: Add-FileDoLines $case" ([Convert]::ToHexString([IO.File]::ReadAllBytes($mine))) ([Convert]::ToHexString([IO.File]::ReadAllBytes($reference)))
    }

    # Size and times of one file
    $info = Get-FileDoFileInfo -Path $textFile
    $item = Get-Item -LiteralPath $textFile
    Assert-Eq "$ModeName`: Get-FileDoFileInfo length" $info.Length $item.Length
    Assert-Eq "$ModeName`: Get-FileDoFileInfo LastWriteTimeUtc" $info.LastWriteTimeUtc.Ticks $item.LastWriteTimeUtc.Ticks
    Assert-Eq "$ModeName`: Get-FileDoFileInfo LastWriteTime" $info.LastWriteTime.ToString('o') $item.LastWriteTime.ToString('o')
    $threw = $false
    try { Get-FileDoFileInfo -Path (Join-Path $odd 'nope') | Out-Null } catch { $threw = $true }
    Assert-True "$ModeName`: Get-FileDoFileInfo throws on a missing file" $threw

    # Fixed pause
    $watch = [Diagnostics.Stopwatch]::StartNew()
    Wait-FileDoDuration -Duration '100ms'
    Assert-True "$ModeName`: Wait-FileDoDuration waits" ($watch.ElapsedMilliseconds -ge 90)

    # -Force over colliding names, a case-folded entry name, a .apks written directly
    [IO.File]::WriteAllText((Join-Path $unzipDir 'alpha.txt'), 'old', $utf8)
    Expand-FileDoZip -Archive $apksPath -Destination $unzipDir -Force
    Assert-Eq "$ModeName`: Expand-FileDoZip -Force overwrites" (Get-FileDoSha256 -Path (Join-Path $unzipDir 'alpha.txt')) $expectedF1
    Assert-Eq "$ModeName`: Get-FileDoZipEntryText -IgnoreCase" (Get-FileDoZipEntryText -Path $zipPath -Entry 'ALPHA.TXT' -IgnoreCase) "alpha-content`n"
    Assert-True "$ModeName`: Get-FileDoZipEntryText keeps case by default" ($null -eq (Get-FileDoZipEntryText -Path $zipPath -Entry 'ALPHA.TXT'))

    # Supervised run: pass, fail exit-code preservation, append order, quiet overwrite, missing exe
    $runOkLog = Join-Path $odd 'run-ok.log'
    $runOkExit = Invoke-FileDoRun -FilePath 'cmd.exe' -Arguments @('/c', 'echo run-ok-out& echo run-ok-err 1>&2& exit /b 0') -LogPath $runOkLog -Echo -KeepDescendants
    $runOkText = [IO.File]::ReadAllText($runOkLog)
    Assert-True "$ModeName`: Invoke-FileDoRun pass returns single int 0" ((@($runOkExit).Count -eq 1) -and ($runOkExit -eq 0))
    Assert-True "$ModeName`: Invoke-FileDoRun pass captures stdout and stderr" (($runOkText -match 'run-ok-out') -and ($runOkText -match 'run-ok-err'))

    $runFailLog = Join-Path $odd 'run-fail.log'
    $runFailExit = Invoke-FileDoRun -FilePath 'cmd.exe' -Arguments @('/c', 'echo run-fail-out& exit /b 7') -LogPath $runFailLog -Echo -KeepDescendants
    $runFailText = [IO.File]::ReadAllText($runFailLog)
    Assert-True "$ModeName`: Invoke-FileDoRun fail preserves child exit 7" ((@($runFailExit).Count -eq 1) -and ($runFailExit -eq 7))
    Assert-True "$ModeName`: Invoke-FileDoRun fail captures output" ($runFailText -match 'run-fail-out')

    $runAppendLog = Join-Path $odd 'run-append.log'
    [IO.File]::WriteAllText($runAppendLog, "pre-existing`n", $utf8)
    $app1 = Invoke-FileDoRun -FilePath 'cmd.exe' -Arguments @('/c', 'echo part-one& exit /b 0') -LogPath $runAppendLog -Append -Echo -KeepDescendants
    $app2 = Invoke-FileDoRun -FilePath 'cmd.exe' -Arguments @('/c', 'echo part-two& exit /b 3') -LogPath $runAppendLog -Append -Echo -KeepDescendants
    $appText = [IO.File]::ReadAllText($runAppendLog)
    Assert-True "$ModeName`: Invoke-FileDoRun append preserves exit codes 0 and 3" (($app1 -eq 0) -and ($app2 -eq 3))
    Assert-True "$ModeName`: Invoke-FileDoRun append preserves order" (
        ($appText.IndexOf('pre-existing') -ge 0) -and
        ($appText.IndexOf('part-one') -gt $appText.IndexOf('pre-existing')) -and
        ($appText.IndexOf('part-two') -gt $appText.IndexOf('part-one'))
    )

    $runQuietLog = Join-Path $odd 'run-quiet.log'
    [IO.File]::WriteAllText($runQuietLog, "stale-content`n", $utf8)
    $quietExit = Invoke-FileDoRun -FilePath 'cmd.exe' -Arguments @('/c', 'echo quiet-line& exit /b 0') -LogPath $runQuietLog
    $quietText = [IO.File]::ReadAllText($runQuietLog)
    Assert-Eq "$ModeName`: Invoke-FileDoRun quiet exit 0" $quietExit 0
    Assert-True "$ModeName`: Invoke-FileDoRun quiet overwrites previous log" (($quietText -match 'quiet-line') -and ($quietText -notmatch 'stale-content'))

    $runMissLog = Join-Path $odd 'run-miss.log'
    $missExit = Invoke-FileDoRun -FilePath 'nonexistent-deviceinfo-exe-xyz' -LogPath $runMissLog
    Assert-True "$ModeName`: Invoke-FileDoRun missing exe returns non-zero" ($missExit -ne 0)

    # Delete file and directory
    Remove-FileDoItem -Path $moveDst -Permanent
    Assert-True "$ModeName`: Remove-FileDoItem deletes file" (-not (Test-Path -LiteralPath $moveDst))
    Remove-FileDoItem -Path $copyDir -Permanent
    Assert-True "$ModeName`: Remove-FileDoItem deletes directory" (-not (Test-Path -LiteralPath $copyDir))
    # Idempotent delete on missing path
    Remove-FileDoItem -Path $copyDir -Permanent
    Assert-True "$ModeName`: Remove-FileDoItem missing path is no-op" $true
}

$origStats = $env:FILEDO_CLI_STATS_LOG

try {
    [void][IO.Directory]::CreateDirectory($work)
    $statsLog = Join-Path $work 'stats.jsonl'
    $env:FILEDO_CLI_STATS_LOG = $statsLog
    Invoke-ModeSuite -ModeName 'live-filedo' -DisableCli $false
    Invoke-ModeSuite -ModeName 'native-fallback' -DisableCli $true

    $rows = @([IO.File]::ReadAllLines($statsLog) | ForEach-Object { $_ | ConvertFrom-Json })
    $expectedSteps = @(
        'hash', 'hash-dir', 'copy', 'move', 'delete', 'zip', 'unzip', 'mkdir', 'list', 'archive-list', 'archive-text',
        'process-running', 'process-path', 'wait-path', 'wait-pid', 'exists', 'read-bytes', 'read-text', 'write-bytes',
        'write-text', 'wait-for', 'run'
    )
    foreach ($way in 'filedo', 'fallback') {
        $seen = @($rows | Where-Object { $_.way -eq $way } | ForEach-Object { $_.step })
        $absent = @($expectedSteps | Where-Object { $_ -notin $seen })
        Assert-True "stats: every step records a '$way' row" ($absent.Count -eq 0) "missing: $($absent -join ', ')"
    }
    Assert-True 'stats: fallback rows name their reason, filedo rows none' (
        @($rows | Where-Object { ($_.way -eq 'fallback') -ne [bool]$_.reason }).Count -eq 0
    )
    Assert-True 'stats: rows carry the repository, a time and an exit code' (
        @($rows | Where-Object { $_.repo -ne 'deviceinfo_mob' -or $_.ms -lt 0 -or $null -eq $_.exitCode }).Count -eq 0
    )
    $env:FILEDO_CLI_STATS_LOG = 'off'
    Assert-Eq 'stats: off disables the log' (Resolve-FileDoStatsLogPath) ''
} finally {
    $env:FILEDO_CLI_STATS_LOG = $origStats
    $env:FILEDO_CLI_DISABLE = $origDisable
    $env:FILEDO_CLI_EXE = $origExe
    Reset-FileDoCliCache
    if (Test-Path -LiteralPath $work) {
        Remove-FileDoItem -Path $work -Permanent -IgnoreErrors
    }
}

Write-Host ("test-filedo-cli: {0} ({1} passed, {2} failed)" -f $(if ($script:Failed -eq 0) { 'PASS' } else { 'FAIL' }), $script:Passed, $script:Failed)
if ($script:Failed -gt 0) { exit 1 }
exit 0
