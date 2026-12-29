@echo off
chcp 65001 >nul
title Campus Market Backend
cd /d "%~dp0campus-market-server"
if not defined JAVA_HOME (
  echo Please set JAVA_HOME to a JDK 17 installation first.
  pause
  exit /b 1
)
echo Starting Campus Market backend...
echo Wait for "Started CampusMarketApplication" to confirm success.
echo Keep this window open. Closing it stops the backend.
echo.
"%JAVA_HOME%\bin\java.exe" -Dfile.encoding=UTF-8 -jar target\campus-market-server-1.0.0.jar
echo.
echo Backend stopped. Press any key to close.
pause >nul
