@echo off
setlocal EnableExtensions
call "%~dp0env.cmd"

echo Installing service "%SERVICE_NAME%"...

if not defined NSSM_EXE (
  echo ERROR: nssm.exe not found on PATH.
  exit /b 1
)
if not defined JAVA_EXE (
  echo ERROR: java.exe not found. Set JAVA_HOME or JAVA_EXE.
  exit /b 1
)
if not exist "%JAR_PATH%" (
  echo ERROR: jar not found: %JAR_PATH%
  echo Build first: mvn -q package
  exit /b 1
)
if not exist "%CONFIG_DIR%" mkdir "%CONFIG_DIR%"
if not exist "%STATE_DIR%" mkdir "%STATE_DIR%"
if not exist "%LOG_DIR%" mkdir "%LOG_DIR%"

"%NSSM_EXE%" stop "%SERVICE_NAME%" >nul 2>&1
"%NSSM_EXE%" remove "%SERVICE_NAME%" confirm >nul 2>&1

"%NSSM_EXE%" install "%SERVICE_NAME%" "%JAVA_EXE%"
if errorlevel 1 (
  echo ERROR: nssm install failed. Run this script as Administrator.
  exit /b 1
)

"%NSSM_EXE%" set "%SERVICE_NAME%" AppDirectory "%APP_HOME%"
"%NSSM_EXE%" set "%SERVICE_NAME%" AppParameters -jar "%JAR_PATH%" --config-dir "%CONFIG_DIR%" --state-dir "%STATE_DIR%" --log-dir "%LOG_DIR%" --agent-command "%AGENT_COMMAND%"
"%NSSM_EXE%" set "%SERVICE_NAME%" DisplayName "Cursor Agent Helper"
"%NSSM_EXE%" set "%SERVICE_NAME%" Description "Watches worker JSON configs and runs Cursor agent workers"
"%NSSM_EXE%" set "%SERVICE_NAME%" Start SERVICE_AUTO_START
"%NSSM_EXE%" set "%SERVICE_NAME%" AppStdout "%LOG_DIR%\service.out.log"
"%NSSM_EXE%" set "%SERVICE_NAME%" AppStderr "%LOG_DIR%\service.err.log"
REM Log rotation (10 MB → *.log.<date>.old.log, delete >30d) is done by the Java app.
"%NSSM_EXE%" set "%SERVICE_NAME%" AppRotateFiles 0
REM Give Java shutdown hook time to stop agent processes.
"%NSSM_EXE%" set "%SERVICE_NAME%" AppStopMethodSkip 0
"%NSSM_EXE%" set "%SERVICE_NAME%" AppStopMethodConsole 15000
"%NSSM_EXE%" set "%SERVICE_NAME%" AppStopMethodWindow 15000
"%NSSM_EXE%" set "%SERVICE_NAME%" AppKillProcessTree 0
REM Prepend cursor-agent + Git. Workers need `git` on PATH to register remotes
REM (otherwise My Machines shows repos:[] and grayed rows). %%PATH%% expands at start.
"%NSSM_EXE%" set "%SERVICE_NAME%" AppEnvironmentExtra "PATH=%CURSOR_AGENT_DIR%;%GIT_CMD_DIR%;%%PATH%%"
if errorlevel 1 (
  echo WARNING: could not set AppEnvironmentExtra. Set PATH manually if agent/git not found.
)

echo.
echo Installed "%SERVICE_NAME%"
echo   Java:    %JAVA_EXE%
echo   Jar:     %JAR_PATH%
echo   Config:  %CONFIG_DIR%
echo   State:   %STATE_DIR%
echo.
echo NOTE: Service defaults to Local System. Each worker gets its own data dir under
echo       %STATE_DIR%\data\^<name^>
echo       Prefer api_key / CURSOR_API_KEY auth. To run as your user instead:
echo         nssm edit %SERVICE_NAME%
echo       then set Log on → This account.
echo.
echo Start with: "%~dp0start.cmd"
exit /b 0
