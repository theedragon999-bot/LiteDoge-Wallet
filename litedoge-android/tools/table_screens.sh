#!/bin/sh
# Repeatable screenshot sweep for the LiteDoge arcade tables.
#
# Usage:
#   tools/table_screens.sh [--states] [output-dir] [device-serial]
#   tools/table_screens.sh [--states] [--out DIR] [--serial SERIAL]
#
# The script uses the already-installed info.litedoge.wallet APK. It does not build or install.
# It drives one device (or $ANDROID_SERIAL) through three display overrides, force-stops the app
# between launches, and writes <size>-<activity>.png files. A trap resets wm size and density on
# every exit path, including Ctrl-C and failures, so the emulator returns to its physical display.
#
# --states adds two best-effort interaction shots:
#   * Blackjack: taps Stand at the middle of the action row (about 74% down the screen; the Stand
#     button is the middle of the three). Waits two seconds for the dealer/bots to settle.
#   * Euchre: waits for the opening bid to resolve and captures the discard prompt. The prompt is
#     Canvas text with no accessibility node, so it cannot be detected reliably; the file is named
#     -discard but may show play if the AI did not order up first.
set -eu

SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
ADB="${ADB:-$HOME/android-tools/sdk/platform-tools/adb}"
APP="info.litedoge.wallet"
DEFAULT_OUT="$SCRIPT_DIR/../shots/table-screens"

OUT_DIR=""
SERIAL="${ANDROID_SERIAL:-}"
STATES=0

usage() {
    cat <<'EOF'
Usage: tools/table_screens.sh [--states] [output-dir] [device-serial]
       tools/table_screens.sh [--states] [--out DIR] [--serial SERIAL]

  --states        Add Blackjack-after-Stand and Euchre-discard captures.
  --out DIR       Output directory (default: litedoge-android/shots/table-screens).
  --serial SERIAL adb device serial (default: $ANDROID_SERIAL or the only device).
  -h, --help      Show this help.
EOF
}

die() {
    echo "table_screens: $*" >&2
    exit 1
}

while [ $# -gt 0 ]; do
    case "$1" in
        --states) STATES=1; shift ;;
        --out)
            [ $# -ge 2 ] || { usage; exit 2; }
            OUT_DIR=$2
            shift 2
            ;;
        --serial)
            [ $# -ge 2 ] || { usage; exit 2; }
            SERIAL=$2
            shift 2
            ;;
        -h|--help) usage; exit 0 ;;
        --) shift; break ;;
        -*) usage; exit 2 ;;
        *) break ;;
    esac
done

if [ -z "$OUT_DIR" ]; then
    if [ $# -gt 0 ]; then
        OUT_DIR=$1
        shift
    else
        OUT_DIR=$DEFAULT_OUT
    fi
fi
if [ -z "$SERIAL" ] && [ $# -gt 0 ]; then
    SERIAL=$1
    shift
fi
[ $# -eq 0 ] || { usage; exit 2; }

[ -x "$ADB" ] || die "adb not found at $ADB"

adb_run() {
    if [ -n "$SERIAL" ]; then
        "$ADB" -s "$SERIAL" "$@"
    else
        "$ADB" "$@"
    fi
}

STATE=$(adb_run get-state 2>/dev/null || true)
[ "$STATE" = "device" ] || die "no ready device${SERIAL:+ $SERIAL} (adb says: ${STATE:-nothing})"

if ! adb_run shell pm path "$APP" 2>/dev/null | grep -q .; then
    die "$APP is not installed on this device; install the APK first"
fi

mkdir -p "$OUT_DIR"

cleanup() {
    # Always put the device back on its physical display, even if a capture failed.
    adb_run shell wm size reset >/dev/null 2>&1 || true
    adb_run shell wm density reset >/dev/null 2>&1 || true
}
trap cleanup EXIT HUP INT TERM

capture() {
    adb_run exec-out screencap -p > "$OUT_DIR/$1.png"
}

launch() {
    adb_run shell am force-stop "$APP" >/dev/null 2>&1 || true
    adb_run shell am start -W -n "$APP/.$1" >/dev/null
}

SIZES="720x1280:320 1080x2340:440 1440x3120:480"
ACTIVITIES="CardRoomActivity BlackjackActivity EuchreActivity HeartsActivity SpadesActivity SolitaireActivity PokerActivity TournamentsActivity ChessActivity PoolActivity"

for spec in $SIZES; do
    SIZE=${spec%%:*}
    DENSITY=${spec#*:}
    W=${SIZE%x*}
    H=${SIZE#*x}

    echo "== $SIZE @ ${DENSITY}dpi =="
    adb_run shell wm size "$SIZE"
    adb_run shell wm density "$DENSITY"
    sleep 1

    for activity in $ACTIVITIES; do
        echo "  $activity"
        launch "$activity"
        sleep 1.5
        capture "$SIZE-$activity"

        if [ "$STATES" -eq 1 ]; then
            case "$activity" in
                BlackjackActivity)
                    # Stand is the middle of Hit/Stand/Double; its centre sits about 74% down.
                    adb_run shell input tap $((W / 2)) $((H * 74 / 100))
                    sleep 2
                    capture "$SIZE-BlackjackActivity-after-stand"
                    ;;
                EuchreActivity)
                    # No uiautomator node exists for the Canvas prompt; wait and take the best
                    # available frame. On a fresh table the left AI usually orders up by then.
                    sleep 2
                    capture "$SIZE-EuchreActivity-discard"
                    ;;
            esac
        fi
    done
done

echo "Restoring display..."
cleanup
trap - EXIT HUP INT TERM
echo "Screenshots written to $OUT_DIR"
