@echo off
REM 一键启动 foodxg 本地环境（PowerShell 执行策略默认禁止运行 .ps1，这里绕过后代跑）
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0启动服务.ps1"
echo.
pause
