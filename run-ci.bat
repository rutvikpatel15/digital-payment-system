@echo off
setlocal
pushd "%~dp0" || exit /b 1
powershell.exe -NoProfile -ExecutionPolicy Bypass -File ".\scripts\run-ci.ps1" %*
set "result=%errorlevel%"
popd
exit /b %result%
