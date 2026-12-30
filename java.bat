@echo off
title Java Version Switcher (17 / 21)

:: Khud Administrator rights lene ke liye (System PATH update karne ke liye zaroori)
net session >nul 2>&1
if %errorlevel% neq 0 (
    powershell -NoProfile -Command "Start-Process -FilePath '%~f0' -Verb RunAs"
    exit /b
)

:: Apne dono JDK folders ke exact paths (baghair \bin ke)
set "JDK17_DIR=C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot"
set "JDK21_DIR=C:\Program Files\Java\jdk-21"

:menu
cls
echo ==========================================
echo        Kaunsa Java version set karna hai?
echo ==========================================
echo   [1] Java 17
echo   [2] Java 21
echo   [0] Exit
echo ==========================================
set /p choice=Apna option (1 ya 2) likhein aur Enter dabayein: 

if "%choice%"=="1" (
    set "TARGET_JDK=%JDK17_DIR%"
    set "VER_LABEL=17"
    goto apply
)
if "%choice%"=="2" (
    set "TARGET_JDK=%JDK21_DIR%"
    set "VER_LABEL=21"
    goto apply
)
if "%choice%"=="0" exit /b

echo Galat option! Dobara koshish karein.
timeout /t 2 >nul
goto menu

:apply
if not exist "%TARGET_JDK%\bin\java.exe" (
    echo.
    echo [ERROR] Yeh path nahi mila: "%TARGET_JDK%\bin\java.exe"
    echo Script ke upar JDK21_DIR ka sahi folder path check karein.
    pause
    goto menu
)

echo.
echo Java %VER_LABEL% System level par set kiya ja raha hai...

:: System (Machine) aur User dono PATH se purane JDK hata kar naya version sab se upar lagana
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
  "$jdk = '%TARGET_JDK%';" ^
  "$bin = Join-Path $jdk 'bin';" ^
  "[Environment]::SetEnvironmentVariable('JAVA_HOME', $jdk, 'Machine');" ^
  "[Environment]::SetEnvironmentVariable('JAVA_HOME', $null, 'User');" ^
  "$sysPath = [Environment]::GetEnvironmentVariable('Path', 'Machine');" ^
  "$sysParts = ($sysPath -split ';') | Where-Object { $_ -and ($_ -ne $bin) -and ($_ -notmatch '\\Java\\jdk') -and ($_ -notmatch 'Eclipse Adoptium\\jdk') -and ($_ -notmatch 'Oracle\\Java\\javapath') };" ^
  "$newSysPath = (@($bin) + $sysParts) -join ';';" ^
  "[Environment]::SetEnvironmentVariable('Path', $newSysPath, 'Machine');" ^
  "$usrPath = [Environment]::GetEnvironmentVariable('Path', 'User');" ^
  "if ($usrPath) { $usrParts = ($usrPath -split ';') | Where-Object { $_ -and ($_ -notmatch '\\Java\\jdk') -and ($_ -notmatch 'Eclipse Adoptium\\jdk') }; [Environment]::SetEnvironmentVariable('Path', ($usrParts -join ';'), 'User'); }"

:: Maujooda session ka PATH bhi update karein taake naya CMD foran sahi version dikhaye
set "JAVA_HOME=%TARGET_JDK%"
set "PATH=%TARGET_JDK%\bin;%PATH%"

echo Java %VER_LABEL% set ho gaya! Verify kiya ja raha hai...
start "Java %VER_LABEL% Verified" cmd /k "echo Active Java Version: & java --version & echo. & echo Active Path: & where java"
exit /b