@echo off
setlocal
cd /d "%~dp0"
python -B tools\admin\server.py
if errorlevel 1 pause
