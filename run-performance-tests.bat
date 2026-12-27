@echo off
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0run-performance-tests.ps1" %*
exit /b %errorlevel%
