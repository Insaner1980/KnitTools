$ErrorActionPreference = 'Stop'
$ResolveOnly = $false
$NoBuild = $false
$ApkPath = "app\build\outputs\apk\debug\app-debug.apk"
$AdbArgs = @()
for ($i = 0; $i -lt $args.Count; $i++) {
    switch -Exact ($args[$i]) {
        '-ResolveOnly' { $ResolveOnly = $true }
        '-NoBuild' { $NoBuild = $true }
        '-ApkPath' {
            $i++
            if ($i -ge $args.Count -or [string]::IsNullOrWhiteSpace($args[$i])) { throw '-ApkPath requires a path.' }
            $ApkPath = $args[$i]
        }
        '-AdbArgs' {
            $i++
            if ($i -ge $args.Count) { throw '-AdbArgs requires arguments.' }
            $AdbArgs += @($args[$i])
        }
        default { $AdbArgs += $args[$i] }
    }
}

$checkerRoot = if (Test-Path -LiteralPath Env:ANDROID_CHECK_ROOT) { $env:ANDROID_CHECK_ROOT } else { "C:\Dev\Android-check" }
if ([string]::IsNullOrWhiteSpace($checkerRoot)) {
    throw "ANDROID_CHECK_ROOT must point to an Android-check directory."
}
$checkerScript = Join-Path $checkerRoot "tools\InstallDebugToDevice.ps1"
if (-not (Test-Path -LiteralPath $checkerScript -PathType Leaf)) {
    throw "Android-check script not found: $checkerScript (ANDROID_CHECK_ROOT)."
}
$previousSerial = $env:ANDROID_SERIAL
try {
    if ($AdbArgs -and $AdbArgs[0] -ceq '-s') {
        if ($AdbArgs.Count -lt 2 -or [string]::IsNullOrWhiteSpace($AdbArgs[1])) {
            throw 'adb -s requires a device serial.'
        }
        # The shared installer forwards its remaining arguments to the install subcommand.
        $env:ANDROID_SERIAL = $AdbArgs[1]
        $AdbArgs = @($AdbArgs | Select-Object -Skip 2)
    }
    if ($ResolveOnly) { $global:LASTEXITCODE = 0 }
    & $checkerScript `
        -ProjectRoot (Resolve-Path -LiteralPath "$PSScriptRoot\..").Path `
        -ResolveOnly:$ResolveOnly `
        -NoBuild:$NoBuild `
        -ApkPath $ApkPath `
        -AdbArgs $AdbArgs
    $succeeded = $?
    if ($null -eq $LASTEXITCODE -or (-not $succeeded -and $LASTEXITCODE -eq 0)) { exit 1 }
    exit $LASTEXITCODE
} finally {
    $env:ANDROID_SERIAL = $previousSerial
}
