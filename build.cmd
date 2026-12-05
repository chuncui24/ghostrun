@echo off
REM GhostRun build launcher
REM
REM Usage:
REM   build.cmd                -> gradle check (compile + tests)
REM   build.cmd apk            -> build both ABI APKs (armeabi-v7a + arm64-v8a)
REM   build.cmd apk-v7a        -> build and show armeabi-v7a APK
REM   build.cmd apk-v8a        -> build and show arm64-v8a APK
REM   build.cmd runEditor      -> launch the Windows route editor
REM   build.cmd <any gradle>   -> pass-through to gradlew

setlocal

set "JDK=D:\AndroidToolchain\jdk21"
if not exist "%JDK%\bin\java.exe" (
    echo ERROR: JDK 21 not found at %JDK%
    echo Install a JDK 21 and edit JDK= in build.cmd
    exit /b 1
)

set "JAVA_HOME=%JDK%"
set "PATH=%JDK%\bin;%PATH%"
set "ANDROID_SDK_ROOT=D:\AndroidToolchain\sdk"
set "ANDROID_HOME=D:\AndroidToolchain\sdk"

cd /d "%~dp0"

set "ARG=%~1"
if "%ARG%"=="" (
    echo Task = check
    call gradlew.bat check --console=plain
    exit /b %ERRORLEVEL%
)
if /I "%ARG%"=="apk" goto APK
if /I "%ARG%"=="apk-v7a" goto APK_V7A
if /I "%ARG%"=="apk-v8a" goto APK_V8A

echo Task = %*
call gradlew.bat %* --console=plain
exit /b %ERRORLEVEL%

:APK
echo Task = assembleMiuixDebug (ABI splits: armeabi-v7a + arm64-v8a)
call gradlew.bat :app:assembleMiuixDebug --console=plain
call :SHOW app-miuix-armeabi-v7a-debug.apk
call :SHOW app-miuix-arm64-v8a-debug.apk
exit /b %ERRORLEVEL%

:APK_V7A
call gradlew.bat :app:assembleMiuixDebug --console=plain
call :SHOW app-miuix-armeabi-v7a-debug.apk
exit /b %ERRORLEVEL%

:APK_V8A
call gradlew.bat :app:assembleMiuixDebug --console=plain
call :SHOW app-miuix-arm64-v8a-debug.apk
exit /b %ERRORLEVEL%

:SHOW
set "P=app\build\outputs\apk\miuix\debug\%~1"
if exist "%P%" (
    echo APK: %P%
    for %%A in ("%P%") do echo   size=%%~zA bytes
) else (
    echo MISSING: %P%
)
exit /b 0
