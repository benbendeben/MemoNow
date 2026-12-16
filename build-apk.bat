@echo off
setlocal enabledelayedexpansion
cd /d "%~dp0"
echo ==========================================================
echo  MemoNow - build an INSTALLABLE debug APK
echo ==========================================================
echo.

set "APK=app\build\outputs\apk\debug\app-debug.apk"

where java >nul 2>nul
if errorlevel 1 (
  echo [FAIL] java not found in PATH.
  echo        Install a JDK 17 (Android Studio bundles one) or set JAVA_HOME.
  goto END
)
echo [OK] Java found.
java -version 2>&1 | findstr /i "version"

if "%ANDROID_HOME%"=="" (
  if not exist "local.properties" (
    echo [WARN] Android SDK path not set.
    echo        Android Studio creates local.properties on first open; or set ANDROID_HOME.
  )
)

rem --- Wrapper: jar is shipped with the project; regenerate only if it went missing ---
if exist "gradle\wrapper\gradle-wrapper.jar" if exist "gradlew.bat" goto DO_BUILD
echo.
echo [WARN] gradle wrapper files missing unexpectedly - trying to regenerate...
where gradle >nul 2>nul
if errorlevel 1 goto NO_WRAPPER
call gradle wrapper --gradle-version 8.9 --distribution-type bin
if errorlevel 1 goto NO_WRAPPER
if not exist "gradle\wrapper\gradle-wrapper.jar" goto NO_WRAPPER
if not exist "gradlew.bat" goto NO_WRAPPER
echo [OK] Wrapper regenerated (Gradle 8.9).

:DO_BUILD
echo.
echo [1/2] Building debug APK (first run downloads Gradle + dependencies)...
call gradlew.bat --no-daemon --stacktrace assembleDebug
if errorlevel 1 goto BUILD_FAIL

if not exist "%APK%" goto NO_APK
echo.
echo [2/2] BUILD OK
for %%F in ("%APK%") do echo   APK : %%~fF
for %%F in ("%APK%") do echo   SIZE: %%~zF bytes
echo.
echo Debug APK is signed with the auto-generated debug key - installable directly.
echo.

if /i "%~1"=="/install" (
  where adb >nul 2>nul
  if errorlevel 1 (
    echo [WARN] adb not in PATH. Copy the APK above to the phone and tap it.
  ) else (
    echo Installing to connected device...
    adb install -r "%APK%"
  )
) else (
  echo To install: connect phone with USB debugging, then run:  build-apk.bat /install
  echo Or copy the APK above to the phone and tap it (allow "install unknown apps").
)
goto END

:NO_WRAPPER
echo.
echo [STOP] Gradle wrapper is incomplete and no system 'gradle' command was found.
echo        Pick ONE:
echo          A) Open this folder in Android Studio once - it regenerates the wrapper.
echo             Then use menu: Build ^> Build Bundle(s) / APK(s) ^> Build APK(s)
echo          B) Install Gradle 8.9, then run:
echo                gradle wrapper --gradle-version 8.9 --distribution-type bin
echo          C) Push this folder to GitHub - .github\workflows\build-apk.yml
echo             builds the APK in the cloud and uploads it as an artifact.
goto END

:BUILD_FAIL
echo.
echo [FAIL] Gradle build failed. Read the error above.
echo        Common first-run issues:
echo          - SDK platform 35 / build-tools 35 not installed  ^> SDK Manager
echo          - "Could not find ..." ^> network / proxy to Google Maven and Maven Central
echo          - JDK 17 required (AGP 8.7 + Gradle 8.9) ^> set JAVA_HOME
echo        Copy the full error log back here and it will be fixed.
goto END

:NO_APK
echo [FAIL] Build reported success but APK not found at %APK%.
goto END

:END
echo.
pause
endlocal
