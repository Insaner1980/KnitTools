param(
    [switch]$ResolveOnly,
    [switch]$NoBuild,
    [string]$ApkPath = "app\build\outputs\apk\debug\app-debug.apk",
    [Parameter(ValueFromRemainingArguments = $true)]
    [string[]]$AdbArgs
)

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
    & $checkerScript `
        -ProjectRoot (Resolve-Path "$PSScriptRoot\..") `
        -ResolveOnly:$ResolveOnly `
        -NoBuild:$NoBuild `
        -ApkPath $ApkPath `
        @AdbArgs
    if ($ResolveOnly -and $?) { exit 0 }
    exit $LASTEXITCODE
} finally {
    $env:ANDROID_SERIAL = $previousSerial
}
