@echo off
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0verify-startup.ps1"
set "result=%ERRORLEVEL%"
if not "%result%"=="0" echo verify-startup failed with exit code %result%.
exit /b %result%
