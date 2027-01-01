@echo off
chcp 65001 >nul
set "BEDSIDE_ROON_DIR="
set "BEDSIDE_MUSIC_ROOTS="
for /f "delims=" %%P in ('%SystemRoot%\System32\WindowsPowerShell\v1.0\powershell.exe -NoProfile -STA -NonInteractive -Command "$ErrorActionPreference='Stop'; [Console]::OutputEncoding=[Text.UTF8Encoding]::new($false); Add-Type -ReferencedAssemblies System.Drawing,System.Windows.Forms -TypeDefinition (Get-Content -Raw -Encoding UTF8 windows\RoonPaths.cs); [RoonPaths]::ForScript()"') do set "BEDSIDE_ROON_DIR=%%P"
if not defined BEDSIDE_ROON_DIR exit /b 1
exit /b 0
