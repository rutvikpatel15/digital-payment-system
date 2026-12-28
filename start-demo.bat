@echo off
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File ".\scripts\verify-isolated.ps1" -Demo %*
if errorlevel 1 (echo Demo failed. See docs\TROUBLESHOOTING.md & exit /b 1)
echo Demo stopped.
exit /b 0
