@echo off
call "%~dp0run-performance-tests.bat" -Users 1,5,10 -Requests 10 -Rounds 2 -Dataset 1000
exit /b %errorlevel%
