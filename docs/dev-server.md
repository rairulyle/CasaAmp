# Dev server

A fake Music Assistant 2.10.16 server for checks on the emulator, so playback, queues, grouping and volume can be changed freely without touching a real server. It is test code under `core/src/jvmTest/.../core/dev/`; nothing in the app depends on it.

## Run it

```sh
./gradlew :core:devServer
```

- Serves `http://127.0.0.1:8095`, bound to loopback only. The emulator reaches it as `http://10.0.2.2:8095`; enter that address on the sign-in screen.
- Sign in with username `demo`, password `demo`. These are fixed test values, not secrets.
- `CASAAMP_DEV_PORT=9000` picks another port.
- `CASAAMP_DEV_BIG_QUEUE=1` gives Kitchen a 1,200-item queue (stopped at item 641) for paging checks.
- `CASAAMP_DEV_EVENT_DELAY_MS=400` sends each command's reply first and the events it caused that many milliseconds later (default 0: events first, then the reply). Real speakers often report a change from a later device callback; this shows how the app copes with late events. Events from time passing (track changes) are not delayed.
- Every command that changes something is printed with its arguments, so you can count what the app sent (for example, seeks while a key is held).
- Stop it with Ctrl+C. Every start begins from the same world; nothing is saved.

Tests use it directly: `DevServer(0).apply { start() }`, then `boundPort`, `world` and `stop()`. `DevServer(0, eventDelayMillis = 400)` is the event delay switch.

## The world

All names are invented.

| Speaker | State |
|---|---|
| Living Room | playing item 4 of 14 |
| Kitchen | idle, empty queue (or the big queue); can group with Living Room and Bedroom |
| Bedroom | paused at 12 s in item 2 of 6 |
| Office | unavailable |
| Garage Subwoofer | `hide_in_ui`, so the app does not list it |
| Lobby Web Player | `private`, so the app does not list it |

Tracks are 25 to 40 s long, so track changes can be watched. Each item has its own artwork (`proxy_id`) and an audio format of FLAC 16/44.1, 24/48 or 24/96.

## What it imitates

- The WebSocket protocol on `/ws`: the hello frame on connect (`server_version` 2.10.16, `schema_version` 65, `name` "CasaAmp Dev"), `auth/login` (failures as `{"success": false, ...}`, not an error), `auth`, `auth/logout` (revokes the token and closes its sockets), `time`.
- Errors: a command before `auth` gets 20, a bad token 23, an unknown command 12, an unavailable player 10, an empty queue 8, a seek past the end 12.
- `players/all`, `players/cmd/play_pause`, `volume_set`, `volume_mute`, `set_members`.
- `player_queues/all`, `items` (`limit`, `offset`), `play_pause`, `next`, `previous`, `skip`, `seek`, `play_index`, `shuffle`, `repeat`, `move_item`, `delete_item`, `clear`, `transfer`.
- The events the real server sends for those: `player_updated` (whole player), `queue_updated` (whole queue), `queue_items_updated` followed by `queue_updated`, `queue_time_updated` (bare float) on start, seek and skip. Events only flow after `auth`.
- The full wire shapes of players, queues and items, including the legacy alias keys (`state`, `group_childs`, `display_name`, `hide_player_in_ui`, `extra_data`).
- Grouping: the leader's `group_members` lists its own id first; a member's `synced_to` is the leader and its `active_source` is the leader's queue.
- Transfer moves the items, position and playing state to the target queue and clears the source.
- Position: a playing queue's `elapsed_time_last_updated` is when it started; it moves to the next item when the current one's duration has passed.
- `GET /info` (the hello JSON) and `GET /imageproxy/<64 hex>?size=` (a PNG gradient derived from the id; 400 for a bad id or a size outside 0, 80, 160, 256, 512, 1024; 404 for an id the world does not have).
- `current_media.image_url` points at the stream server (`http://127.0.0.1:8097/imageproxy/...`), as on a real server, so the app's rewrite to the entered address is exercised.

## What it does not imitate

- Audio. Nothing plays; time just passes.
- Library, search, recommendations, `play_media` and every other command not listed above (they get error 12).
- Group volume commands, sleep timers, player options, Sendspin.
- Token expiry. Any token the dev server issued is accepted after a restart until it is revoked, and revocations are forgotten on restart.
- Partial (chunked) replies, the outbound queue limit and the 25 s heartbeat timing beyond Ktor's own pings.
