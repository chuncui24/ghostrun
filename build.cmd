@echo off
REM GhostRun build launcher
REM
REM Usage:
REM   build.cmd                -> gradle check (compile + core/editor tests)
REM   build.cmd apk            -> Debug APKs, both ABIs (armeabi-v7a + arm64-v8a)
REM   build.cmd apk-v7a        -> Debug APK, armeabi-v7a
REM   build.cmd apk-v8a        -> Debug APK, arm64-v8a
REM   build.cmd release        -> Release APKs (R8 + resource shrink), both ABIs
REM   build.cmd release-v8a    -> Release APK, arm64-v8a
REM   build.cmd runHttp        -> run the editor as a local web app (API 127.0.0.1:8787, page 127.0.0.1:8788)
REM   build.cmd <any gradle>   -> pass-through to gradlew
REM
REM UI flavors (m3e / miuix) are gone: both themes live in one app and the
REM output APKs no longer carry a flavor segment in name or path.

setlocal

REM Toolchain defaults: override with environment variables JDK / ANDROID_SDK
REM (this script is the Windows-only entry point; CI calls gradlew directly).
if not defined JDK if defined JAVA_HOME set "JDK=%JAVA_HOME%"
if not defined JDK set "JDK=D:\AndroidToolchain\jdk21"
if not defined ANDROID_SDK if defined ANDROID_SDK_ROOT set "ANDROID_SDK=%ANDROID_SDK_ROOT%"
if not defined ANDROID_SDK if defined ANDROID_HOME set "ANDROID_SDK=%ANDROID_HOME%"
if not defined ANDROID_SDK set "ANDROID_SDK=D:\AndroidToolchain\sdk"

if not exist "%JDK%\bin\java.exe" (
    echo ERROR: JDK 21 not found at "%JDK%"
    echo Install a JDK 21, or set the JDK environment variable to your JDK 21 home
    exit /b 1
)

set "JAVA_HOME=%JDK%"
set "PATH=%JDK%\bin;%PATH%"
set "ANDROID_SDK_ROOT=%ANDROID_SDK%"
set "ANDROID_HOME=%ANDROID_SDK%"

cd /d "%~dp0"

REM 构建时间戳：作为显式 -P 传给 Gradle，而不是让 app/build.gradle.kts 在配置阶段
REM 调 Date()（那会破坏 configuration cache，也让 APK 不可复现）。
for /f %%a in ('powershell -NoProfile -Command "Get-Date -Format yyyyMMdd-HHmm"') do set "GR_BUILD_STAMP=%%a"
for /f %%a in ('powershell -NoProfile -Command "Get-Date -Format 'yyyy-MM-dd HH:mm:ss'"') do set "GR_BUILD_TIME=%%a"
set "GR_STAMP_ARGS=-Pghostrun.buildStamp=%GR_BUILD_STAMP% -Pghostrun.buildTime=%GR_BUILD_TIME%"

set "ARG=%~1"
if "%ARG%"=="" (
    echo Task = check
    call gradlew.bat check --console=plain %GR_STAMP_ARGS%
    exit /b %ERRORLEVEL%
)
if /I "%ARG%"=="apk" goto APK
if /I "%ARG%"=="apk-v7a" goto APK_V7A
if /I "%ARG%"=="apk-v8a" goto APK_V8A
if /I "%ARG%"=="release" goto RELEASE
if /I "%ARG%"=="release-v8a" goto RELEASE_V8A

echo Task = %*
call gradlew.bat %* --console=plain %GR_STAMP_ARGS%
exit /b %ERRORLEVEL%

:APK
echo Task = assembleDebug (DEBUG APKs, ABI splits: armeabi-v7a + arm64-v8a)
call gradlew.bat :app:assembleDebug --console=plain %GR_STAMP_ARGS%
set "BUILD_RC=%ERRORLEVEL%"
call :SHOW debug app-armeabi-v7a-debug.apk
if errorlevel 1 set "BUILD_RC=1"
call :SHOW debug app-arm64-v8a-debug.apk
if errorlevel 1 set "BUILD_RC=1"
exit /b %BUILD_RC%

:APK_V7A
echo Task = assembleDebug (DEBUG APK, armeabi-v7a)
call gradlew.bat :app:assembleDebug --console=plain %GR_STAMP_ARGS% -Pghostrun.abi=armeabi-v7a
set "BUILD_RC=%ERRORLEVEL%"
call :SHOW debug app-armeabi-v7a-debug.apk
if errorlevel 1 set "BUILD_RC=1"
exit /b %BUILD_RC%

:APK_V8A
echo Task = assembleDebug (DEBUG APK, arm64-v8a)
call gradlew.bat :app:assembleDebug --console=plain %GR_STAMP_ARGS% -Pghostrun.abi=arm64-v8a
set "BUILD_RC=%ERRORLEVEL%"
call :SHOW debug app-arm64-v8a-debug.apk
if errorlevel 1 set "BUILD_RC=1"
exit /b %BUILD_RC%

:RELEASE
echo Task = assembleRelease (RELEASE APKs, R8 + shrinkResources, both ABIs)
call gradlew.bat :app:assembleRelease --console=plain %GR_STAMP_ARGS%
set "BUILD_RC=%ERRORLEVEL%"
call :SHOW release app-armeabi-v7a-release.apk
if errorlevel 1 set "BUILD_RC=1"
call :SHOW release app-arm64-v8a-release.apk
if errorlevel 1 set "BUILD_RC=1"
exit /b %BUILD_RC%

:RELEASE_V8A
echo Task = assembleRelease (RELEASE APK, arm64-v8a)
call gradlew.bat :app:assembleRelease --console=plain %GR_STAMP_ARGS% -Pghostrun.abi=arm64-v8a
set "BUILD_RC=%ERRORLEVEL%"
call :SHOW release app-arm64-v8a-release.apk
if errorlevel 1 set "BUILD_RC=1"
exit /b %BUILD_RC%

:SHOW
set "P=app\build\outputs\apk\%~1\%~2"
if exist "%P%" (
    echo APK: %P%
    powershell -NoProfile -Command "$b=(Get-Item -LiteralPath '%P%').Length; '  size={0} bytes ({1:N2} MB)' -f $b, ($b/1MB)"
) else (
    echo MISSING: %P%
    exit /b 1
)
exit /b 0
