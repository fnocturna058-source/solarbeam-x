@echo off
echo ====================================================
echo   COMPILANDO MOD SOLARBEAM FX (FABRIC 1.21.1)
echo ====================================================
where java >nul 2>nul
if %errorlevel% neq 0 (
    echo [ERROR] No se detecto Java en el sistema. Instala JDK 21 antes de continuar.
    pause
    exit /b 1
)
if exist gradlew.bat (
    call gradlew.bat build
) else (
    where gradle >nul 2>nul
    if %errorlevel% neq 0 (
        echo [INFO] Descargando Gradle Wrapper o usa Gradle local...
        gradle build
    ) else (
        gradle build
    )
)
echo.
echo Si la compilacion fue exitosa, tu archivo .jar estara en:
echo   build\libs\solarbeam-fx-cobblemon-1.0.0.jar
echo Copialo directamente a la carpeta 'mods' de tu instancia de Cobbleverse.
pause
