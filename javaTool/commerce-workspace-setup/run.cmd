@echo off
setlocal
call "%~dp0build.cmd"
if errorlevel 1 exit /b 1
java %COMMERCE_WORKSPACE_SETUP_OPTS% -cp "%~dp0bin" execute.Execute %*
exit /b %ERRORLEVEL%
