@echo off
setlocal
cd /d "%~dp0"
title Python Computer

REM Descarta JAVA_HOME invalido (sem bin\java.exe)
if defined JAVA_HOME (
    if not exist "%JAVA_HOME%\bin\java.exe" set "JAVA_HOME="
)
REM Detecta um JDK valido automaticamente
if not defined JAVA_HOME (
    for /d %%D in ("C:\Program Files\Java\jdk*" "C:\Program Files\Eclipse Adoptium\jdk*" "C:\Program Files\Microsoft\jdk*") do (
        if exist "%%~D\bin\java.exe" set "JAVA_HOME=%%~D"
    )
)
if not defined JAVA_HOME (
    where java >nul 2>nul
    if errorlevel 1 (
        echo [ERRO] Java nao encontrado. Instale um JDK 17+ e tente de novo.
        pause
        exit /b 1
    )
)
if defined JAVA_HOME echo Usando JAVA_HOME=%JAVA_HOME%

echo.
echo === Gerando build ===
call gradlew.bat build -x test
if errorlevel 1 (
    echo.
    echo [ERRO] A build falhou. Veja os erros acima.
    pause
    exit /b 1
)
echo.
echo Jar gerado em: build\libs\

echo.
echo === Abrindo o Minecraft ===
call gradlew.bat runClient
if errorlevel 1 (
    echo.
    echo [ERRO] O Minecraft fechou com erro.
    pause
    exit /b 1
)
