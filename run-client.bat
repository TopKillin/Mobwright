@echo off
cd /d "%~dp0"
if "%JAVA_HOME%"=="" set "JAVA_HOME=%USERPROFILE%\.jdks\openjdk-22.0.1"
echo Starting Minecraft with the mod... (first time downloads assets and takes several minutes)
call gradlew.bat runClient --console=plain > run-log.txt 2>&1
echo RUN SCRIPT FINISHED >> run-log.txt
