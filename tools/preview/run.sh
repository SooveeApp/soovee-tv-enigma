#!/bin/sh
# Draws the app's screens into the folder given: sh tools/preview/run.sh /private/tmp/soovee-tv
set -e
cd "$(dirname "$0")/../.."
JDK="/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin"
SDK="$HOME/Library/Android/sdk/platforms/android-34/android.jar"
OUT="$1"; mkdir -p "$OUT/classes"
S=app/src/main/java/online/soovee/tv
"$JDK/javac" -nowarn -d "$OUT/classes" -cp "$SDK" $S/Paper.java $S/Words.java $S/Tile.java $S/Favourites.java $S/Keys.java \
  $S/Stage.java $S/Programme.java $S/Channel.java $S/Names.java tools/preview/Preview.java
"$JDK/java" -Djava.awt.headless=true -cp "$OUT/classes" online.soovee.tv.Preview "$OUT"
