@echo off
 setlocal
 powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0setup-database.ps1"
 set "result=%ERRORLEVEL%"
 exit /b %result%
 
