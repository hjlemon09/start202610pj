@echo off
setlocal
call "%~dp0build.cmd"
if errorlevel 1 exit /b 1
java %JAR_DECOMPILER_OPTS% -cp "%~dp0bin;%~dp0lib\cfr-0.152.jar" execute.Execute %*
exit /b %ERRORLEVEL%
