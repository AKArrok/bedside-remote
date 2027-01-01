@echo off
setlocal DisableDelayedExpansion
cd /d "%~dp0"
call windows\locate.cmd
if errorlevel 1 exit /b 1
if /i "%~1"=="manual" goto manual
where.exe node.exe >nul 2>nul || goto node_missing
where.exe pythonw.exe >nul 2>nul || goto python_missing
python.exe -c "import tkinter, sys; sys.exit(sys.version_info < (3,9))" >nul 2>nul || goto python_missing
start "" pythonw.exe "%~dp0Bedside.pyw" --auto
exit /b
:node_missing
echo Please install Node.js 22.16 or newer, then open Start.cmd again.
pause
exit /b 1
:python_missing
echo Please install Python 3.9+ with Tcl/Tk, or run Start.cmd manual.
pause
exit /b 1
:manual
echo Bedside Remote
echo Only select a trusted private Wi-Fi network. HTTP is unencrypted.
echo Enter 0 to use this PC only.
node server.mjs --list
choice /C 0123456789 /N /M "Network number: "
set /a idx=%errorlevel%-1
if %idx%==0 (node server.mjs) else (node server.mjs %idx%)
pause
