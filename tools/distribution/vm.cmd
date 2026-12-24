@echo off
setlocal
chcp 65001 >nul
set "in=\\VBOXSVR\CoreIn"
set "out=\\VBOXSVR\CoreOut"
if not exist "%in%\vm.cmd" exit /b 1
if not exist "%out%\" exit /b 1
reg query HKLM\HARDWARE\DESCRIPTION\System\BIOS /v SystemProductName | findstr /i VirtualBox >nul || exit /b 2
set "app=%LOCALAPPDATA%\CookieCore-1.0.192\CookieCore-1.0.192.exe"
set "next=%LOCALAPPDATA%\CookieCore-1.0.193\CookieCore-1.0.193.exe"
set "d=%LOCALAPPDATA%\CookiesStudio\CookieCore"
set "l=%LOCALAPPDATA%\CCRecipe"
set "s=CookieCore-Setup-1.0.192-x64.exe"
set "u=HKCU\Software\Microsoft\Windows\CurrentVersion\Uninstall"
if /i "%1"=="inspect" goto inspect
if /i "%1"=="seed" goto seed
if not exist "%l%\seeded" exit /b 3
if /i "%1"=="offline" (
echo 127.0.0.1 localhost >"%l%\offline.txt"
set JAVA_TOOL_OPTIONS=-Djdk.net.hosts.file="%l%\offline.txt"
start "" "%next%"
exit /b
)
if /i "%1"=="double" (
start "" "%next%"
start "" "%next%"
exit /b
)
if /i "%1"=="logs" (
wevtutil qe Application /q:"*[System[Provider[@Name='MsiInstaller'] and (EventID=1033 or EventID=1034 or EventID=1035 or EventID=11707 or EventID=11724)]]" /rd:true /c:12 /f:text | findstr /i cookie >>"%out%\msi.txt"
exit /b
)
if /i "%1"=="remove" goto remove
if /i "%1"=="install" goto install
if /i "%1"=="launch" start "" "%app%"
if /i "%1"=="update" goto update
if /i "%1"=="check" goto check
exit /b
:inspect
(
ver
where java.exe 2>nul || echo Java absent PATH
if defined JAVA_HOME echo JAVA_HOME defined
whoami /groups | findstr S-1-5-32-544
if exist "%d%" echo Existing data
for %%a in (settings.json prism-data prism-data\accounts.json prism-data\instances prism-runtime-11.1.1 inventory operations) do if exist "%d%\%%a" echo existing %%a
dir /a /b "%d%" | find /c /v ""
if exist "%d%-updates" echo Existing updates
if exist "%l%" echo Existing recipe
reg query "%u%" /s /v DisplayName | findstr /i "cookie java jdk"
reg query "HKLM\Software\Microsoft\Windows\CurrentVersion\Uninstall" /s /v DisplayName | findstr /i "cookie java jdk"
) >"%out%\inspect.txt"
exit /b
:seed
if exist "%d%-updates" exit /b 4
if exist "%l%" exit /b 4
if exist "%app%" exit /b 4
if exist "%next%" exit /b 4
tasklist | findstr /i "CookieCore prismlauncher" && exit /b 4
if exist "%d%" exit /b 5
md "%l%\Essai été"
md "%d%\prism-data\instances\Essai\.minecraft"
> "%d%\settings.json" echo {"version":1,"activeTheme":"AMETHYSTE","memoryMiB":2048,"installDirectory":"","customThemes":{}}
> "%d%\prism-data\accounts.json" echo {"accounts":[],"formatVersion":3}
pushd "%d%\prism-data\instances\Essai"
> instance.cfg echo InstanceType=OneSix
>> instance.cfg echo name=Essai
> mmc-pack.json echo {"formatVersion":1,"components":[{"uid":"net.minecraft","version":"1.21.1"}]}
cd .minecraft
for %%a in ("saves\Mon monde" mods resourcepacks shaderpacks config screenshots) do (
md "%%~a"
> "%%~a\temoin.txt" echo TEST
)
> options.txt echo TEST
> servers.dat echo TEST
popd
xcopy "%d%" "%l%\baseline\" /s /i /q || exit /b 5
echo ok >"%l%\seeded"
goto install
:install
copy /y "%in%\%s%" "%l%\Essai été\%s%" || exit /b 6
certutil -hashfile "%l%\Essai été\%s%" SHA256 >"%out%\setup.txt"
set "sha="
for /f "tokens=1" %%s in ('type "%in%\%s%.sha256"') do set "sha=%%s"
if not defined sha exit /b 7
findstr /i /x /l "%sha%" "%out%\setup.txt" || exit /b 7
start "" /wait "%l%\Essai été\%s%" /quiet /norestart
echo setup exit %errorlevel% >> "%out%\setup.txt"
goto check
:update
copy /y "%in%\hosts.txt" "%l%" || exit /b 8
copy /y "%in%\trust.p12" "%l%" || exit /b 8
set JAVA_TOOL_OPTIONS=-Djdk.net.hosts.file="%l%\hosts.txt" -Djavax.net.ssl.trustStore="%l%\trust.p12"
start "" "%app%"
exit /b
:check
for /f "delims=" %%g in ('reg query HKCU\Software\Microsoft\Installer\Products /s /d /f CookieCore ^| findstr HKEY') do reg query "%%g" /v ProductName >>"%out%\products.txt"
for /f "delims=" %%g in ('reg query "%u%" /s /d /f CookieCore ^| findstr HKEY') do reg query "%%g" /v DisplayName >>"%out%\products.txt"
(
echo %date% %time%
if exist "%app%" echo N present
if exist "%next%" echo N+1 present
reg query "%u%" /s /v DisplayName | findstr /i cookie
dir /s /b "%APPDATA%\Microsoft\Windows\Start Menu\Programs\*cookie*.lnk" 2>nul
dir /b "%USERPROFILE%\Desktop\*cookie*.lnk" 2>nul
tasklist | findstr /i "CookieCore javaw prismlauncher"
if exist "%d%\prism-runtime-11.1.1\prismlauncher.exe" echo Prism present
if exist "%d%-updates\installer-transaction" echo MSI transaction
for %%f in (part exe log) do (
echo %%f residual update files
dir "%d%-updates\*.%%f" /s /b 2>nul | find /v /c ""
)
if exist "%d%-updates\active" type "%d%-updates\active"
echo.
for /d %%a in ("%d%-updates\*") do (
if exist "%%a\state" type "%%a\state"
echo.
if exist "%%a\healthy" type "%%a\healthy"
echo.
)
pushd "%l%\baseline"
for %%a in (settings.json prism-data\accounts.json prism-data\instances\Essai\instance.cfg prism-data\instances\Essai\mmc-pack.json) do call :compare "%%a"
for %%a in ("saves\Mon monde\temoin.txt" mods\temoin.txt resourcepacks\temoin.txt shaderpacks\temoin.txt config\temoin.txt screenshots\temoin.txt options.txt servers.dat) do call :compare "prism-data\instances\Essai\.minecraft\%%~a"
popd
) >>"%out%\check.txt"
exit /b
:compare
set "name=%~1"
fc /b "%name%" "%d%\%name%" >nul && (echo SAME %name%) || (echo CHANGED %name%)
exit /b
:remove
if not "%2"=="n" if not "%2"=="next" exit /b 9
set "version=1.0.192"
if "%2"=="next" set "version=1.0.193"
if not exist "%LOCALAPPDATA%\CookieCore-%version%\CookieCore-%version%.exe" exit /b 9
set "code="
for /f "delims=" %%g in ('reg query HKCU\Software\Microsoft\Installer\Products /s /d /e /f CookieCore-%version% ^| findstr HKEY') do (
reg query "%%g" /v ProductName | findstr /i /l /e "CookieCore-%version%" >nul && set "code=%%~nxg"
)
if not defined code exit /b 10
set "guid={%code:~7,1%%code:~6,1%%code:~5,1%%code:~4,1%%code:~3,1%%code:~2,1%%code:~1,1%%code:~0,1%-%code:~11,1%%code:~10,1%%code:~9,1%%code:~8,1%-%code:~15,1%%code:~14,1%%code:~13,1%%code:~12,1%-%code:~17,1%%code:~16,1%%code:~19,1%%code:~18,1%-%code:~21,1%%code:~20,1%%code:~23,1%%code:~22,1%%code:~25,1%%code:~24,1%%code:~27,1%%code:~26,1%%code:~29,1%%code:~28,1%%code:~31,1%%code:~30,1%}"
start "" /wait msiexec.exe /x %guid% /qn /norestart
echo %date% %time% uninstall %version% %guid% exit %errorlevel% >> "%out%\remove.txt"
goto check
