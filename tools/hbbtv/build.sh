#!/bin/sh
# Joins the page side of ORB (Apache 2.0, https://github.com/OpenRedButtonProject/orb) with soovee.js into the app's
# assets, as ORB's own BuildPolyfill.mk does. Usage: sh tools/hbbtv/build.sh <clone of ORB at the commit below>
set -e
COMMIT=942d1a60350956e1ea50713d60adc900310c84ac
ORB="$1"
cd "$(dirname "$0")/../.."
[ "$(git -C "$ORB" rev-parse HEAD)" = "$COMMIT" ] || { echo "ORB is not at $COMMIT"; exit 1; }
OUT=app/src/main/assets/hbbtv
mkdir -p "$OUT"
# The file list between "$(eval polyfill_<name>_srcs" and its closing bracket.
files() { sed -n "/polyfill_$1_srcs = /,/)\$/p" "$ORB/BuildPolyfill.mk" | grep -oE '(src|external)/[A-Za-z0-9_./$()]+\.js' | sed 's/\$(3)/android/'; }
join() { for f in $(files "$1"); do
    cat "$ORB/$f"; echo
    if [ "$f" = src/natives/android.js ]; then cat tools/hbbtv/soovee.js; fi
    done; }
# The player is a page of the same address, so no scheme of its own has to be let through.
{ join hbbtv; cat "$ORB/src/run.js" "$ORB/src/housekeeping/endiffe.js"; } | sed "s#'orb://player'#'/__soovee/player'#" > "$OUT/hbbtv.js"
{ join iframe; cat "$ORB/external/dash.all.min.js"; } > "$OUT/player.js"
python3 -I tools/hbbtv/live.py "$OUT/player.js" tools/hbbtv/live.js
cp "$ORB/external/playerpage.html" "$OUT/player.html"
cp "$ORB/LICENSE" "$OUT/LICENSE-ORB.txt"
# mpegts.js and LICENSE-MPEGTS.txt are dist/mpegts.js and LICENSE of the npm package mpegts.js 1.8.2 (Apache 2.0), unchanged.
ls -l "$OUT"
