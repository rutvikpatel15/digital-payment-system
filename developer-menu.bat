@echo off
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File ".\scripts\developer-menu.ps1" %*
exit /b %errorlevel%
