[CmdletBinding()]
param(
    [string]$Apk = '',
    [string]$Serial = '',
    [string]$Adb = ''
)

$ErrorActionPreference = 'Continue'

$PackageName = 'vn.sothuchi'
$ServiceClass = 'vn.sothuchi.capture.NotificationListenerService'
$Component = "$PackageName/$ServiceClass"
$SourcePackages = @('com.VCB', 'com.vnpay.bidv', 'vn.com.vng.zalopay')
$RepoRoot = Split-Path -Parent $PSScriptRoot

function Fail {
    param(
        [string]$Message,
        [int]$Code,
        [string[]]$Hints = @()
    )
    Write-Host "[FAIL] $Message"
    foreach ($hint in $Hints) {
        Write-Host "       $hint"
    }
    exit $Code
}

function Get-HyperOsHints {
    return @(
        'Use a data-capable USB cable and enable Developer options > USB debugging.',
        'Accept the RSA debugging authorization dialog on the phone.',
        'Enable "Install via USB" and "USB debugging (Security settings)" on HyperOS if available.',
        'If Play Protect warns about the install, review and confirm on the phone.',
        'Try restarting adb: adb kill-server; adb start-server'
    )
}

function Resolve-Adb {
    param([string]$Requested)
    $candidates = @()
    if (-not [string]::IsNullOrWhiteSpace($Requested)) {
        $candidates += $Requested
    }
    if (-not [string]::IsNullOrWhiteSpace($env:ANDROID_HOME)) {
        $candidates += (Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe')
    }
    $candidates += 'C:\Program Files\platform-tools\adb.exe'
    foreach ($candidate in $candidates) {
        if (Test-Path -LiteralPath $candidate -PathType Leaf) {
            return $candidate
        }
        $cmd = Get-Command $candidate -ErrorAction SilentlyContinue
        if ($cmd -and $cmd.Source) {
            return $cmd.Source
        }
    }
    $pathCmd = Get-Command 'adb.exe' -ErrorAction SilentlyContinue
    if ($pathCmd -and $pathCmd.Source) {
        return $pathCmd.Source
    }
    return $null
}

function Invoke-Adb {
    param([string[]]$Arguments)
    $lines = & $script:AdbPath @Arguments 2>&1 | ForEach-Object { $_.ToString() }
    $code = $LASTEXITCODE
    return [pscustomobject]@{
        Output   = @($lines)
        ExitCode = $code
    }
}

$script:AdbPath = Resolve-Adb -Requested $Adb
if (-not $script:AdbPath) {
    Fail -Message 'adb not found (set -Adb, ANDROID_HOME, or install platform-tools)' -Code 1 -Hints @(
        'Pass -Adb <path-to-adb.exe> or set ANDROID_HOME.',
        'Default locations checked: %ANDROID_HOME%\platform-tools\adb.exe and C:\Program Files\platform-tools\adb.exe.'
    )
}
Write-Host "[INFO] adb: $script:AdbPath"

if ([string]::IsNullOrWhiteSpace($Apk)) {
    $ApkPath = Join-Path $RepoRoot 'app\build\outputs\apk\debug\app-debug.apk'
} elseif ([System.IO.Path]::IsPathRooted($Apk)) {
    $ApkPath = $Apk
} else {
    $ApkPath = Join-Path (Get-Location).Path $Apk
}
if (-not (Test-Path -LiteralPath $ApkPath -PathType Leaf)) {
    Fail -Message "APK not found: $ApkPath" -Code 3 -Hints @(
        'Build first: .\gradlew.bat :app:testDebugUnitTest :app:assembleDebug',
        'Or pass -Apk <path-to-app-debug.apk>.'
    )
}
Write-Host "[INFO] APK: $ApkPath"

$devicesResult = Invoke-Adb -Arguments @('devices')
if ($devicesResult.ExitCode -ne 0) {
    Write-Host ($devicesResult.Output -join [Environment]::NewLine)
    Fail -Message 'adb devices failed' -Code 1 -Hints (Get-HyperOsHints)
}

$devices = @()
foreach ($line in $devicesResult.Output) {
    $trimmed = $line.Trim()
    if ($trimmed -eq '') { continue }
    if ($trimmed -match '^(List of devices|\*|adb )') { continue }
    $parts = $trimmed -split '\s+'
    if ($parts.Count -ge 2) {
        $devices += [pscustomobject]@{
            Serial = $parts[0]
            State  = $parts[1]
        }
    }
}

if (-not [string]::IsNullOrWhiteSpace($Serial)) {
    $selected = $devices | Where-Object { $_.Serial -eq $Serial } | Select-Object -First 1
    if (-not $selected) {
        $known = ($devices | ForEach-Object { "$($_.Serial) ($($_.State))" }) -join ', '
        if ($known -eq '') { $known = '(none)' }
        Fail -Message "Device '$Serial' not found. Detected: $known" -Code 2 -Hints (Get-HyperOsHints)
    }
} else {
    if ($devices.Count -eq 0) {
        Fail -Message 'No Android device detected' -Code 2 -Hints (Get-HyperOsHints)
    }
    if ($devices.Count -gt 1) {
        $known = ($devices | ForEach-Object { "$($_.Serial) ($($_.State))" }) -join ', '
        Fail -Message "Multiple devices detected; pass -Serial <serial>. Detected: $known" -Code 2
    }
    $selected = $devices[0]
}

if ($selected.State -eq 'unauthorized') {
    Fail -Message "Device '$($selected.Serial)' is unauthorized" -Code 2 -Hints @(
        'Unlock the phone and accept the RSA USB debugging authorization dialog.',
        'If no dialog appears: Developer options > Revoke USB debugging authorizations, then replug the cable.',
        'Try: adb kill-server; adb start-server'
    )
}
if ($selected.State -eq 'offline') {
    Fail -Message "Device '$($selected.Serial)' is offline" -Code 2 -Hints @(
        'Replug the USB cable and unlock the phone.',
        'Try: adb kill-server; adb start-server'
    )
}
if ($selected.State -ne 'device') {
    Fail -Message "Device '$($selected.Serial)' is in state '$($selected.State)' (expected 'device')" -Code 2 -Hints (Get-HyperOsHints)
}
Write-Host "[INFO] Device: $($selected.Serial)"

$pmResult = Invoke-Adb -Arguments @('-s', $selected.Serial, 'shell', 'pm', 'list', 'packages')
if ($pmResult.ExitCode -ne 0) {
    Write-Host ($pmResult.Output -join [Environment]::NewLine)
    Fail -Message 'Could not list packages on device' -Code 2 -Hints (Get-HyperOsHints)
}
$installedPackages = @{}
foreach ($line in $pmResult.Output) {
    $trimmed = $line.Trim()
    if ($trimmed -like 'package:*') {
        $installedPackages[$trimmed.Substring(8).Trim()] = $true
    }
}
foreach ($sourcePackage in $SourcePackages) {
    if ($installedPackages.ContainsKey($sourcePackage)) {
        Write-Host "[INFO] Source package found: $sourcePackage"
    } else {
        Write-Host "[WARN] Source package not found on device: $sourcePackage (expected for allowlist)"
    }
}

Write-Host '[INFO] Installing (adb install -r)'
$installResult = Invoke-Adb -Arguments @('-s', $selected.Serial, 'install', '-r', $ApkPath)
$installOutput = ($installResult.Output -join "`n")
if ($installResult.ExitCode -ne 0 -or $installOutput -notmatch 'Success') {
    Write-Host ($installResult.Output -join [Environment]::NewLine)
    $installHints = @()
    if ($installOutput -match 'INSTALL_FAILED_UPDATE_INCOMPATIBLE') {
        $installHints += 'Installed app has a different signing key. Script does NOT uninstall automatically; report to Founder.'
    } elseif ($installOutput -match 'INSTALL_FAILED_VERSION_DOWNGRADE') {
        $installHints += 'Installed versionCode is higher. Increase versionCode in app/build.gradle.kts and rebuild.'
    } elseif ($installOutput -match 'INSTALL_FAILED_USER_RESTRICTED|INSTALL_CANCELED_BY_USER') {
        $installHints += 'Enable "Install via USB" and "USB debugging (Security settings)" in Developer options; confirm the on-device install prompt.'
    } else {
        $installHints += 'Check the Play Protect prompt on the phone, cable/USB debugging/RSA authorization, and free storage.'
    }
    $installHints += 'Never uninstall to work around an error unless you accept losing drafts (allowBackup=false).'
    Fail -Message 'Install failed' -Code 4 -Hints $installHints
}

$confirmResult = Invoke-Adb -Arguments @('-s', $selected.Serial, 'shell', 'pm', 'list', 'packages', $PackageName)
$confirmed = $false
foreach ($line in $confirmResult.Output) {
    if ($line.Trim() -eq "package:$PackageName") {
        $confirmed = $true
    }
}
if (-not $confirmed) {
    Fail -Message "Package $PackageName was not found after install" -Code 6 -Hints @(
        'Run: adb -s <serial> shell pm list packages vn.sothuchi',
        'Check whether another user profile is active on the device.'
    )
}
Write-Host '[PASS] Install'

$grantResult = Invoke-Adb -Arguments @('-s', $selected.Serial, 'shell', 'cmd', 'notification', 'allow_listener', $Component)
$grantOutput = ($grantResult.Output -join "`n").Trim()
if ($grantOutput -ne '') {
    Write-Host "[INFO] allow_listener output: $grantOutput"
}
if ($grantResult.ExitCode -ne 0) {
    Fail -Message "allow_listener failed with exit code $($grantResult.ExitCode); D1.1 gate BLOCKER - report to Founder" -Code 5 -Hints @(
        'Keep the screen unlocked and retry.',
        'Enable "USB debugging (Security settings)" / "Install via USB" on HyperOS and retry.',
        'Do not use root, settings put, or manual toggles as a replacement for AC1; report the blocker.'
    )
}

$settingsResult = Invoke-Adb -Arguments @('-s', $selected.Serial, 'shell', 'settings', 'get', 'secure', 'enabled_notification_listeners')
$settingValue = ($settingsResult.Output -join "`n").Trim()
Write-Host "[INFO] enabled_notification_listeners: $settingValue"
$granted = $false
if ($settingsResult.ExitCode -eq 0 -and $settingValue -ne '' -and $settingValue -ne 'null') {
    foreach ($entry in ($settingValue -split ':')) {
        $clean = $entry.Trim()
        $slash = $clean.IndexOf('/')
        if ($slash -le 0) { continue }
        $entryPackage = $clean.Substring(0, $slash)
        $entryClass = $clean.Substring($slash + 1)
        if ($entryPackage -eq $PackageName -and ($entryClass -eq $ServiceClass -or $entryClass -eq '.capture.NotificationListenerService')) {
            $granted = $true
        }
    }
}
if (-not $granted) {
    Fail -Message 'Listener component not present in enabled_notification_listeners; D1.1 gate BLOCKER - report to Founder' -Code 5 -Hints @(
        'Re-run the script with the screen unlocked.',
        'Check "USB debugging (Security settings)" / "Install via USB" on HyperOS.',
        'If it still fails, capture the allow_listener output and report to Founder; manual toggles do not replace AC1.'
    )
}
Write-Host '[PASS] Listener granted'
Write-Host "[PASS] Package: $PackageName; component: $Component; device: $($selected.Serial)"
exit 0
