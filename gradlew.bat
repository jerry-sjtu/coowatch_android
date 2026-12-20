@echo off
rem Placeholder Gradle wrapper script.
rem The binary gradle\wrapper\gradle-wrapper.jar is intentionally NOT committed
rem until generated on a machine with Gradle and JDK 17+ installed.
rem Run: gradle wrapper --gradle-version 8.11.1
rem See README.md for full build setup instructions.

setlocal
set "APP_HOME=%~dp0"
set "CLASSPATH=%APP_HOME%gradle\wrapper\gradle-wrapper.jar"

if not exist "%CLASSPATH%" (
    echo ERROR: Missing %CLASSPATH%. 1>&2
    echo Generate the wrapper with: gradle wrapper --gradle-version 8.11.1 1>&2
    echo See README.md for JDK 17+ and Android SDK 36 setup instructions. 1>&2
    exit /b 1
)

java -classpath "%CLASSPATH%" org.gradle.wrapper.GradleWrapperMain %*
