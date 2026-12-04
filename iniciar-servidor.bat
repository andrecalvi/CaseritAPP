@echo off
setlocal
cd /d "%~dp0"
if exist "C:\Program Files\Android\Android Studio\jbr\bin\java.exe" set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"
set "CASERIT_DATA=%~dp0server\data"
if exist "server\build\install\server\bin\server.bat" goto run
call gradlew.bat :server:installDist
if errorlevel 1 goto error
:run
echo Direcciones de esta laptop. Usa la del adaptador Wi-Fi en el celular:
ipconfig | findstr /c:"IPv4"
echo.
echo En el celular: Mi cuenta ^> Conectar servidor ^> http://IP-WIFI-DE-ESTA-LAPTOP:8080
echo El APK ya trae una direccion por defecto en app/src/main/java/bo/caserit/nativeapp/ServerDefaults.kt
echo Deja esta ventana abierta. Ctrl+C detiene el servidor.
call "server\build\install\server\bin\server.bat"
if errorlevel 1 goto error
exit /b 0
:error
echo No se pudo iniciar Caserit. Revisa el mensaje anterior.
pause
exit /b 1
