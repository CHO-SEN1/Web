@echo off
chcp 65001 >nul
cd /d "%~dp0"
title CampusFlow - MySQL mode (8087)
echo Starting CampusFlow in MySQL mode...
echo URL: http://127.0.0.1:8087/
echo Keep this window open. Press Ctrl+C or close this window to stop.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0start.ps1" -Build
echo.
echo CampusFlow stopped.
pause
