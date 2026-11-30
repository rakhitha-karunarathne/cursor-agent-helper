@echo off
setlocal EnableExtensions
call "%~dp0env.cmd"

echo Uninstalling service "%SERVICE_NAME%"...

if not defined NSSM_EXE (
  echo ERROR: nssm.exe not found on PATH.
  exit /b 1
)

"%NSSM_EXE%" stop "%SERVICE_NAME%" >nul 2>&1
"%NSSM_EXE%" remove "%SERVICE_NAME%" confirm
if errorlevel 1 (
  echo ERROR: nssm remove failed. Run this script as Administrator.
  exit /b 1
)

echo Removed "%SERVICE_NAME%"
exit /b 0
