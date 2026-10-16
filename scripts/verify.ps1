<#
.SYNOPSIS
Run the portfolio's existing formatting and verification commands.
.EXAMPLE
./scripts/verify.ps1 -Area backend
.EXAMPLE
./scripts/verify.ps1 -Area frontend -CheckOnly
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('backend', 'frontend', 'all')]
    [string] $Area,
    [switch] $CheckOnly,
    [switch] $DryRun
)

$ErrorActionPreference = 'Stop'
$repositoryRoot = Split-Path -Parent $PSScriptRoot
$onWindows = [Environment]::OSVersion.Platform -eq [PlatformID]::Win32NT
$steps = @()

if ($Area -in @('backend', 'all')) {
    $maven = if ($onWindows) { Join-Path $repositoryRoot 'mvnw.cmd' } else { 'bash' }
    $prefix = if ($onWindows) { @() } else { @('./mvnw') }
    $goals = @('spotless:check', 'verify')
    if (-not $CheckOnly) { $goals = @('spotless:apply') + $goals }
    foreach ($goal in $goals) {
        $steps += [pscustomobject]@{
            Directory = $repositoryRoot
            Executable = $maven
            Arguments = @($prefix) + @('--batch-mode', '--no-transfer-progress', $goal)
        }
    }
}

if ($Area -in @('frontend', 'all')) {
    $npm = if ($onWindows) { 'npm.cmd' } else { 'npm' }
    $commands = @('format:check', 'check')
    if (-not $CheckOnly) { $commands = @('format') + $commands }
    foreach ($command in $commands) {
        $steps += [pscustomobject]@{
            Directory = Join-Path $repositoryRoot 'frontend'
            Executable = $npm
            Arguments = @('run', $command)
        }
    }
}

foreach ($step in $steps) {
    Write-Host ('[{0}] {1} {2}' -f $step.Directory, $step.Executable, ($step.Arguments -join ' '))
    if ($DryRun) { continue }
    Push-Location -LiteralPath $step.Directory
    try {
        $executable = $step.Executable
        $arguments = $step.Arguments
        $application = Get-Command -Name $executable -CommandType Application -ErrorAction Stop | Select-Object -First 1
        # Windows PowerShell wraps native stderr as error records, including
        # harmless JVM warnings. Use the native exit code to determine failure.
        $previousPreference = $ErrorActionPreference
        $ErrorActionPreference = 'Continue'
        try {
            & $application.Source @arguments 2>&1 | ForEach-Object { Write-Output $_.ToString() }
            $nativeExitCode = $LASTEXITCODE
        }
        finally {
            $ErrorActionPreference = $previousPreference
        }
        if ($nativeExitCode -ne 0) {
            throw ('Verification stopped: {0} {1} exited with code {2}.' -f $executable, ($arguments -join ' '), $nativeExitCode)
        }
    }
    finally {
        Pop-Location
    }
}

if (-not $DryRun) { Write-Host 'Selected verification checks passed.' }
