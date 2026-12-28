@echo off
rem AI Call Notes launch script for Windows. Shows the report when no command is given.
setlocal
set COMMAND=%*
if "%~1"=="" set COMMAND=report
set SCRIPT_DIR=%~dp0
cd /d "%SCRIPT_DIR%"
set TEMP=%SCRIPT_DIR%temp
set TMP=%SCRIPT_DIR%temp
if not exist "%TEMP%" mkdir "%TEMP%"
python -m aicallnotes.app --root "%SCRIPT_DIR%data" --models "%SCRIPT_DIR%models" %COMMAND%
endlocal
