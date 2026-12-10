#!/bin/sh
set -eu
cd "$(dirname "$0")"

ide=${CLION_HOME:-/Applications/CLion.app/Contents}
jdk=${JAVA_HOME:-"$ide/jbr/Contents/Home"}
mkdir -p build
work=$(mktemp -d "$PWD/build/work.XXXXXX")
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/classes" "$work/tests" "$work/OpenCVColors/lib"
"$jdk/bin/javac" --release 21 -cp "$ide/lib/*" -d "$work/classes" src/main/java/opencv/colors/*.java
"$jdk/bin/javac" --release 21 -cp "$work/classes" -d "$work/tests" src/test/java/opencv/colors/*.java
"$jdk/bin/java" -ea -cp "$work/classes:$work/tests" opencv.colors.ColorCallsTest
cp -R src/main/resources/. "$work/classes/"
(cd "$work/classes" && /usr/bin/zip -q -r ../OpenCVColors/lib/opencv-colors.jar .)
(cd "$work" && /usr/bin/zip -q -r opencv-colors.zip OpenCVColors)
mv "$work/opencv-colors.zip" build/opencv-colors.zip
