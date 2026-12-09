@echo off
setlocal

set "PORT=9222"
set "PROFILE=%~dp0chrome-profile"

set "CHROME=C:\Program Files\Google\Chrome\Application\chrome.exe"
if not exist "%CHROME%" set "CHROME=C:\Program Files (x86)\Google\Chrome\Application\chrome.exe"
if not exist "%CHROME%" set "CHROME=%LOCALAPPDATA%\Google\Chrome\Application\chrome.exe"

if not exist "%CHROME%" (
    echo [ERROR] chrome.exe not found.
    echo         Edit the CHROME variable at the top of this file.
    pause
    exit /b 1
)

curl -s -o nul "http://127.0.0.1:%PORT%/json/version"
if not errorlevel 1 (
    echo [OK] CDP is already listening on port %PORT%, reusing the running window.
    goto :ready
)

echo [1/3] Starting Chrome with an isolated profile...
echo        profile dir: %PROFILE%
start "" "%CHROME%" ^
 --remote-debugging-port=%PORT% ^
 --remote-debugging-address=127.0.0.1 ^
 --remote-allow-origins=* ^
 --user-data-dir="%PROFILE%" ^
 --no-first-run ^
 --no-default-browser-check

echo [2/3] Waiting for the CDP endpoint...
for /l %%i in (1,1,25) do (
    curl -s -o nul "http://127.0.0.1:%PORT%/json/version" && goto :ready
    ping -n 2 127.0.0.1 >nul
)

echo [ERROR] CDP did not come up on port %PORT%.
echo         Another program may be using this port, or Chrome refused the profile.
echo         Try: netstat -ano ^| findstr :%PORT%
pause
exit /b 1

:ready
echo [3/3] CDP is ready: http://127.0.0.1:%PORT%/json/version
echo.
echo Next steps:
echo   1. Log in to Taobao in the Chrome window that just opened.
echo   2. Keep that window open, then start frpc.
echo.
pause
