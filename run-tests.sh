#!/usr/bin/env bash
# Runs the unit tests on a plain JDK (no Android SDK needed). Extra arguments go to CalDavTest.
set -euo pipefail
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21}"
S=android/src/dev/jaelog/calendar
o=$(mktemp -d)
trap 'rm -rf "$o"' EXIT
"$JAVA_HOME/bin/javac" -encoding UTF-8 -d "$o" \
  "$S"/{EventItem,CalendarMath,IcsParser,DavHttp,CalDavClient,AuthRequiredException}.java tests/*.java
"$JAVA_HOME/bin/java" -cp "$o" CalendarMathTest
"$JAVA_HOME/bin/java" -cp "$o" dev.jaelog.calendar.CalDavTest "$@"
