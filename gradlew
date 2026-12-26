#!/bin/sh
# Gradle wrapper launcher. Uses the committed wrapper jar
# (gradle/wrapper/gradle-wrapper.jar) and the distribution declared in
# gradle/wrapper/gradle-wrapper.properties, which is downloaded on first use.
set -e
APP_HOME="$(cd "$(dirname "$0")" && pwd)"
exec java -cp "$APP_HOME/gradle/wrapper/gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain "$@"
