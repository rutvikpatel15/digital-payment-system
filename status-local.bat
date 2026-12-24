@echo off
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0status-local.ps1"
set "result=%ERRORLEVEL%"
if not "%result%"=="0" echo status-local failed with exit code %result%.
exit /b %result%
