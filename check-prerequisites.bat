@echo off
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0check-prerequisites.ps1"
set "result=%ERRORLEVEL%"
if not "%result%"=="0" echo check-prerequisites failed with exit code %result%.
exit /b %result%
