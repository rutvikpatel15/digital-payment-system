@echo off
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0check-ports.ps1"
set "result=%ERRORLEVEL%"
if not "%result%"=="0" echo check-ports failed with exit code %result%.
exit /b %result%
