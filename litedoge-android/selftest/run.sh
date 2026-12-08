#!/usr/bin/env bash
# Compiles the whole app plus every self-test and runs the headless suites.
# This is the command the README points at; it keeps the classpaths in one place so the
# documented verification cannot drift from the sources.
set -euo pipefail
cd "$(dirname "$0")/.."

SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/android-tools/sdk}}"
BT="$SDK/build-tools/34.0.0"
PLATFORM="$SDK/platforms/android-36/android.jar"
export JAVA_HOME="${JAVA_HOME:-$HOME/android-tools/jdk}"
export PATH="$JAVA_HOME/bin:$PATH"

ZXING="libs/core-3.5.3.jar"
JSON="libs/json-20240303.jar"
OUT="build-test-all"

[ -x "$BT/aapt2" ] || { echo "aapt2 not found in $BT" >&2; exit 1; }
[ -f "$PLATFORM" ] || { echo "android.jar not found at $PLATFORM" >&2; exit 1; }
[ -f "$ZXING" ] || { echo "missing $ZXING" >&2; exit 1; }
[ -f "$JSON" ] || { echo "missing $JSON" >&2; exit 1; }

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes"

echo "[1/3] linking resources for R.java"
"$BT/aapt2" compile --dir res -o "$OUT/res.zip"
"$BT/aapt2" link \
  -o "$OUT/resources.apk" \
  -I "$PLATFORM" \
  --manifest AndroidManifest.xml \
  -R "$OUT/res.zip" \
  --java "$OUT/gen" \
  --min-sdk-version 21 \
  --target-sdk-version 36 \
  --auto-add-overlay

echo "[2/3] compiling the app and the self-tests"
find java "$OUT/gen" selftest -name '*.java' > "$OUT/sources.txt"
javac --release 8 -Xlint:-options -classpath "$PLATFORM:$ZXING:$JSON" -d "$OUT/classes" @"$OUT/sources.txt"

echo "[3/3] running the suites"
fail=0

run() {
  local label="$1"
  shift
  local log="$OUT/$label.log"
  if "$@" > "$log" 2>&1; then
    if grep -q "FAIL" "$log"; then
      echo "FAIL $label"
      grep "FAIL" "$log" | head -20
      fail=1
    else
      echo "ok   $label"
    fi
  else
    echo "FAIL $label (exit $?)"
    tail -20 "$log"
    fail=1
  fi
}

CP="$OUT/classes:$JSON"
run P2PTest java -cp "$CP" P2PTest
run P2PExplorerTest java -cp "$CP" P2PExplorerTest
run LightChainTest java -cp "$CP" LightChainTest
run RpcExplorerTest java -cp "$CP" RpcExplorerTest
run SelfTest java -cp "$CP" info.litedoge.wallet.core.SelfTest
run NativeChainTest java -cp "$CP" NativeChainTest
run ChessTest java -cp "$CP" info.litedoge.wallet.chess.ChessTest
run BoardTest java -cp "$CP" info.litedoge.wallet.arcade.BoardTest
run RelayTest java -cp "$CP" RelayTest
run CoreTest java -cp "$CP" CoreTest
run PaymentRequestTest java -cp "$CP" PaymentRequestTest
run BlackjackTest java -cp "$CP" BlackjackTest
run EuchreTest java -cp "$CP" EuchreTest
run HeartsTest java -cp "$CP" HeartsTest
run SpadesTest java -cp "$CP" SpadesTest
run SolitaireTest java -cp "$CP" info.litedoge.wallet.solitaire.SolitaireTest
run DogeeSpeechTest java -cp "$CP" DogeeSpeechTest
run DogeePromptTest java -cp "$CP" DogeePromptTest

# The terminal self-test lives in its own app; compile it against the same JDK.
TERMINAL="../litedoge-terminal"
if [ -d "$TERMINAL" ]; then
  mkdir -p "$OUT/terminal"
  javac --release 8 -Xlint:-options -d "$OUT/terminal" \
    "$TERMINAL/java/info/litedoge/terminal/TarExtractor.java" \
    "$TERMINAL/java/info/litedoge/terminal/ShellSession.java" \
    "$TERMINAL/selftest/TerminalTest.java"
  run TerminalTest java -cp "$OUT/terminal" TerminalTest
fi

# SelfTest is also consumed by reference.py; keep a copy at the documented path.
cp "$OUT/SelfTest.log" selftest-output.txt

if [ "$fail" -ne 0 ]; then
  echo "SELF-TESTS FAILED" >&2
  exit 1
fi
echo "ALL SELF-TESTS PASSED"
