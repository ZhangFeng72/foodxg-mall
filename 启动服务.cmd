@echo off
REM One-click start for the foodxg local stack.
REM Windows blocks .ps1 by default, so we bypass the execution policy here.
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0Æô¶¯·þÎñ.ps1"
echo.
pause
