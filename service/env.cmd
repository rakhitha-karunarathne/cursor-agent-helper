@echo off
REM Shared settings for CursorAgentHelper. Run these scripts from runtime\service\
REM (populated by `mvn package`). APP_HOME is the runtime folder.

if not defined SERVICE_NAME set "SERVICE_NAME=CursorAgentHelper"

for %%I in ("%~dp0..") do set "APP_HOME=%%~fI"

if not defined JAR_PATH set "JAR_PATH=%APP_HOME%\executable\agent-runner.jar"
if not defined CONFIG_DIR set "CONFIG_DIR=%APP_HOME%\config"
if not defined STATE_DIR set "STATE_DIR=%APP_HOME%\state"
if not defined LOG_DIR set "LOG_DIR=%APP_HOME%\state\log"
if not defined AGENT_COMMAND set "AGENT_COMMAND=agent"

if not defined JAVA_EXE (
  if exist "%JAVA_HOME%\bin\java.exe" (
    set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
  ) else if exist "C:\Program Files\Java\jdk-26.0.1\bin\java.exe" (
    set "JAVA_EXE=C:\Program Files\Java\jdk-26.0.1\bin\java.exe"
  ) else (
    for /f "delims=" %%J in ('where java 2^>nul') do (
      if not defined JAVA_EXE set "JAVA_EXE=%%J"
    )
  )
)

if not defined NSSM_EXE (
  for /f "delims=" %%N in ('where nssm 2^>nul') do (
    if not defined NSSM_EXE set "NSSM_EXE=%%N"
  )
)

if not defined CURSOR_AGENT_DIR set "CURSOR_AGENT_DIR=%LOCALAPPDATA%\cursor-agent"
if not defined GIT_CMD_DIR set "GIT_CMD_DIR=C:\Program Files\Git\cmd"
