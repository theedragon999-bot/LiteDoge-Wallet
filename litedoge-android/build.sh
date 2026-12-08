#!/usr/bin/env bash
# Builds the signed APK and the Play-ready AAB with the Android SDK command line tools only.
# Requires: JDK 17+, Android SDK platform 36 + build-tools 34.0.0, libs/core-3.5.3.jar.
#
# Signing: release/upload.keystore + release/upload-key.properties (never committed). Without
# them the script falls back to the debug key so local build still work, and says so loudly.
# Bundling: set BUNDLETOOL_JAR or drop bundletool-all.jar in ~/android-tools/bundletool.jar.
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/android-tools/sdk}}"
BT="$SDK/build-tools/34.0.0"
PLATFORM="$SDK/platforms/android-36/android.jar"
export JAVA_HOME="${JAVA_HOME:-$HOME/android-tools/jdk}"
export PATH="$JAVA_HOME/bin:$PATH"

ZXING="libs/core-3.5.3.jar"
OUT="build"
APK_NAME="LiteDoge-3.14.0.0.apk"
AAB_NAME="LiteDoge-3.14.0.0.aab"
BUNDLETOOL="${BUNDLETOOL_JAR:-$HOME/android-tools/bundletool.jar}"
MIN_SDK=21
TARGET_SDK=36
VERSION_CODE=31400
VERSION_NAME="3.14.0.0"

KS="release/upload.keystore"
KS_PROPS="release/upload-key.properties"

[ -x "$BT/aapt2" ] || { echo "aapt2 not found in $BT" >&2; exit 1; }
[ -f "$PLATFORM" ] || { echo "android.jar not found at $PLATFORM (install platforms;android-$TARGET_SDK)" >&2; exit 1; }
[ -f "$ZXING" ] || { echo "missing $ZXING" >&2; exit 1; }

prop() { sed -n "s/^$1=//p" "$KS_PROPS" | head -1; }

rm -rf "$OUT"
mkdir -p "$OUT/compiled" "$OUT/classes" "$OUT/gen" "$OUT/dex"

echo "[1/9] compiling resources"
"$BT/aapt2" compile --dir res -o "$OUT/compiled/res.zip"

link() {
  "$BT/aapt2" link \
    -o "$1" \
    -I "$PLATFORM" \
    --manifest AndroidManifest.xml \
    -R "$OUT/compiled/res.zip" \
    --java "$OUT/gen" \
    --min-sdk-version "$MIN_SDK" \
    --target-sdk-version "$TARGET_SDK" \
    --version-code "$VERSION_CODE" \
    --version-name "$VERSION_NAME" \
    --auto-add-overlay \
    -A assets \
    "${@:2}"
}

echo "[2/9] linking resources (apk)"
link "$OUT/app-unsigned.apk"

echo "[3/9] compiling java"
find java "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac --release 8 -Xlint:-options -classpath "$PLATFORM:$ZXING" -d "$OUT/classes" @"$OUT/sources.txt"

echo "[4/9] dexing"
# shellcheck disable=SC2046
"$BT/d8" --release --min-api "$MIN_SDK" --lib "$PLATFORM" --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class') "$ZXING"
cp "$OUT/dex/classes.dex" "$OUT/classes.dex"
(cd "$OUT" && zip -q app-unsigned.apk classes.dex)
if [ -d lib ]; then
  find lib -type f | zip -q "$OUT/app-unsigned.apk" -@
fi

echo "[5/9] aligning"
"$BT/zipalign" -f 4 "$OUT/app-unsigned.apk" "$OUT/app-aligned.apk"

echo "[6/9] signing apk"
if [ -f "$KS" ] && [ -f "$KS_PROPS" ]; then
  STOREPASS="$(prop storePassword)"
  KEYPASS="$(prop keyPassword)"
  ALIAS="$(prop keyAlias)"
  "$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$STOREPASS" \
    --ks-key-alias "$ALIAS" --key-pass "pass:$KEYPASS" \
    --out "$APK_NAME" "$OUT/app-aligned.apk"
  echo "      signed with the upload key ($ALIAS)"
else
  KS="$OUT/debug.keystore"
  if [ ! -f "$KS" ]; then
    keytool -genkeypair -keystore "$KS" -storepass android -keypass android \
      -alias androiddebugkey -dname "CN=LiteDoge Android, O=LiteDoge" \
      -keyalg RSA -keysize 2048 -validity 10000 >/dev/null 2>&1
  fi
  "$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
    --out "$APK_NAME" "$OUT/app-aligned.apk"
  echo "      WARNING: signed with the debug key - Google Play will reject this" >&2
fi

echo "[7/9] linking resources (proto) for the bundle"
link "$OUT/app-proto.apk" --proto-format
rm -rf "$OUT/base"
mkdir -p "$OUT/base/manifest" "$OUT/base/dex"
unzip -q "$OUT/app-proto.apk" -d "$OUT/base"
if [ -f "$OUT/base/AndroidManifest.xml" ]; then
  mv "$OUT/base/AndroidManifest.xml" "$OUT/base/manifest/AndroidManifest.xml"
fi
cp "$OUT/dex/classes.dex" "$OUT/base/dex/classes.dex"
if [ -d lib ]; then
  cp -a lib "$OUT/base/"
fi

echo "[8/9] building the app bundle"
(cd "$OUT/base" && zip -qr ../base.zip .)
if [ -f "$BUNDLETOOL" ]; then
  rm -f "$AAB_NAME"   # bundletool refuses to overwrite
  java -jar "$BUNDLETOOL" build-bundle --modules="$OUT/base.zip" --output="$AAB_NAME" >/dev/null
  java -jar "$BUNDLETOOL" validate --bundle="$AAB_NAME"
else
  echo "      bundletool not found at $BUNDLETOOL, skipping $AAB_NAME" >&2
fi

echo "[9/9] verifying"
"$BT/apksigner" verify --print-certs "$APK_NAME" | head -4
if [ -f "$AAB_NAME" ]; then
  ls -lh "$AAB_NAME"
fi
echo
echo "Built $APK_NAME"
ls -lh "$APK_NAME"
