@echo off
setlocal
set "APP_HOME=%~dp0"
set "GRADLE_VERSION=8.11.1"
where gradle >nul 2>nul
if %ERRORLEVEL% EQU 0 (
  gradle -p "%APP_HOME%" --no-daemon --max-workers=2 %*
  exit /b %ERRORLEVEL%
)
if not defined GRADLE_USER_HOME set "GRADLE_USER_HOME=%USERPROFILE%\.gradle"
set "ROOT=%GRADLE_USER_HOME%
ova-bootstrap"
set "DIST_DIR=%ROOT%\gradle-%GRADLE_VERSION%"
set "GRADLE_BIN=%DIST_DIR%in\gradle.bat"
if not exist "%GRADLE_BIN%" (
  if not exist "%ROOT%" mkdir "%ROOT%"
  powershell -NoProfile -ExecutionPolicy Bypass -Command "$ProgressPreference='SilentlyContinue'; $u='https://downloads.gradle.org/distributions/gradle-%GRADLE_VERSION%-bin.zip'; $z='%ROOT%\gradle.zip'; Invoke-WebRequest -UseBasicParsing $u -OutFile $z; Expand-Archive -Force $z '%ROOT%'; Remove-Item $z"
  if errorlevel 1 (
    echo NOVA BUILD ERROR: Could not download Gradle %GRADLE_VERSION%.
    exit /b 2
  )
)
if not exist "%GRADLE_BIN%" (
  echo NOVA BUILD ERROR: Gradle distribution did not unpack correctly.
  exit /b 3
)
call "%GRADLE_BIN%" -p "%APP_HOME%" --no-daemon --max-workers=2 %*
exit /b %ERRORLEVEL%
