@echo off
rem Builds androidx.sqlite's JNI bridge (sqliteJni.dll) for Windows on ARM64.
rem
rem androidx.sqlite:sqlite-bundled ships this library for Windows x64 only, so the desktop app
rem could not open its database on ARM PCs. The driver loads natives/windows_arm64/sqliteJni.dll
rem from the classpath when present; this script produces that file.
rem
rem Needs: Visual Studio with the ARM64 C++ tools, curl, tar, and an ARM64 JDK (for jni.h).
rem   tools\sqlite-arm64\build.bat "C:\path\to\arm64-jdk"
rem Sources: SQLite amalgamation (public domain) and sqlite_bindings.cpp from AndroidX (Apache 2.0);
rem the compile flags match sqlite/sqlite-bundled/build.gradle in AndroidX.
setlocal
set SQLITE=sqlite-amalgamation-3550000
set JDK=%~1
if "%JDK%"=="" set JDK=%JAVA_HOME%
for /f "delims=" %%i in ('"%ProgramFiles(x86)%\Microsoft Visual Studio\Installer\vswhere.exe" -latest -property installationPath') do set VS=%%i
call "%VS%\VC\Auxiliary\Build\vcvarsall.bat" arm64 >nul || exit /b 1

set WORK=%~dp0work
if not exist "%WORK%" mkdir "%WORK%"
cd /d "%WORK%"
if not exist %SQLITE% (
  curl -sfL -o amalgamation.zip https://www.sqlite.org/2026/%SQLITE%.zip || exit /b 1
  tar -xf amalgamation.zip || exit /b 1
)
if not exist sqlite_bindings.cpp (
  curl -sfL -o sqlite_bindings.cpp https://raw.githubusercontent.com/androidx/androidx/androidx-main/sqlite/sqlite-bundled/src/jvmAndAndroidMain/jni/sqlite_bindings.cpp || exit /b 1
)

set FLAGS=-DHAVE_USLEEP=1 -DSQLITE_DEFAULT_AUTOVACUUM=1 -DSQLITE_DEFAULT_MEMSTATUS=0 -DSQLITE_DEFAULT_WAL_SYNCHRONOUS=1 -DSQLITE_ENABLE_COLUMN_METADATA -DSQLITE_ENABLE_FTS3 -DSQLITE_ENABLE_FTS3_PARENTHESIS -DSQLITE_ENABLE_FTS4 -DSQLITE_ENABLE_FTS5 -DSQLITE_ENABLE_JSON1 -DSQLITE_ENABLE_MATH_FUNCTIONS -DSQLITE_ENABLE_NORMALIZE -DSQLITE_ENABLE_RTREE -DSQLITE_ENABLE_STAT4 -DSQLITE_HAVE_ISNAN -DSQLITE_OMIT_BUILTIN_TEST -DSQLITE_OMIT_DEPRECATED -DSQLITE_OMIT_PROGRESS_CALLBACK -DSQLITE_OMIT_SHARED_CACHE -DSQLITE_SECURE_DELETE -DSQLITE_TEMP_STORE=3 -DSQLITE_THREADSAFE=2
cl /nologo /O2 /MT /LD %FLAGS% /I %SQLITE% /I "%JDK%\include" /I "%JDK%\include\win32" %SQLITE%\sqlite3.c sqlite_bindings.cpp /Fe:sqliteJni.dll /link /MACHINE:ARM64 || exit /b 1

set OUT=%~dp0..\..\desktopApp\src\jvmMain\resources\natives\windows_arm64
if not exist "%OUT%" mkdir "%OUT%"
copy /y sqliteJni.dll "%OUT%\sqliteJni.dll" >nul
echo Built %OUT%\sqliteJni.dll
