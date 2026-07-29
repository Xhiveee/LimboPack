@echo off
setlocal

set "GRADLE_HOME=C:\Users\xhiveee\.gradle\wrapper\dists\gradle-9.4.0-bin\lcvyxq3t37f6mx9miaydrrgs\gradle-9.4.0"
set "GRADLE_EXE=%GRADLE_HOME%\bin\gradle.bat"
set "PROJECT_DIR=%~dp0"
set "PROJECT_DIR=%PROJECT_DIR:~0,-1%"

if not exist "%GRADLE_EXE%" (
    echo Gradle not found at %GRADLE_EXE%
    exit /b 1
)

echo Building LimboPack...
"%GRADLE_EXE%" -p "%PROJECT_DIR%" shadowJar --no-configuration-cache
set "BUILD_RESULT=%ERRORLEVEL%"

if %BUILD_RESULT% neq 0 (
    echo Build failed.
) else (
    echo Build complete. Artifact: %PROJECT_DIR%\build\libs\LimboPack-1.0.0.jar
)

pause
endlocal
exit /b %BUILD_RESULT%
