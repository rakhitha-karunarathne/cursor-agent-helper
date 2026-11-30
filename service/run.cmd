@echo off
setlocal EnableExtensions
call "%~dp0env.cmd"

echo Running CursorAgentHelper in the foreground.
echo   Type 'exit' + Enter to stop all workers and quit (Ctrl+C also works).
echo   Java:   %JAVA_EXE%
echo   Jar:    %JAR_PATH%
echo   Config: %CONFIG_DIR%
echo   State:  %STATE_DIR%
echo.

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

REM Same PATH extras as the Windows service so workers can find agent + git.
set "PATH=%CURSOR_AGENT_DIR%;%GIT_CMD_DIR%;%PATH%"

"%JAVA_EXE%" -jar "%JAR_PATH%" --config-dir "%CONFIG_DIR%" --state-dir "%STATE_DIR%" --log-dir "%LOG_DIR%" --agent-command "%AGENT_COMMAND%" --interactive
exit /b %ERRORLEVEL%
