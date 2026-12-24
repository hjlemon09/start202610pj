@echo off
setlocal
call "%~dp0build.cmd"
if errorlevel 1 exit /b 1
java %MIGRATION_INVESTIGATION_TARGET_EXTENSIONS_PICKUP_OPTS% -cp "%~dp0bin" execute.Execute %*
exit /b %ERRORLEVEL%
