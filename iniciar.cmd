@echo off
setlocal EnableExtensions DisableDelayedExpansion
cd /d "%~dp0" || exit /b 1

for /d %%D in (".tools\jdk*") do if exist "%%D\bin\java.exe" set "JAVA_HOME=%%~fD"
if defined JAVA_HOME set "PATH=%JAVA_HOME%\bin;%PATH%"
if /i "%~1"=="banco" goto banco
if /i "%~1"=="compilar" goto compilar
if not "%~1"=="" (echo Uso: iniciar.cmd [banco^|compilar] & exit /b 1)

where java.exe >nul 2>&1 || (echo Instale o Java 21 ou coloque o JDK em .tools. & exit /b 1)
set "MONGO_URI=mongodb://127.0.0.1:27017"
powershell.exe -NoProfile -NonInteractive -Command "try { ([Net.Sockets.TcpClient]::new('127.0.0.1', 27017)).Close() } catch { exit 1 }"
if errorlevel 1 (echo Execute iniciar.cmd banco em outro terminal e tente novamente. & exit /b 1)
if not exist ".env" copy /-Y ".env.example" ".env" >nul
if not exist ".env" (echo Falha ao criar .env a partir de .env.example. & exit /b 1)
if not exist "target\hub-aacd.jar" call :compilar
if errorlevel 1 exit /b 1
java.exe -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -jar "target\hub-aacd.jar"
exit /b %errorlevel%

:banco
for /d %%D in (".tools\mongodb-win*") do set "PATH=%%~fD\bin;%PATH%"
where mongod.exe >nul 2>&1 || (echo Instale o MongoDB ou coloque a versao portatil em .tools. & exit /b 1)
if not exist ".data\mongo" mkdir ".data\mongo"
echo MongoDB local em 127.0.0.1:27017. Mantenha este terminal aberto. Use Ctrl+C para encerrar.
mongod.exe --dbpath ".data\mongo" --bind_ip 127.0.0.1 --port 27017
exit /b %errorlevel%

:compilar
for /d %%D in (".tools\apache-maven-*") do set "PATH=%%~fD\bin;%PATH%"
where mvn.cmd >nul 2>&1 || (echo Instale o Maven 3.9 para compilar o projeto com o JDK 21. & exit /b 1)
call mvn.cmd -B -DskipTests package
exit /b %errorlevel%
