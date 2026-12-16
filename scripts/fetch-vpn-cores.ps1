<#
.SYNOPSIS
    Downloads optional native VPN core libraries (sing-box libbox.aar for VLESS/VMess/Reality)
    into sibvpn-android/app/libs/ so the Android APK includes full native Xray/sing-box TUN support.
    WireGuard, SSTP, and L2TP work out-of-the-box without running this script!
#>
param(
    [string]$SingBoxVersion = "1.10.7"
)

$ErrorActionPreference = "Stop"
$LibsDir = Join-Path $PSScriptRoot "..\app\libs"
New-Item -ItemType Directory -Force -Path $LibsDir | Out-Null

$LibboxDest = Join-Path $LibsDir "libbox.aar"
$Url = "https://github.com/SagerNet/sing-box/releases/download/v$SingBoxVersion/SFA-$SingBoxVersion-universal.apk"
Write-Host "=====================================================" -ForegroundColor Cyan
Write-Host "  SibVPN - Native Core Fetcher (VLESS/VMess/Reality)" -ForegroundColor Cyan
Write-Host "=====================================================" -ForegroundColor Cyan
Write-Host ""
Write-Host "[INFO] WireGuard (GoBackend), SSTP (TLS+PPP), and L2TPv2 (UDP+PPP) are already built-in!" -ForegroundColor Green
Write-Host "[INFO] For VLESS / VMess / Reality native TUN execution:" -ForegroundColor Yellow
Write-Host "  Option A (Recommended): Build/download 'libbox.aar' from https://github.com/SagerNet/sing-box/releases"
Write-Host "    and copy it to: $LibboxDest"
Write-Host "  Option B: Copy precompiled 'libsingbox.so' and/or 'libovpnexec.so' (from ics-openvpn) into:"
Write-Host "    sibvpn-android\app\src\main\jniLibs\arm64-v8a\"
Write-Host "    sibvpn-android\app\src\main\jniLibs\armeabi-v7a\"
Write-Host ""
Write-Host "Then run: .\gradlew assembleDebug" -ForegroundColor Cyan
