@echo off
REM 停止 foodxg 本地环境
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0停止服务.ps1"
echo.
pause
