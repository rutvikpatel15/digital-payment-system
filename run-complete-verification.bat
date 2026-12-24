@echo off
 setlocal
 powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0run-complete-verification.ps1"
 set "result=%ERRORLEVEL%"
 exit /b %result%
 
