#Requires -Version 5.1

$ErrorActionPreference = "Stop"

$tempRoot = Join-Path ([IO.Path]::GetTempPath()) ("sonar-timeout-test-" + [Guid]::NewGuid().ToString("N"))
$originalSonarToken = [Environment]::GetEnvironmentVariable("SONAR_TOKEN", "Process")
$originalPath = [Environment]::GetEnvironmentVariable("PATH", "Process")
$originalCheckerRoot = [Environment]::GetEnvironmentVariable("ANDROID_CHECK_ROOT", "Process")
$childPidPath = Join-Path $tempRoot "child.pid"
$childScript = Join-Path $tempRoot "child.ps1"
$gradleInvokedPath = Join-Path $tempRoot "gradle-invoked"
$windowsPowerShell = Join-Path $env:SystemRoot "System32\WindowsPowerShell\v1.0\powershell.exe"

function Get-FixtureChild {
    if (-not (Test-Path -LiteralPath $childPidPath -PathType Leaf)) { return }
    $fixturePid = 0
    if (-not [int]::TryParse((Get-Content -LiteralPath $childPidPath -Raw), [ref]$fixturePid) -or $fixturePid -le 0) {
        return
    }
    $process = Get-CimInstance Win32_Process -Filter "ProcessId=$fixturePid"
    if ($null -ne $process -and $process.ExecutablePath -eq $windowsPowerShell -and
        $process.CommandLine -match ('(?i)\s-File\s+"' + [regex]::Escape($childScript) + '"(?:\s|$)')) {
        return $process
    }
}

function Invoke-SonarFixture {
    param(
        [string]$PowerShellPath,
        [string]$FixtureRoot,
        [string[]]$Arguments
    )

    $previousErrorActionPreference = $ErrorActionPreference
    Push-Location -LiteralPath $FixtureRoot
    try {
        $ErrorActionPreference = "Continue"
        $output = & $PowerShellPath -NoProfile -File (Join-Path $FixtureRoot "tools\sonar.ps1") @Arguments *>&1
        $exitCode = [int]$global:LASTEXITCODE
    }
    finally {
        $ErrorActionPreference = $previousErrorActionPreference
        Pop-Location
    }
    return [pscustomobject]@{
        Output = @($output)
        ExitCode = $exitCode
    }
}

try {
    New-Item -ItemType Directory -Force -Path (Join-Path $tempRoot ".git") | Out-Null
    New-Item -ItemType Directory -Force -Path (Join-Path $tempRoot "tools") | Out-Null
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot "sonar.ps1") -Destination (Join-Path $tempRoot "tools\sonar.ps1")
    Set-Content -LiteralPath (Join-Path $tempRoot "sonar-project.properties") -Encoding utf8 -Value @(
        "sonar.projectKey=fixture"
        "sonar.host.url=https://example.invalid"
    )

    Set-Content -LiteralPath $childScript -Encoding ascii -Value @(
        '$PID | Set-Content -LiteralPath (Join-Path $PSScriptRoot "child.pid") -Encoding ascii'
        'Start-Sleep -Seconds 30'
    )
    Set-Content -LiteralPath (Join-Path $tempRoot "gradlew.bat") -Encoding ascii -Value @(
        "@echo off"
        'echo invoked>"%~dp0gradle-invoked"'
        "echo fake-gradle-stdout"
        "echo fake-gradle-stderr 1>&2"
        '"%SystemRoot%\System32\WindowsPowerShell\v1.0\powershell.exe" -NoProfile -File "%~dp0child.ps1"'
    )

    $pwsh = (Get-Process -Id $PID -ErrorAction Stop).Path
    $checkerRoot = if ($originalCheckerRoot -and (Test-Path -LiteralPath (Join-Path $originalCheckerRoot 'tools/CheckRuntime.psm1'))) {
        $originalCheckerRoot
    } else {
        'C:\Dev\Android-check'
    }
    if (-not (Test-Path -LiteralPath (Join-Path $checkerRoot 'tools/CheckRuntime.psm1') -PathType Leaf)) {
        throw 'The Android-check CheckRuntime module is needed for the timeout fixture.'
    }
    [Environment]::SetEnvironmentVariable("SONAR_TOKEN", "fixture-token", "Process")
    [Environment]::SetEnvironmentVariable("PATH", (Join-Path $env:SystemRoot "System32"), "Process")
    [Environment]::SetEnvironmentVariable("ANDROID_CHECK_ROOT", $checkerRoot, "Process")

    $startedAt = [DateTimeOffset]::Now
    $timeoutResult =
        Invoke-SonarFixture `
            -PowerShellPath $pwsh `
            -FixtureRoot $tempRoot `
            -Arguments @("-AllowExternalUpload", "-GradleTimeoutSeconds", "5")
    $elapsedSeconds = ([DateTimeOffset]::Now - $startedAt).TotalSeconds

    if ($timeoutResult.ExitCode -ne 2) {
        throw "Expected exit 2 for a Gradle timeout, got $($timeoutResult.ExitCode). Output: $($timeoutResult.Output -join [Environment]::NewLine)"
    }
    if ($elapsedSeconds -ge 15) {
        throw "Timeout was not bounded: elapsed $([Math]::Round($elapsedSeconds, 2)) seconds."
    }

    $reportPath = Join-Path $tempRoot "reports\sonar.txt"
    if (-not (Test-Path -LiteralPath $reportPath -PathType Leaf)) {
        throw "Sonar report was not created."
    }
    $report = Get-Content -LiteralPath $reportPath -Raw
    foreach ($expected in @("fake-gradle-stdout", "fake-gradle-stderr", "ERROR: SONAR_ANALYSIS_TIMEOUT (5 s)")) {
        if (-not $report.Contains($expected)) {
            throw "Sonar report is missing '$expected'."
        }
    }

    if (-not (Test-Path -LiteralPath $childPidPath -PathType Leaf)) {
        throw "The fake Gradle child process did not publish its PID."
    }
    Start-Sleep -Milliseconds 250
    if ($null -ne (Get-FixtureChild)) {
        throw "Timed-out Gradle child process is still running."
    }

    Remove-Item -LiteralPath $childPidPath -Force
    Remove-Item -LiteralPath $gradleInvokedPath -Force
    Remove-Item -LiteralPath (Join-Path $tempRoot "reports") -Recurse -Force

    try {
        $env:ANDROID_CHECK_ROOT = '   '
        $invalidRootResult = Invoke-SonarFixture -PowerShellPath $pwsh -FixtureRoot $tempRoot `
            -Arguments @("-AllowExternalUpload", "-GradleTimeoutSeconds", "2")
        $invalidRootReport = Get-Content -LiteralPath $reportPath -Raw
        if ($invalidRootResult.ExitCode -ne 2 -or
            -not $invalidRootReport.Contains("ANDROID_CHECK_ROOT must point to an Android-check directory.") -or
            (Test-Path -LiteralPath $gradleInvokedPath)) {
            throw "Explicitly blank ANDROID_CHECK_ROOT must fail before Gradle starts."
        }
    }
    finally {
        [Environment]::SetEnvironmentVariable("ANDROID_CHECK_ROOT", $originalCheckerRoot, "Process")
    }

    # Ilman ulkoisen latauksen lupaa Gradlea ei saa käynnistää.
    $gateResult = Invoke-SonarFixture -PowerShellPath $pwsh -FixtureRoot $tempRoot -Arguments @()
    if ($gateResult.ExitCode -ne 2) {
        throw "Expected exit 2 without -AllowExternalUpload, got $($gateResult.ExitCode)."
    }
    $gateReport = Get-Content -LiteralPath $reportPath -Raw
    if (-not $gateReport.Contains("ERROR: EXTERNAL_UPLOAD_APPROVAL_REQUIRED")) {
        throw "Approval-gate report is missing the EXTERNAL_UPLOAD_APPROVAL_REQUIRED marker."
    }
    if (Test-Path -LiteralPath $gradleInvokedPath) {
        throw "Gradle ran without external-upload approval."
    }

    # PlanOnly tulostaa suunnitelman mutta ei käynnistä Gradlea.
    $planResult = Invoke-SonarFixture -PowerShellPath $pwsh -FixtureRoot $tempRoot -Arguments @("-PlanOnly")
    if ($planResult.ExitCode -ne 0) {
        throw "Expected exit 0 for -PlanOnly, got $($planResult.ExitCode)."
    }
    if (-not (($planResult.Output -join "`n").Contains("- Gradle sonar"))) {
        throw "PlanOnly output is missing the Gradle Sonar plan."
    }
    if (Test-Path -LiteralPath $gradleInvokedPath) {
        throw "Gradle ran during -PlanOnly."
    }

    # Myös suorien sonar.exe-argumenttien lupaportti käyttää exit-koodia 2.
    $cliGateResult =
        Invoke-SonarFixture `
            -PowerShellPath $pwsh `
            -FixtureRoot $tempRoot `
            -Arguments @("-SonarArgs", "status")
    if ($cliGateResult.ExitCode -ne 2) {
        throw "Expected exit 2 for sonar.exe arguments without approval, got $($cliGateResult.ExitCode)."
    }

    Write-Output "sonar-timeout-test: PASS"
}
finally {
    try {
        $child = Get-FixtureChild
        if ($null -ne $child) {
            Stop-Process -Id $child.ProcessId -Force -ErrorAction SilentlyContinue
        }
    } finally {
        [Environment]::SetEnvironmentVariable("SONAR_TOKEN", $originalSonarToken, "Process")
        [Environment]::SetEnvironmentVariable("PATH", $originalPath, "Process")
        [Environment]::SetEnvironmentVariable("ANDROID_CHECK_ROOT", $originalCheckerRoot, "Process")
        if (Test-Path -LiteralPath $tempRoot) {
            Remove-Item -LiteralPath $tempRoot -Recurse -Force
        }
    }
}
