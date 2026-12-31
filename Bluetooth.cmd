@echo off
setlocal
cd /d "%~dp0"
python Bedside.pyw 127.0.0.1 --bluetooth
