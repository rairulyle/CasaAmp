#!/bin/sh
# Frame timing on a TV, leg by leg, with the perf build. See docs/real-tv-checklist.md.
# Usage: scripts/tv-frames.sh <adb serial> com.skullpluggery.casaamp.perf
# The app must be signed in to the dev server and showing Home, with nothing else in front.
set -eu

PERF=com.skullpluggery.casaamp.perf
KEY_PAUSE=0.4
SETTLE=2
REST=10

if [ $# -ne 2 ]; then
    echo "usage: $0 <adb serial> $PERF" >&2
    exit 2
fi
serial=$1
package=$2
if [ "$package" != "$PERF" ]; then
    echo "refusing to drive $package: only $PERF, which signs in to the dev server, may be driven" >&2
    exit 2
fi

shell() { adb -s "$serial" shell "$@"; }

in_front() {
    if ! shell dumpsys window | grep -q "mCurrentFocus=.*$package/"; then
        echo "stopped at '$1': $package is not in front" >&2
        exit 1
    fi
}

report() {
    shell dumpsys gfxinfo "$package" | tr -d '\r' | awk -v leg="$1" '
        /^Total frames rendered:/ { frames = $4 }
        /^Janky frames:/ { janky = $4 }
        /^50th percentile:/ { p50 = $3 }
        /^90th percentile:/ { p90 = $3 }
        /^99th percentile:/ { p99 = $3 }
        /^50th gpu percentile:/ { g50 = $4 }
        /^90th gpu percentile:/ { g90 = $4 }
        END { printf "%-14s %7s %9s %7s %7s %7s %9s %9s\n", leg, frames, janky, p50, p90, p99, g50, g90 }'
}

# A leg: the keys, one every KEY_PAUSE seconds and each only while the app is in front, then SETTLE
# seconds for what they started to finish.
leg() {
    name=$1
    shift
    in_front "$name"
    shell dumpsys gfxinfo "$package" reset > /dev/null
    for key in "$@"; do
        in_front "$name"
        shell input keyevent "KEYCODE_$key"
        sleep "$KEY_PAUSE"
    done
    sleep "$SETTLE"
    report "$name"
}

# A leg with no keys: REST seconds of what the screen draws by itself.
rest() {
    in_front "$1"
    shell dumpsys gfxinfo "$package" reset > /dev/null
    sleep "$REST"
    report "$1"
}

printf "%-14s %7s %9s %7s %7s %7s %9s %9s\n" leg frames janky p50 p90 p99 gpu-p50 gpu-p90
leg home-shelf DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT
leg home-down DPAD_DOWN DPAD_DOWN DPAD_DOWN
leg home-albums DPAD_UP DPAD_UP
leg open-item DPAD_CENTER
leg play DPAD_CENTER
leg to-mini DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN
leg now-playing DPAD_CENTER
rest np-rest
leg controls DPAD_UP DPAD_RIGHT DPAD_LEFT
leg queue-open DPAD_RIGHT DPAD_RIGHT DPAD_CENTER
leg queue-close BACK
# The controls hide by themselves after 5 s, so the next Back leaves now playing.
rest np-after-queue
leg leave-np BACK
# To Home through the rail, never with Back: Back on Home would leave the app.
leg back-home DPAD_LEFT DPAD_CENTER
