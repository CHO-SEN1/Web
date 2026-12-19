@echo off
chcp 65001 >nul
cd /d "%~dp0"
title CampusFlow - H2 demo mode (8086)
echo Starting CampusFlow in H2 demo mode...
echo URL: http://127.0.0.1:8086/
echo Keep this window open. Press Ctrl+C or close this window to stop.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0start.ps1" -Demo -Build
echo.
echo CampusFlow stopped.
pause
