@echo off
cd /d "%~dp0"

where node >nul 2>nul
if errorlevel 1 goto nonode

if not exist blockbench-src\package.json goto partial
cd blockbench-src
if exist node_modules goto havelibs
echo [1/3] Installing Blockbench libraries. Internet is needed, one time only...
if exist package-lock.json (call npm ci --ignore-scripts) else (call npm install --ignore-scripts)
if errorlevel 1 goto fail
:havelibs

echo [2/3] Building Blockbench...
call npm run build-web
if errorlevel 1 goto fail
cd ..

if not exist blockbench-src\dist\bundle.js goto fail2

echo [3/3] Packing the plugin...
if exist plugin\blockbench rmdir /s /q plugin\blockbench
mkdir plugin\blockbench\dist
copy /y blockbench-src\dist\bundle.js plugin\blockbench\dist\ >nul
copy /y blockbench-src\index.html plugin\blockbench\ >nul
copy /y blockbench-src\favicon.png plugin\blockbench\ >nul
copy /y blockbench-src\icon*.png plugin\blockbench\ >nul
xcopy /e /i /q /y blockbench-src\css plugin\blockbench\css >nul
xcopy /e /i /q /y blockbench-src\assets plugin\blockbench\assets >nul
xcopy /e /i /q /y blockbench-src\font plugin\blockbench\font >nul
xcopy /e /i /q /y blockbench-src\lib plugin\blockbench\lib >nul

if exist bcreator_v1-20263-0.zip del bcreator_v1-20263-0.zip
tar -a -c -f bcreator_v1-20263-0.zip -C plugin plugin.json LICENSE.txt NOTICE.txt lang net blockbench
if errorlevel 1 goto notar

echo.
echo DONE. The file bcreator_v1-20263-0.zip is next to this script.
echo Install it in MCreator: Preferences - Plugins - Load plugin from file.
pause
exit /b 0

:partial
echo.
echo The blockbench-src folder is incomplete. Run build.bat from the FULL kit folder,
echo not from the folder where only the update was unpacked.
pause
exit /b 1

:nonode
echo.
echo Node.js was not found. Install the LTS version from https://nodejs.org
echo then close this window and run build.bat again.
pause
exit /b 1

:fail
echo.
echo Something went wrong. Copy ALL the text from this window and send it to me.
pause
exit /b 1

:fail2
echo.
echo The build did not create blockbench-src\dist\bundle.js. Send me the text above.
pause
exit /b 1

:notar
echo.
echo Could not create the zip with the tar command. Windows 10 version 1803 or newer is needed.
pause
exit /b 1
