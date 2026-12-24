@echo off
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0cleanup-project-processes.ps1"
set "result=%ERRORLEVEL%"
if not "%result%"=="0" echo cleanup-project-processes failed with exit code %result%.
exit /b %result%
