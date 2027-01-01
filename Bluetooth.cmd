@echo off
setlocal DisableDelayedExpansion
cd /d "%~dp0"
call windows\locate.cmd
if errorlevel 1 exit /b 1
python Bedside.pyw 127.0.0.1 --bluetooth
