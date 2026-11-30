@echo off
setlocal EnableExtensions
call "%~dp0env.cmd"

echo Stopping service "%SERVICE_NAME%" (Java shutdown hook stops all agents)...

if not defined NSSM_EXE (
  echo ERROR: nssm.exe not found on PATH.
  exit /b 1
)

"%NSSM_EXE%" stop "%SERVICE_NAME%"
if errorlevel 1 (
  echo ERROR: failed to stop "%SERVICE_NAME%". Run as Administrator if needed.
  exit /b 1
)

echo Stopped "%SERVICE_NAME%"
exit /b 0
