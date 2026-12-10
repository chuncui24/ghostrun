@echo off
setlocal EnableExtensions
chcp 65001 >nul 2>&1

REM ============================================================
REM GhostRun system environment report
REM
REM Why: issue #96 -- 'java -version' only prints 64-Bit and never
REM says x64 vs ARM64, which sent debugging in the wrong direction.
REM This script prints CPU architecture explicitly.
REM
REM Usage: run it from the unpacked editor folder (next to
REM        GhostRunEditor.exe), or from anywhere.
REM Output: console + sysinfo-YYYYMMDD-HHmm.txt next to the script.
REM It does NOT collect user name, serial number or MAC address.
REM ============================================================

for /f %%i in ('powershell -NoProfile -Command "Get-Date -Format yyyyMMdd-HHmm"') do set STAMP=%%i
set "OUT=%~dp0sysinfo-%STAMP%.txt"

call :Collect >"%OUT%" 2>&1
type "%OUT%"
echo.
echo ============================================================
echo Saved to: %OUT%
echo Paste that (or the file) into the GitHub issue.
echo ============================================================
goto :eof

:Collect
echo ================ GhostRun sysinfo ================
echo Collected: %DATE% %TIME%
echo.
echo ---- OS ----
ver
powershell -NoProfile -Command "$o=Get-CimInstance Win32_OperatingSystem; 'Caption  : ' + $o.Caption; 'Version  : ' + $o.Version; 'Build    : ' + $o.BuildNumber; 'OSArch   : ' + $o.OSArchitecture"
echo.
echo ---- CPU (architecture matters!) ----
echo PROCESSOR_IDENTIFIER = %PROCESSOR_IDENTIFIER%
echo PROCESSOR_ARCHITECTURE = %PROCESSOR_ARCHITECTURE%
echo PROCESSOR_ARCHITEW6432 = %PROCESSOR_ARCHITEW6432%
powershell -NoProfile -Command "$c=Get-CimInstance Win32_Processor; 'Name     : ' + $c.Name; 'Cores    : ' + $c.NumberOfCores; 'Logical  : ' + $c.NumberOfLogicalProcessors"
echo.
echo ---- Memory ----
powershell -NoProfile -Command "$m=Get-CimInstance Win32_ComputerSystem; 'RAM(GiB) : ' + [math]::Round($m.TotalPhysicalMemory/1GB,1)"
echo.
echo ---- Java ----
where java 2>nul
java -version 2>&1
echo JAVA_HOME = %JAVA_HOME%
echo.
echo ---- Editor runtime ----
if exist "%~dp0GhostRunEditor.exe" (
  echo Found GhostRunEditor.exe next to this script.
  echo File version:
  powershell -NoProfile -Command "(Get-Item '%~dp0GhostRunEditor.exe').VersionInfo | Select-Object FileVersion,ProductVersion | Format-List"
) else (
  echo No GhostRunEditor.exe next to this script. Copy the script into the unpacked folder to check it.
)
echo.
echo ---- GPU ----
powershell -NoProfile -Command "Get-CimInstance Win32_VideoController | ForEach-Object { $_.Name + ' | driver ' + $_.DriverVersion }"
echo.
echo ---- WebView2 runtime (editor map) ----
reg query "HKLM\SOFTWARE\WOW6432Node\Microsoft\EdgeUpdate\Clients\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}" /v pv 2>nul
reg query "HKLM\SOFTWARE\Microsoft\EdgeUpdate\Clients\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}" /v pv 2>nul
echo.
echo ================== end ==================
goto :eof
