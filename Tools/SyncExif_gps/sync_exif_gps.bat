@echo off
chcp 65001 > nul
cd /d "%~dp0"
powershell -ExecutionPolicy Bypass -File ".\sync_exif_gps.ps1"
echo.
pause
