@echo off
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0install-dependencies.ps1"
set "result=%ERRORLEVEL%"
if not "%result%"=="0" echo install-dependencies failed with exit code %result%.
exit /b %result%
