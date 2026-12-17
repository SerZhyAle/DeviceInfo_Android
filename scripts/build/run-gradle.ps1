#requires -Version 7.0
<#
.SYNOPSIS
    Runs Gradle tasks of this repository under the Build lock.

.DESCRIPTION
    The one place a Gradle task is started from a launcher: it takes the Build lock of the canon's agent-lock library
    (another session may build at the same moment; the call waits for its turn), runs .\gradlew.bat from the
    repository root and releases the lock. a.ps1 maps the compile checks, the unit-test runs and the buildSrc tests
    to it, so no caller invokes gradlew directly.

    Tasks and extra Gradle arguments are single strings split on whitespace, because a comma list does not survive
    `pwsh -File`; a Gradle argument containing a space cannot be passed through this script.

.PARAMETER Tasks
    Gradle tasks, whitespace separated, for example ':phone:compileStoreDebugKotlin :wear:compileDebugKotlin'.

.PARAMETER GradleArgs
    Extra Gradle arguments, whitespace separated, for example '--continue' or '--tests com.sza.deviceinfo.X'.

.PARAMETER DryRun
    Takes and releases the lock, prints the Gradle command and runs nothing.

.EXAMPLE
    pwsh -NoProfile -File scripts/build/run-gradle.ps1 -Tasks ':wear:compileDebugKotlin'

.NOTES
    Exit codes: the Build lock's own (1 busy with fail-fast, 2 wait ran out, 3 broken JDK), 4 the harness or its lock
    library was not found, otherwise Gradle's own exit code.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Tasks,
    [string]$GradleArgs = '',
    [string]$Reason = 'scripts/build/run-gradle.ps1',
    [switch]$DryRun
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path

$taskList = @($Tasks.Trim() -split '\s+' | Where-Object { $_ })
$extraList = @($GradleArgs.Trim() -split '\s+' | Where-Object { $_ })
if ($taskList.Count -eq 0) {
    Write-Host 'run-gradle: no task given.' -ForegroundColor Red
    exit 2
}

. (Join-Path $PSScriptRoot '_common.ps1')
$lockLibrary = Get-LockLibraryPath
if (-not $lockLibrary) {
    Write-Host 'run-gradle: locks/agent-lock.ps1 not found. Install the sza plugin (sza@sza-unified-rules) or set SZA_HARNESS_ROOT.' -ForegroundColor Red
    exit 4
}
$env:SZA_PROJECT_ROOT = $root
. $lockLibrary

Enter-BuildLockOrExit -Reason $Reason
try {
    Push-Location -LiteralPath $root
    try {
        $all = @($taskList) + @($extraList)
        $ledgerEntries = @(Get-GradleBuildLedgerEntries -TaskList $taskList -ExtraArgs $extraList -RepoRoot $root)
        if ($DryRun) {
            Write-Host "run-gradle: dry run - would run: .\gradlew.bat $($all -join ' ')" -ForegroundColor Cyan
            foreach ($entry in $ledgerEntries) {
                Invoke-ReleaseLedgerBuild -RepoRoot $root -Package $entry.Package -Flavor $entry.Flavor -Kind $entry.Kind -Version $entry.Version -Artifact $entry.Artifact -DryRun
            }
            exit 0
        }
        Write-Host ".\gradlew.bat $($all -join ' ')" -ForegroundColor Cyan
        & (Join-Path $root 'gradlew.bat') @all
        $gradleExit = $LASTEXITCODE
        if ($gradleExit -eq 0) {
            foreach ($entry in $ledgerEntries) {
                Invoke-ReleaseLedgerBuild -RepoRoot $root -Package $entry.Package -Flavor $entry.Flavor -Kind $entry.Kind -Version $entry.Version -Artifact $entry.Artifact
            }
        }
        exit $gradleExit
    }
    finally {
        Pop-Location
    }
}
finally {
    Exit-AgentLock -Name Build
}
