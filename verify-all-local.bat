@echo off
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0verify-all-local.ps1"
set "result=%ERRORLEVEL%"
if not "%result%"=="0" echo verify-all-local failed with exit code %result%.
exit /b %result%
