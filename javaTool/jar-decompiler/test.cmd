@echo off
setlocal
pushd "%~dp0"
if not exist test-bin mkdir test-bin
javac --release 21 -encoding UTF-8 -cp "lib\cfr-0.152.jar" -d test-bin src\com\javatool\jardecompile\*.java src\execute\*.java test\com\javatool\jardecompile\*.java
if errorlevel 1 goto failed
java -cp "test-bin;lib\cfr-0.152.jar" com.javatool.jardecompile.JarDecompilerTest
set "TEST_RESULT=%ERRORLEVEL%"
popd
exit /b %TEST_RESULT%
:failed
popd
exit /b 1
