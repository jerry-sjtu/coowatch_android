#!/usr/bin/env sh
# Placeholder Gradle wrapper script.
# The binary gradle/wrapper/gradle-wrapper.jar is intentionally NOT committed
# until generated on a machine with Gradle and JDK 17+ installed.
# Run: gradle wrapper --gradle-version 8.11.1
# See README.md for full build setup instructions.

APP_HOME=$(cd "$(dirname "$0")" && pwd)
CLASSPATH="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"

if [ ! -f "$CLASSPATH" ]; then
    echo "ERROR: Missing $CLASSPATH." >&2
    echo "Generate the wrapper with: gradle wrapper --gradle-version 8.11.1" >&2
    echo "See README.md for JDK 17+ and Android SDK 36 setup instructions." >&2
    exit 1
fi

exec java -classpath "$CLASSPATH" org.gradle.wrapper.GradleWrapperMain "$@"
