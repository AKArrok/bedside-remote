@echo off
chcp 65001 >nul
cd /d "%~dp0"
echo Bedside Remote
echo Only select a trusted private Wi-Fi network. HTTP is unencrypted.
echo Enter 0 to use this PC only.
node server.mjs --list
choice /C 0123456789 /N /M "Network number: "
set /a idx=%errorlevel%-1
if %idx%==0 (node server.mjs) else (node server.mjs %idx%)
pause
