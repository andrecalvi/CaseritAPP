@echo off
setlocal
cd /d "%~dp0"
if exist "C:\Program Files\Android\Android Studio\jbr\bin\java.exe" set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"
set "CASERIT_DATA=%~dp0server\data"
if exist "server\build\install\server\bin\server.bat" goto create
call gradlew.bat :server:installDist
if errorlevel 1 goto error
:create
echo Creacion del primer administrador de Caserit.
echo Correo por defecto: admin@caserit.app
echo Deten el servidor antes de continuar. Tu contrasena no se mostrara en pantalla.
call "server\build\install\server\bin\server.bat" --create-admin
if errorlevel 1 goto error
pause
exit /b 0
:error
echo No se pudo crear el administrador. Revisa el mensaje anterior.
pause
exit /b 1
