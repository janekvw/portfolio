<#
.SYNOPSIS
Exercise verification dispatch and failure handling without Maven, Node or Docker.
Windows PowerShell test: native .cmd shims run in an owned disposable fixture.
#>
[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
if ([Environment]::OSVersion.Platform -ne [PlatformID]::Win32NT) {
    throw 'This self-test targets Windows native .cmd behavior.'
}

$root = Split-Path -Parent $PSScriptRoot
$scratch = Join-Path $root '.ai-workflow'
$fixture = Join-Path $scratch ('verify fixture-' + [Guid]::NewGuid().ToString('N'))
$shell = (Get-Process -Id $PID).Path
$oldPath = $env:PATH
$oldLog = $env:PORTFOLIO_VERIFY_PROBE_LOG
$oldFailure = $env:PORTFOLIO_VERIFY_PROBE_FAIL

function Invoke-Fixture {
    param([string[]] $Options)
    $previousPreference = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        & $shell -NoProfile -File (Join-Path $fixture 'scripts/verify.ps1') @Options *> (Join-Path $fixture 'output.log')
        return $LASTEXITCODE
    }
    finally {
        $ErrorActionPreference = $previousPreference
    }
}

try {
    New-Item -ItemType Directory -Force -Path (Join-Path $fixture 'scripts'), (Join-Path $fixture 'frontend'), (Join-Path $fixture 'bin') | Out-Null
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'verify.ps1') -Destination (Join-Path $fixture 'scripts/verify.ps1')
    $maven = @'
@echo off
echo harmless JVM warning 1>&2
echo backend^|%CD%^|%*>>"%PORTFOLIO_VERIFY_PROBE_LOG%"
if "%PORTFOLIO_VERIFY_PROBE_FAIL%"=="backend" exit /b 7
exit /b 0
'@
    $npm = @'
@echo off
echo harmless npm warning 1>&2
echo frontend^|%CD%^|%*>>"%PORTFOLIO_VERIFY_PROBE_LOG%"
if "%PORTFOLIO_VERIFY_PROBE_FAIL%"=="frontend" exit /b 9
exit /b 0
'@
    Set-Content -LiteralPath (Join-Path $fixture 'mvnw.cmd') -Value $maven -Encoding Ascii
    Set-Content -LiteralPath (Join-Path $fixture 'bin/npm.cmd') -Value $npm -Encoding Ascii
    $env:PATH = (Join-Path $fixture 'bin') + [IO.Path]::PathSeparator + $oldPath
    $env:PORTFOLIO_VERIFY_PROBE_LOG = Join-Path $fixture 'calls.log'
    $env:PORTFOLIO_VERIFY_PROBE_FAIL = ''

    if ((Invoke-Fixture -Options @('-Area', 'all', '-DryRun')) -ne 0) { throw 'DryRun failed.' }
    if (Test-Path -LiteralPath $env:PORTFOLIO_VERIFY_PROBE_LOG) { throw 'DryRun executed a command.' }

    if ((Invoke-Fixture -Options @('-Area', 'all')) -ne 0) { throw 'Successful verification did not return success.' }
    $calls = @(Get-Content -LiteralPath $env:PORTFOLIO_VERIFY_PROBE_LOG)
    if ($calls.Count -ne 6) { throw 'Expected all six commands to execute.' }
    foreach ($call in $calls) {
        $parts = $call -split '\|'
        $expectedDirectory = if ($parts[0] -eq 'backend') { $fixture } else { Join-Path $fixture 'frontend' }
        if ($parts[1] -ne $expectedDirectory) { throw 'A command ran from the wrong directory.' }
    }

    Remove-Item -LiteralPath $env:PORTFOLIO_VERIFY_PROBE_LOG
    if ((Invoke-Fixture -Options @('-Area', 'backend', '-CheckOnly')) -ne 0) { throw 'CheckOnly failed.' }
    $calls = @(Get-Content -LiteralPath $env:PORTFOLIO_VERIFY_PROBE_LOG)
    if ($calls.Count -ne 2 -or ($calls -match 'spotless:apply')) { throw 'CheckOnly ran a formatter write or the wrong number of commands.' }

    Remove-Item -LiteralPath $env:PORTFOLIO_VERIFY_PROBE_LOG
    $env:PORTFOLIO_VERIFY_PROBE_FAIL = 'backend'
    if ((Invoke-Fixture -Options @('-Area', 'all')) -eq 0) { throw 'A failing command was reported as success.' }
    $calls = @(Get-Content -LiteralPath $env:PORTFOLIO_VERIFY_PROBE_LOG)
    if ($calls.Count -ne 1) { throw 'Verification continued after the failing command.' }
    Remove-Item -LiteralPath (Join-Path $fixture 'mvnw.cmd')
    if ((Invoke-Fixture -Options @('-Area', 'backend')) -eq 0) { throw 'A missing executable was reported as success.' }
    Write-Host 'Verification self-test passed: dry run, area dispatch, paths with spaces, check-only mode, harmless stderr, missing executables and fail-fast failure propagation.'
}
catch {
    $output = Join-Path $fixture 'output.log'
    if (Test-Path -LiteralPath $output) { Get-Content -LiteralPath $output | ForEach-Object { Write-Host $_ } }
    throw
}
finally {
    $env:PATH = $oldPath
    $env:PORTFOLIO_VERIFY_PROBE_LOG = $oldLog
    $env:PORTFOLIO_VERIFY_PROBE_FAIL = $oldFailure
    if (Test-Path -LiteralPath $fixture) {
        $resolved = (Resolve-Path -LiteralPath $fixture).Path
        $parent = (Resolve-Path -LiteralPath $scratch).Path
        if ((Split-Path -Parent $resolved) -ne $parent -or (Split-Path -Leaf $resolved) -notlike 'verify fixture-*') {
            throw "Refusing cleanup outside the owned fixture: $resolved"
        }
        Remove-Item -LiteralPath $resolved -Recurse -Force
    }
}
