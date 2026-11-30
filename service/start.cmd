@echo off
setlocal EnableExtensions
call "%~dp0env.cmd"

echo Starting service "%SERVICE_NAME%" (enabled agents start via bootstrap)...

if not defined NSSM_EXE (
  echo ERROR: nssm.exe not found on PATH.
  exit /b 1
)

"%NSSM_EXE%" start "%SERVICE_NAME%"
if errorlevel 1 (
  echo ERROR: failed to start "%SERVICE_NAME%". Is it installed? Run as Administrator if needed.
  exit /b 1
)

echo Started "%SERVICE_NAME%"
exit /b 0
