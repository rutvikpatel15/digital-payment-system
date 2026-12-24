@echo off
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0run-performance-tests.ps1"
set "result=%ERRORLEVEL%"
if not "%result%"=="0" echo run-performance-tests failed with exit code %result%.
exit /b %result%
