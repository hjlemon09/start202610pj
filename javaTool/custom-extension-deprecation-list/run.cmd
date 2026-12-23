@echo off
setlocal
call "%~dp0build.cmd"
if errorlevel 1 exit /b 1
java %CUSTOM_EXTENSION_DEPRECATION_LIST_OPTS% -cp "%~dp0bin" execute.Execute %*
exit /b %ERRORLEVEL%
