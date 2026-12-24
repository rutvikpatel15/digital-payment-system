@echo off
 setlocal
 powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0fix-maven-and-build.ps1"
 set "result=%ERRORLEVEL%"
 exit /b %result%
 
