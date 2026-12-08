#!/usr/bin/env bash
# Builds the signed standalone terminal APK with the Android SDK command line tools only.
# The wallet tab installs this component so the shell runs under a different Android UID.
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/android-tools/sdk}}"
BT="$SDK/build-tools/34.0.0"
PLATFORM="$SDK/platforms/android-36/android.jar"
export JAVA_HOME="${JAVA_HOME:-$HOME/android-tools/jdk}"
export PATH="$JAVA_HOME/bin:$PATH"

OUT="build"
APK_NAME="LiteDogeTerminal-1.0.0.1.apk"
MIN_SDK=21
TARGET_SDK=36
VERSION_CODE=10001
VERSION_NAME="1.0.0.1"

KS="${LITEDOGE_KEYSTORE:-../litedoge-android/release/upload.keystore}"
KS_PROPS="${LITEDOGE_KEY_PROPS:-../litedoge-android/release/upload-key.properties}"

[ -x "$BT/aapt2" ] || { echo "aapt2 not found in $BT" >&2; exit 1; }
[ -f "$PLATFORM" ] || { echo "android.jar not found at $PLATFORM" >&2; exit 1; }

prop() { sed -n "s/^$1=//p" "$KS_PROPS" | head -1; }

rm -rf "$OUT"
mkdir -p "$OUT/compiled" "$OUT/classes" "$OUT/gen" "$OUT/dex"

echo "[1/6] compiling resources"
"$BT/aapt2" compile --dir res -o "$OUT/compiled/res.zip"

echo "[2/6] linking resources"
"$BT/aapt2" link \
  -o "$OUT/app-unsigned.apk" \
  -I "$PLATFORM" \
  --manifest AndroidManifest.xml \
  -R "$OUT/compiled/res.zip" \
  --java "$OUT/gen" \
  --min-sdk-version "$MIN_SDK" \
  --target-sdk-version "$TARGET_SDK" \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  --auto-add-overlay

echo "[3/6] compiling java"
find java "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac --release 8 -Xlint:-options -classpath "$PLATFORM" -d "$OUT/classes" @"$OUT/sources.txt"

echo "[4/6] dexing"
# shellcheck disable=SC2046
"$BT/d8" --release --min-api "$MIN_SDK" --lib "$PLATFORM" --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')
cp "$OUT/dex/classes.dex" "$OUT/classes.dex"
(cd "$OUT" && zip -q app-unsigned.apk classes.dex)

echo "[5/6] aligning"
"$BT/zipalign" -f 4 "$OUT/app-unsigned.apk" "$OUT/app-aligned.apk"

echo "[6/6] signing"
if [ -f "$KS" ] && [ -f "$KS_PROPS" ]; then
  STOREPASS="$(prop storePassword)"
  KEYPASS="$(prop keyPassword)"
  ALIAS="$(prop keyAlias)"
  "$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$STOREPASS" \
    --ks-key-alias "$ALIAS" --key-pass "pass:$KEYPASS" \
    --out "$APK_NAME" "$OUT/app-aligned.apk"
  echo "      signed with the upload key ($ALIAS)"
else
  KS="${HOME}/.android/debug.keystore"
  mkdir -p "$(dirname "$KS")"
  if [ ! -f "$KS" ]; then
    keytool -genkeypair -keystore "$KS" -storepass android -keypass android \
      -alias androiddebugkey -dname "CN=LiteDoge Terminal, O=LiteDoge" \
      -keyalg RSA -keysize 2048 -validity 10000 >/dev/null 2>&1
  fi
  "$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
    --out "$APK_NAME" "$OUT/app-aligned.apk"
  echo "      WARNING: signed with the debug key" >&2
fi

"$BT/apksigner" verify --print-certs "$APK_NAME" | head -4
echo
echo "Built $APK_NAME"
ls -lh "$APK_NAME"
