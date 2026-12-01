@echo off
setlocal
pushd "%~dp0"
if not exist test-bin mkdir test-bin
javac --release 21 -encoding UTF-8 -d test-bin src\com\sapcommerce\resource\*.java src\execute\*.java test\com\sapcommerce\resource\*.java
if errorlevel 1 goto failed
java -cp test-bin com.sapcommerce.resource.ResourceInventoryTest
set "TEST_RESULT=%ERRORLEVEL%"
popd
exit /b %TEST_RESULT%
:failed
popd
exit /b 1
