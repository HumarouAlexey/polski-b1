#!/usr/bin/env bash
# Builds Polski-B1.apk without Gradle: aapt2 + javac + d8 + zipalign + apksigner.
# Bundles the exam MP3s from $AUDIO_DIR (default ~/Downloads); pass --lite to leave them out.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
APP="$(dirname "$HERE")"
export PATH="${JAVA_HOME:-$HOME/.jdks/jbr-21.0.11}/bin:$PATH"
SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
BT="$SDK/build-tools/36.0.0"
JAR="$SDK/platforms/android-34/android.jar"
JDK="${JAVA_HOME:-$HOME/.jdks/jbr-21.0.11}"
OUT="$HERE/build"
KS="$HERE/b1.keystore"

rm -rf "$OUT" && mkdir -p "$OUT/res" "$OUT/classes" "$OUT/assets/www"
cp -r "$APP/index.html" "$APP/data" "$APP/img" "$OUT/assets/www/"
if [ "${1:-}" != "--lite" ]; then
  mkdir -p "$OUT/assets/www/audio"
  python3 -I -c 'import json,sys;print("\n".join(e["audio"] for e in json.load(open(sys.argv[1]))))' "$APP/data/exams.json" |
  while read -r f; do
    src="${AUDIO_DIR:-$HOME/Downloads}/$f"
    [ -f "$src" ] || { echo "missing audio: $src" >&2; exit 1; }
    ln "$src" "$OUT/assets/www/audio/$f" 2>/dev/null || cp "$src" "$OUT/assets/www/audio/$f"
  done
fi

"$BT/aapt2" compile --dir "$HERE/res" -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$JAR" --manifest "$HERE/AndroidManifest.xml" \
  -A "$OUT/assets" "$OUT/res.zip" --auto-add-overlay -0 mp3 -0 png

"$JDK/bin/javac" -source 8 -target 8 -nowarn -Xlint:-options -encoding UTF-8 \
  -classpath "$JAR" -d "$OUT/classes" $(find "$HERE/src" -name '*.java')
"$BT/d8" --release --min-api 26 --lib "$JAR" --output "$OUT" $(find "$OUT/classes" -name '*.class')

cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT" && zip -q -j unsigned.apk classes.dex)
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

if [ ! -f "$KS" ]; then
  "$JDK/bin/keytool" -genkeypair -keystore "$KS" -alias b1 -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass b1trener -keypass b1trener -dname "CN=Polski B1" >/dev/null 2>&1
fi
PATH="$JDK/bin:$PATH" "$BT/apksigner" sign --ks "$KS" --ks-pass pass:b1trener --key-pass pass:b1trener \
  --out "$APP/Polski-B1.apk" "$OUT/aligned.apk"
PATH="$JDK/bin:$PATH" "$BT/apksigner" verify "$APP/Polski-B1.apk"
ls -la "$APP/Polski-B1.apk"
