@echo off
setlocal

rem Check if mvn is available in PATH
where mvn >nul 2>nul
if %ERRORLEVEL% equ 0 (
    mvn %*
    exit /b %ERRORLEVEL%
)

rem Check IntelliJ bundled Maven
set "IDEA_MVN=C:\Program Files\JetBrains\IntelliJ IDEA 2024.1.4\plugins\maven\lib\maven3\bin\mvn.cmd"
if exist "%IDEA_MVN%" (
    call "%IDEA_MVN%" %*
    exit /b %ERRORLEVEL%
)

rem Wildcard search for any JetBrains IntelliJ maven
for /d %%D in ("C:\Program Files\JetBrains\IntelliJ IDEA*") do (
    if exist "%%D\plugins\maven\lib\maven3\bin\mvn.cmd" (
        call "%%D\plugins\maven\lib\maven3\bin\mvn.cmd" %*
        exit /b %ERRORLEVEL%
    )
)

echo ERROR: Maven not found on PATH or in standard IntelliJ directories.
echo Please install Maven or add it to PATH.
exit /b 1
