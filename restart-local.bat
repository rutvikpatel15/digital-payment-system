@echo off
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0restart-local.ps1"
set "result=%ERRORLEVEL%"
if not "%result%"=="0" echo restart-local failed with exit code %result%.
exit /b %result%
