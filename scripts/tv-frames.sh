#!/bin/sh
# Frame timing for CasaAmp Dev, the debug and perf builds. See "The perf build and frame timing" in docs/dev-server.md.
#
#   scripts/tv-frames.sh watch <adb serial> <seconds> <label>
#       Sends nothing. Resets the app's frame statistics, waits while a person uses the app (on a TV, with
#       the remote), then prints the frames, the janky frames (deadline missed) and the frame
#       time percentiles. Use it on a real TV.
#   scripts/tv-frames.sh route <emulator serial>
#       Drives a fixed D-pad route on the emulator, signed in to the dev server: Home's hero and shelves, an album
#       page, the top bar and its compact player, now playing, the controls, the queue panel and Library.
#       It checks the screen (uiautomator)
#       before every OK and every Back and stops on any surprise. It refuses any serial that is not an
#       emulator: keys sent to a real device can land on a track, a play button or Sign out.
set -eu
# Git Bash would rewrite the device paths below into Windows paths.
export MSYS_NO_PATHCONV=1

APP=com.skullpluggery.casaamp.dev
KEY_PAUSE=0.4
SETTLE=2
LOAD=5
CONTROLS_REST=8

usage() {
    echo "usage: $0 watch <adb serial> <seconds> <label>" >&2
    echo "       $0 route <emulator serial>" >&2
    exit 2
}

[ $# -ge 2 ] || usage
mode=$1
serial=$2

shell() { adb -s "$serial" shell "$@"; }

header() { printf "%-16s %7s %9s %7s %7s %7s %9s\n" leg frames janky p50 p90 p99 gpu-p50; }

report() {
    shell dumpsys gfxinfo "$APP" | tr -d '\r' | awk -v leg="$1" '
        /^Total frames rendered:/ { frames = $4 }
        /^Janky frames:/ { janky = $4 }
        /^50th percentile:/ { p50 = $3 }
        /^90th percentile:/ { p90 = $3 }
        /^99th percentile:/ { p99 = $3 }
        /^50th gpu percentile:/ { g50 = $4 }
        END { printf "%-16s %7s %9s %7s %7s %7s %9s\n", leg, frames, janky, p50, p90, p99, g50 }'
}

reset() { shell dumpsys gfxinfo "$APP" reset > /dev/null; }

if [ "$mode" = watch ]; then
    [ $# -eq 4 ] || usage
    reset
    sleep "$3"
    header
    report "$4"
    exit 0
fi

[ "$mode" = route ] && [ $# -eq 2 ] || usage
case "$serial" in
    emulator-*) ;;
    *)
        echo "refusing to send keys to $serial: the route runs only on an emulator; on a real device use watch" >&2
        exit 2
        ;;
esac

stop() {
    echo "stopped: $1" >&2
    exit 1
}

DUMP=/sdcard/casaamp-route.xml

# The screen as lines of focused|text|content-desc|resource-id|left|top|right|bottom, one per node. A dump that
# fails stops the route: an old file must never stand in for the screen.
screen() {
    shell rm -f "$DUMP"
    shell uiautomator dump "$DUMP" | grep -q "dumped to" || stop "the screen could not be read"
    shell cat "$DUMP" | tr -d '\r' | sed 's/<node /\n<node /g' | awk '
        /^<node / {
            f = $0; sub(/.* focused="/, "", f); sub(/".*/, "", f)
            t = $0; sub(/.* text="/, "", t); sub(/".*/, "", t)
            d = $0; sub(/.* content-desc="/, "", d); sub(/".*/, "", d)
            r = $0; sub(/.* resource-id="/, "", r); sub(/".*/, "", r)
            b = $0; sub(/.* bounds="\[/, "", b); sub(/\]".*/, "", b); gsub(/\]\[/, ",", b)
            print f "|" t "|" d "|" r "|" b
        }' | tr ',' '|'
}

in_front() {
    shell dumpsys window | grep -q "mCurrentFocus=Window{[^ ]* [^ ]* $APP/" || stop "$APP is not in front"
}

# Home, scrolled to its first or its second shelf.
expect_home() {
    screen | awk -F'|' '$2 == "Recently played" || $2 == "Recently added albums" { found = 1 } END { exit !found }' || stop "expected Home"
}

# Some node on screen has this text or description.
is_shown() {
    screen | awk -F'|' -v want="$1" '$2 == want || $3 == want { found = 1 } END { exit !found }'
}

expect_shown() {
    is_shown "$1" || stop "expected '$1' on screen"
}

expect_gone() {
    if is_shown "$1"; then
        stop "did not expect '$1' on screen"
    fi
}

# The focused node has this text or description, holds a node that has it, or is labelled by it just below.
expect_focus() {
    screen | awk -F'|' -v want="$1" '
        { f[NR] = $1; t[NR] = $2; d[NR] = $3; l[NR] = $5; top[NR] = $6; r[NR] = $7; b[NR] = $8 }
        END {
            for (i = 1; i <= NR; i++) if (f[i] == "true") {
                if (t[i] == want || d[i] == want) exit 0
                for (j = 1; j <= NR; j++) if (t[j] == want || d[j] == want) {
                    if (l[j] >= l[i] && r[j] <= r[i] && top[j] >= top[i] && b[j] <= b[i]) exit 0
                    if (t[j] == want && l[j] == l[i] && top[j] >= b[i] && top[j] - b[i] < 80) exit 0
                }
            }
            exit 1
        }' || stop "expected focus on '$1'"
}

# The focused node has this test tag: the mini-player's track, not its buttons or a track row, or the hero's button.
expect_focus_tag() {
    screen | awk -F'|' -v want="$1" '$1 == "true" && $4 == want { found = 1 } END { exit !found }' || stop "expected focus on '$1'"
}

run() {
    name=$1
    wait=$2
    shift 2
    in_front
    reset
    for key in "$@"; do
        in_front
        shell input keyevent "KEYCODE_$key"
        sleep "$KEY_PAUSE"
    done
    sleep "$wait"
    report "$name"
}

leg() { name=$1; shift; run "$name" "$SETTLE" "$@"; }
load() { name=$1; shift; run "$name" "$LOAD" "$@"; }

# The route takes longer than what is left of a queue that has played for a while, and a player at the queue's end keeps
# its controls: some songs back, there is enough.
in_front
for key in PREVIOUS PREVIOUS PREVIOUS PREVIOUS PREVIOUS PREVIOUS PREVIOUS PREVIOUS PLAY; do
    shell input keyevent "KEYCODE_MEDIA_$key"
    sleep "$KEY_PAUSE"
done
sleep "$LOAD"

header
expect_shown "Recently played"
expect_focus_tag "hero-button"
leg hero-pages DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT
leg hero-back DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT
leg home-first DPAD_DOWN
leg home-shelf DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT
leg home-back DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT
leg home-down DPAD_DOWN
expect_focus "Paper Thimbles"
load open-album DPAD_CENTER
expect_shown "Shuffle"
leg album-down DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN
# Back on a scrolled page jumps to its top and puts focus on the bar's Home; the compact player is one Left away.
expect_focus "Slow Postcard"
leg to-top BACK
expect_focus "Home"
leg to-mini DPAD_LEFT
expect_focus_tag "mini-player"
load now-playing DPAD_CENTER
expect_gone "Library"
# Paused, or a next track without lyrics could close them first.
leg np-pause MEDIA_PAUSE
# Lyrics open by themselves, and stay closed only while the player is open. A song without any would leave that to the
# next one, in the middle of a later leg, so the route goes back to one that has them.
for back in 1 2 3 4 5 6 7 8; do
    if is_shown "Close lyrics"; then break; fi
    shell input keyevent KEYCODE_MEDIA_PREVIOUS
    sleep "$SETTLE"
    shell input keyevent KEYCODE_MEDIA_PAUSE
    sleep "$SETTLE"
done
expect_shown "Close lyrics"
leg lyrics-close BACK
expect_gone "Close lyrics"
expect_focus "Lyrics"
leg to-play DPAD_UP
expect_focus "Play"
# While music plays the controls go after 3 s without a key (Settings, "Hide buttons after"), sooner than the screen can be
# read, and that they go says that it plays. An arrow after that only brings them back.
leg np-play MEDIA_PLAY
run np-rest "$CONTROLS_REST"
expect_gone "Next"
leg controls DPAD_UP DPAD_RIGHT DPAD_LEFT
# Paused they stay, and no next track lays out the rows of the way to the queue anew.
leg np-pause-again MEDIA_PAUSE
expect_shown "Next"
# Over the speaker, the bar and the quality to the names, and past the heart.
leg to-more DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT
expect_focus "More"
leg more-open DPAD_CENTER
leg to-queue DPAD_DOWN
expect_focus "Queue"
load queue-open DPAD_CENTER
expect_shown "Clear"
leg queue-close BACK
expect_gone "Clear"
expect_gone "Library"
leg leave-np BACK
# The album page again, with focus back on the compact player; Back from the bar of a page goes back.
expect_focus_tag "mini-player"
expect_shown "Shuffle"
load album-back BACK
expect_home
# Past both shelves' titles, the hero's button and its words.
leg to-bar DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_RIGHT DPAD_RIGHT
expect_focus "Library"
load open-library DPAD_CENTER
leg library-grid DPAD_DOWN DPAD_DOWN DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_DOWN DPAD_DOWN
# Back from the scrolled grid jumps to its top and the bar's Library, then Home is two Lefts away.
expect_shown "Albums"
leg library-top BACK
expect_focus "Library"
leg bar-home DPAD_LEFT DPAD_LEFT
expect_focus "Home"
load open-home DPAD_CENTER
expect_home
