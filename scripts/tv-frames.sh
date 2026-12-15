#!/bin/sh
# Frame timing on a TV, leg by leg, in the owner's own copy of CasaAmp. See docs/real-tv-checklist.md.
# Usage: scripts/tv-frames.sh <adb serial> com.skullpluggery.casaamp
# The app must be showing Home, with nothing else in front. The route only moves focus and opens pages: it
# never presses OK on a track, a play or transport button, a speaker or the queue, so nothing plays.
set -eu

APP=com.skullpluggery.casaamp
KEY_PAUSE=0.4
SETTLE=2
LOAD=6
REST=10

if [ $# -ne 2 ]; then
    echo "usage: $0 <adb serial> $APP" >&2
    exit 2
fi
serial=$1
package=$2
if [ "$package" != "$APP" ]; then
    echo "refusing to drive $package: only $APP may be driven" >&2
    exit 2
fi

shell() { adb -s "$serial" shell "$@"; }

in_front() {
    if ! shell dumpsys window | grep -q "mCurrentFocus=Window{[^ ]* [^ ]* $package/"; then
        echo "stopped at '$1': $package is not in front" >&2
        exit 1
    fi
}

# Frames, janky share and percentiles since the leg started, and the span from the first frame's vsync to
# the last frame's completion: for a leg that opens a page, how long the page took to be fully drawn.
report() {
    stats=$(shell dumpsys gfxinfo "$package" | tr -d '\r' | awk '
        /^Total frames rendered:/ { frames = $4 }
        /^Janky frames:/ { janky = $4 }
        /^50th percentile:/ { p50 = $3 }
        /^90th percentile:/ { p90 = $3 }
        /^99th percentile:/ { p99 = $3 }
        /^50th gpu percentile:/ { g50 = $4 }
        END { printf "%7s %9s %7s %7s %7s %9s", frames, janky, p50, p90, p99, g50 }')
    span=$(shell dumpsys gfxinfo "$package" framestats | tr -d '\r' | awk -F, '
        /^Flags,/ { for (i = 1; i <= NF; i++) { if ($i == "IntendedVsync") v = i; if ($i == "FrameCompleted") c = i }; next }
        v && /^[0-9]/ { if (first == "" || $v < first) first = $v; if ($c > last) last = $c }
        END { if (first == "") print "-"; else printf "%dms", (last - first) / 1000000 }')
    printf "%-14s %s %9s\n" "$1" "$stats" "$span"
}

# A leg: the keys, one every KEY_PAUSE seconds and each only while the app is in front, then `wait`
# seconds for what they started to finish.
run() {
    name=$1
    wait=$2
    shift 2
    in_front "$name"
    shell dumpsys gfxinfo "$package" reset > /dev/null
    for key in "$@"; do
        in_front "$name"
        shell input keyevent "KEYCODE_$key"
        sleep "$KEY_PAUSE"
    done
    sleep "$wait"
    report "$name"
}

leg() { name=$1; shift; run "$name" "$SETTLE" "$@"; }
load() { name=$1; shift; run "$name" "$LOAD" "$@"; }
rest() { run "$1" "$REST"; }

# Whether the app's own player has something (playing or paused), so now playing has a track to show.
has_track() {
    shell dumpsys media_session | tr -d '\r' | awk -v p="package=$package" '
        index($0, p) && $0 !~ (p ".") { mine = 1; next }
        /package=/ { mine = 0 }
        mine && /state=PlaybackState/ { found = ($0 ~ /PLAYING|PAUSED/) }
        END { exit found ? 0 : 1 }'
}

printf "%-14s %7s %9s %7s %7s %7s %9s %9s\n" leg frames janky p50 p90 p99 gpu-p50 drawn-in
leg home-shelf DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT
leg home-back DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT
leg home-down DPAD_DOWN DPAD_DOWN DPAD_DOWN
leg home-up DPAD_UP DPAD_UP DPAD_UP
# Through the rail: Home's item is focused when the rail opens, Library is two below it.
load open-library DPAD_LEFT DPAD_DOWN DPAD_DOWN DPAD_CENTER
leg library-grid DPAD_DOWN DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_DOWN DPAD_DOWN
# The Artists grid: OK opens an artist's page.
load open-artist DPAD_CENTER
leg back-library BACK
# To Home through the rail, never with Back: Back on Home would leave the app.
load back-home DPAD_LEFT DPAD_UP DPAD_UP DPAD_CENTER
if has_track; then
    leg to-mini DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN \
        DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN
    load now-playing DPAD_CENTER
    rest np-rest
    leg controls DPAD_UP DPAD_RIGHT DPAD_LEFT
    # The controls hide by themselves after 5 s, so the next Back leaves now playing for Home.
    rest np-controls-hide
    leg leave-np BACK
else
    echo "now playing skipped: the app's player has no track"
fi
