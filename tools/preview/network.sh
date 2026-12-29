#!/bin/sh
# Draws the receiver app's screens, after a build: sh tools/preview/network.sh /private/tmp/soovee-enigma
set -e
cd "$(dirname "$0")/../.."
JDK="/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin"
BUILT="app/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes:$HOME/Library/Android/sdk/platforms/android-34/android.jar"
OUT="$1"; mkdir -p "$OUT/classes"
"$JDK/javac" -nowarn -d "$OUT/classes" -cp "$BUILT" tools/preview/NetworkPreview.java
"$JDK/java" -Djava.awt.headless=true -cp "$OUT/classes:$BUILT" online.soovee.tv.NetworkPreview "$OUT"
