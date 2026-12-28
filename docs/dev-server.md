# Dev server

A fake Music Assistant 2.10.16 server for checks on the emulator, so browsing, playback, queues, grouping and volume can be exercised freely without touching a real server. It is test code under `core/src/jvmTest/.../core/dev/`; nothing in the app depends on it.

## Run it

```sh
./gradlew :core:devServer
```

- Serves `http://127.0.0.1:8095`, bound to loopback only. The emulator reaches it as `http://10.0.2.2:8095`; enter that address on the sign-in screen.
- To sign in from another device on the emulator (the code on Connect), the browser on this computer and the app must use the same server address, so the emulator reaches the dev server at the computer's loopback address instead: `adb -s emulator-5554 reverse tcp:8095 tcp:8095`, then enter `http://127.0.0.1:8095` on Connect. Remove it afterwards with `adb -s emulator-5554 reverse --remove tcp:8095`.
- Sign in with username `demo`, password `demo` ("Demo Listener", no avatar, sees every speaker), or `guest`, `guest` ("Marlo Quist", with an avatar the dev server serves, sees only Bedroom and Kitchen through its `player_filter`), so switching accounts shows other speakers and other music, or `visitor`, `visitor` ("Wren Calloway", the guest role: sees and browses everything, but changes no likes, playlists or audio settings, and from 2.11 every playback, volume, queue and grouping command gets error 22 too). `demo` is an admin; `guest` has the user role, which controls queues but gets 22 for normalization, DSP and a speaker's settings. These are fixed test values, not secrets.
- `CASAAMP_DEV_PORT=9000` picks another port.
- A second copy can run at the same time on another port, for checking an address change: start `CASAAMP_DEV_PORT=8096 ./gradlew :core:devServer` in a second terminal while the first runs, then change the address in Settings from `http://10.0.2.2:8095` to `http://10.0.2.2:8096`. Both copies accept every token either one issued (with the same token epoch), so the change succeeds without signing in again; stopping the second copy before the check gives the "unreachable" case.
- `CASAAMP_DEV_BIG_QUEUE=1` gives Kitchen a 1,200-item queue (the start of the 1,300-track playlist, stopped at item 641) for paging checks.
- `CASAAMP_DEV_SLOW=1` sends every `music/*` and `statistics/*` reply and every image 1.5 s late, to see loading states.
- `CASAAMP_DEV_BIG_LIBRARY=1` adds 500 albums across all letters (some start with a digit) with 4 tracks each, so the Albums grid has more than one page, and 450 more singles by Hollin Vey that only Spotify has, for a service that lists releases a page at a time. With `CASAAMP_DEV_SERVER_VERSION=2.11.1` the Library then offers "Jump to" on Albums; Tracks has more than one page without it too.
- `CASAAMP_DEV_FLAKY=1` makes the items call of the second Home row ("Recently added albums") fail with error 1, to see a row drop out. The real server answers a failed row with an empty list instead; the dev library has both kinds of row (an error with this switch, and "Recently favorited tracks", which is always empty).
- `CASAAMP_DEV_PARTY=1` loads the Party plugin with guest access on, and three of Living Room's next songs are guests' (the first of them boosted). Without it the server has no such plugin.
- `CASAAMP_DEV_SERVER_ID=…` sets the `server_id` it reports (default `casaamp-dev-0000000000000001`). A copy with another id is another server to the app: an address change to it is refused, as with a real second server. The debug switch `dev_servers` lists such copies as found on the network.
- `CASAAMP_DEV_SERVER_VERSION=2.11.1` sets the version it reports (default 2.10.16). The hello changes, and so does what the server has: a command from 2.11 gets error 12 on 2.10, and an argument or field from 2.11 is ignored or missing there (see "What it imitates"). From 2.11 the app offers the Stats screen and top artists on Home, a sleep timer for the end of the track, "Jump to" in Library, "Appears on" on an artist's page and the full list of a Home row that was cut, and likes are each user's own (`favorite_updated`) instead of shared (`media_item_updated`), with dislikes beside them.
- `CASAAMP_DEV_TOKEN_EPOCH=2` rejects every token issued by a start with another epoch (the default is none), as a server that lost its stored tokens would. Restart with a new value to see the app's forced sign-out.
- `CASAAMP_DEV_EVENT_DELAY_MS=400` sends each command's reply first and the events it caused that many milliseconds later (default 0: queue events first, then the reply, then one `player_updated` for each speaker that changed). Real speakers often report a change from a later device callback; this shows how the app copes with late events. Events from time passing (track changes) are not delayed.
- Every command that changes something is printed with its arguments, so you can count what the app sent (for example, seeks while a key is held). `music/*` reads are not printed.
- Stop it with Ctrl+C. Every start begins from the same world; nothing is saved.

Tests use it directly: `DevServer(0).apply { start() }`, then `boundPort`, `world` and `stop()`. The switches are constructor parameters too: `eventDelayMillis = 400`, `musicDelayMillis = 1_500` (slow), `flaky = true`, `partyPlugin = true`, `serverVersion = "2.11.1"`. `beforePlayback` is a suspend function that a command which starts or moves the music waits for before it does anything, while other commands go on: a test completes a deferred there to be a server that takes long to start. `now` is its clock, so a test can let a track or a timer end at once, and `wait` stands in for the delays above.

## The world

All names are invented.

| Speaker | State |
|---|---|
| Living Room | playing item 4 of 14, from the first album; can group with Kitchen and Bedroom |
| Kitchen | idle, empty queue (or the big queue); can group with Living Room and Bedroom |
| Bedroom | paused at 12 s in item 2 of 6, Autoplay on and the last 2 items added by it; can group with Living Room and Kitchen |
| Office | unavailable |
| Garage Subwoofer | `hide_in_ui`, so the app does not list it |
| Lobby Web Player | `private` and `hide_in_ui`, so the app does not list it |
| Study Web Player | `private` but not hidden, so the app lists it; cannot group with any speaker |
| Alcove Light | type `light`, not hidden, as Music Assistant 2.11 shows a client without audio; the app does not list it, though it is first by name |

The queues hold library tracks. As on the real server, a queue's `sources` name the artists, albums, playlists and endless mixes that were played or added to it; Bedroom and the big queue start without any, for checks of a server that names none. Tracks are 25 to 40 s long, so track changes can be watched. Two are longer: track 16, Bedroom's current item, is 4 minutes long, with dense synced lyrics, for watching the lyrics scroll; track 24, "Harbour Song" on "Hollow Gardens" (album 3), is 3:38, FLAC 24/96, bit-perfect, with synced lyrics and a cover of its own (a harbour at dusk), for screenshots of now playing.

### The library

Generated from a fixed seed, so every start (and every screenshot) is the same. All names are invented.

- 24 album artists, one without artwork ("Wrenfield Static"). One name is long enough to truncate ("The Extraordinarily Patient Lighthouse Keepers of Wenmouth").
- 60 generated albums: 45 albums, 6 EPs, 6 singles, 3 compilations, 4 to 12 tracks each, years 1971 to 2026, each in FLAC 16/44.1, 24/48 or 24/96. Albums 8, 27 and 52 have no artwork (nor do their tracks). A few titles are long (album 6, 19, 47). On a compilation each track has its own artist. "Twelve Hundred Small Studies" (album 33) has two discs, each numbered from 1.
- 512 tracks.
- "Hollin Vey" (artist 2) has fourteen more library releases (albums 61 to 74, made after the rest so nothing above changed), for every rule of the artist page: albums "Weather for Two" and "Attic Light" (both 2021), "Compass Without a Needle" (no year), "Window Seasons" (2015), "Paper Harbour" (2012), "The Long Tram" (2010), "Glass Orchard" (2008) and "Northern Attic" (2005), so her Albums shelf runs past ten cards; a live album "Live at the Copper Harbour" (2020) and a compilation "Small Studies, Collected" (2019, all tracks hers), which show in Albums with their type named; EPs "Borrowed Staircase" (2023) and "Tram Lines" (2019); singles "Signal Fires" (2024) and "Postcard from Saltgrave" (2022). She is also on Spotify (`sp-artist-2`, whose provider row lists `artist_albums` and `artist_toptracks`): Spotify lists its own copies of "Weather for Two", "Attic Light" and "Borrowed Staircase" (which the library albums map to, so the page shows each once), plus six releases only Spotify has: "Lantern Weather" (album, 2025), "Quiet Harbour" (single, 2025), "Folded Maps" (EP, 2020) and a single "Weather for Two" (2021, the album's title and year), and two other versions of that album, "Deluxe Edition" (2022) and "Live in Ostrel" (live, 2023), with their own tracks (`spotify--dev://album/sp-album-901` and so on). They open and play like any album. SoundCloud (`sc-artist-2`) lists two more, neither of them an album: "Kitchen Demos" (EP, 2018) and "Harbour Lights, Rough Mix" (single, 2017), and its own copy of "Borrowed Staircase", so her page has all of the source filter: Your library, SoundCloud, Spotify. Her top tracks are twelve, Spotify's ranking resolved to library tracks, the third only on Spotify. Spotify's own item for her (`spotify--dev://artist/sp-artist-2`) is the last card of Random artists; `music/artists/get` for it returns her library item, as the real server does, so her page opened from it must also read the library's albums. "Corvin Ashgrove Trio" (artist 3) has, from 2.11, the top tracks Music Assistant takes from ListenBrainz when no provider of the artist has any: three library tracks and "Last Boat to Velmora", known only by a MusicBrainz id (provider `external`, no mappings, on an album that is `external` too). It plays, but has no "Go to album". No other artist is on Spotify, so their top tracks are empty, as on a real server for an artist only in local files, and their pages show their own tracks instead.
- One more artist, "Tamsin Gale-Ferrow", owns no album: she has track 3 of each compilation, so the Artists list (`album_artists_only`) leaves her out while search and `album_artists_only=false` find her.
- 9 playlists; "The Very Long Drive North" has 1,300 tracks (repeating the library), so it arrives in partial replies. Two have no artwork of their own, for the hero's playlist fallback on Home and Library: "Mixtape Without a Sleeve" (its tracks all have artwork; it is also in Recently played) and "Unlabelled Field Recordings" (only tracks of the albums without artwork, so no artwork anywhere). "Songs Spotify Also Has" lists Spotify's own items, as a playlist of a service does: the tracks of "Live at the Slow Compass", FLAC 16/44.1 from Spotify, whose library items also have FLAC 24/96 from Dev Files, then two tracks only Spotify has. Under focus the first ones show as hi-res from Dev Files at once, which is what plays, and only just after the page opens as lossless from Spotify first; the last two stay as listed. The second track is the exception: it too shows Dev Files FLAC 24/96, but Spotify streams it as FLAC 24/44.1, as when Music Assistant cannot open the file. Once it plays, its row here, its row on the album, the queue, Now playing and the audio path all say Spotify FLAC 24/44.1, and its rows still do after it.
- 5 radio stations. Three name the song they play, always the same one: "Quillfield FM" a track of the library, "Radio Saltgrave 97.4" one that only Spotify has, "The Lighthouse Hour" one that nobody has.
- Apart from those, every item has artwork (every other artist has an image too) with its own `proxy_id`, served by `/imageproxy/`.
- Artwork is a two-color gradient made from the item's id, except four test covers on Living Room's queue, right after the track it starts on (item 4), so Next reaches them: track 5 is pure white, track 6 pure black, track 7 hard-edged colored rings cut by fine dark lines, track 8 a checkerboard with a bright disc and fine diagonal lines. They show how text, the background and the vinyl record cope with the extremes and with detail. Four more look like real artwork, for judging the hero on Home and Library (its crop, its fade and the shade under the top bar), and are the first items of Recently played: "Hollow Gardens" (album 3) is a bright cream poster with a face whose hair touches the top edge and its title on the bottom edge; "Oskar Vellmond" (artist 5) is a wide 16:9 group photo with heads near the top, as artist images often are (at `size=512` it is 512 × 288); "Night Ferry to Ostrel" (playlist 2) is a dark night scene with lettering right under the top edge and on the bottom edge; "Slow Comet" (album 12) is big type on a vivid red from edge to edge. "The Extraordinarily Patient Lighthouse Keepers of Wenmouth" (artist 7, also in Recently played) is pure white: the brightest hero, under a name that takes two lines.
- Home (`music/recommendations`) has 7 rows: Recently played (a mix of every kind: albums, artists, playlists, tracks and a radio station, plus one podcast, a kind the app leaves out), Recently added albums, Random artists, Favorite playlists, Favorite radio stations, Most played tracks (`enabled_by_default` false, so the app leaves it out) and Recently favorited tracks (its items call returns an empty list). That is what `demo` sees. `guest` has a Discover layout (`discover.rows` in the preferences of `auth/me`): Favorite radio stations first, then Most played tracks, which it turned on, then the rest; Random artists hidden.
- 6 genres; "Unheard of" holds nothing, so the app does not list it. "Folk" has artists, albums, tracks, playlists and a radio station.
- `demo` starts with likes: artists 2 and 5, albums 3 and 12, playlist 2, radio station 1 and every fortieth track from track 4 on (Living Room's). On 2.10 these are everyone's; from 2.11 the other users start with none.
- Playlist 3 ("Quill & Ink: Songs for Writing") cannot be edited; every other can.
- Artists with an even number have 12 similar artists (Hollin Vey, for one), the others none. Tamsin Gale-Ferrow appears on the compilations.
- The search word "quill" finds something of every kind.

### Listening history

Made up when the server starts, ending at that moment, so its dates move with the day but its favorites stay the same. `demo` has played for 100 days, up to 33 tracks a day; `guest` for 12 days, up to 8 a day, with other favorites; `visitor` has played nothing, for the empty state. Every play is of a library track, and nothing played on the dev server is added. Tracks are short, so listening times are too.

### Lyrics

All lyric text is invented. Living Room's queue holds tracks 1 to 14 (it plays track 4); Bedroom's holds 15 to 20 (paused on track 16).

| Track | `music/tracks/get` `metadata` | `metadata/get_track_lyrics` |
|---|---|---|
| 1 | `lrc_lyrics` with `[ti:]`, `[ar:]`, `[al:]`, `[by:]`, `[length:]` tags, and `lyrics` | the same |
| 2 | `lyrics` only (plain, with a blank line between verses) | the same |
| 4 | `lrc_lyrics` only: `[offset:+250]`, one- and three-digit fractions, two timestamps on one line, blank timed lines (instrumental gaps), lines out of order | the same |
| 5 | LRC text in the plain `lyrics` field, `lrc_lyrics` null | the same |
| 6 | neither | `[plain, lrc]` (found only by the lookup) |
| 7 | neither | `[plain, null]` |
| 8 | `lrc_lyrics` with `[m:ss]` and `[mm:ss:xx]` timestamps | the same |
| 16 | `lrc_lyrics`: a line every 3 to 5 s for 4 minutes, two of them blank | the same |
| 24 | `lrc_lyrics`: verses and a chorus, with blank lines between them | the same |
| any other | neither | `[null, null]` |

### Audio path and quality

Each track's stream and its listing follow its id, in a cycle of ten, so Living Room's queue (tracks 1 to 14) shows every case with Next and Previous. Every track streams what it lists, except the Spotify-like case 3 and the second track of "Live at the Slow Compass" (below). Only the item that plays carries `streamdetails.audio_processing`, with its queue's speaker (and that speaker's group members) in `outputs[].player_ids`; every other item has none, as on the real server.

| Track (id, then every tenth) | Listed (`provider_mappings`) | Stream (`streamdetails`) | Path |
|---|---|---|---|
| 1 | Dev Files, the album's FLAC | the same FLAC | no chain: no verdict |
| 2 | SoundCloud, MP3 128 kbps | MP3 128 kbps, delivered FLAC 16/44.1 | Poor: lossy source (128 kbps) |
| 3 | Spotify, Ogg Vorbis 320 kbps | FLAC 16/44.1 from Spotify, untouched, bit-perfect | Bit-perfect: the listing says lossy, the stream is lossless |
| 4 | Dev Files, the album's FLAC | the same, untouched, bit-perfect | Bit-perfect (Living Room starts here) |
| 5 | Dev Files, FLAC 24/96 | the same FLAC 24/96, delivered FLAC 24/48 | Good: resampled |
| 6 | Dev Files, the album's FLAC | float processing, a parametric EQ and −2 dB output gain, normalization −6.2 dB | Good, 2.5 stars: DSP, normalization (Bedroom is paused on track 16, this case, there also at speed 1.25× and with ambient sound: Fair, 2 stars) |
| 7 | Dev Files, the album's FLAC | float processing, standard crossfade | Excellent: crossfade |
| 8 | two mappings: Spotify Ogg 320 and Dev Files FLAC 24/96 | FLAC 24/96, untouched, bit-perfect | Bit-perfect, a hi-res source; the list shows the FLAC, the better mapping |
| 9 | Dev Files, the album's FLAC | delivered as PCM `s16le` 48 kHz 16-bit | Good: the server's one conversion to a 48 kHz 16-bit output: resampled and/or reduced depth by the server, nothing more on a 48/16 output |
| 10 | Spotify, Ogg Vorbis 320 kbps | Ogg Vorbis 320 kbps, delivered FLAC 16/44.1 | Fair: lossy source (320 kbps) |

These settings start on, belong to a speaker or its queue, and can be changed from the audio path panel; the stream details then follow, up to bit-perfect once nothing is left. They come back when the server restarts.

| Setting | Command | Shows |
|---|---|---|
| Normalization, per queue | `config/player_queues/save` | at once |
| DSP, per speaker (a grouped speaker keeps its own) | `config/players/dsp/get`, `config/players/dsp/save` | at once |
| Crossfade, per queue | `player_queues/crossfade` | from the next track, as on the real server; the queue's `crossfade_enabled` at once |
| Speed, per queue item (Bedroom's) | `player_queues/set_playback_speed` | at once |
| Ambient sound, per queue (Bedroom's) | `player_queues/overlay` | at once |

Radio stations stream MP3 at 128 kbps from RadioBrowser (Poor). Albums list the album's FLAC from Dev Files, except the first three of "Recently added albums", which list the real server's placeholder (`content_type` `?`, 16/44.1): the tracks of Sleepless Orchard (59) are all FLAC 24/96, those of Paper Thimbles (60) list no format either, and Live at the Slow Compass (58) is also on Spotify, which lists FLAC 16/44.1 for it, while its tracks are also FLAC 24/96 from Dev Files: its badge starts as lossless from Spotify and becomes hi-res from Dev Files. The tracks of all three stream their album's FLAC untouched, outside the cycle above. Playlists, artists and radios keep their single mapping.

`providers` lists Dev Files (`filesystem_local--dev`), Spotify (`spotify--dev`), SoundCloud (`soundcloud--dev`), Music Assistant (`builtin--dev`), RadioBrowser (`radiobrowser--dev`) and the two player providers, in the real `ProviderInstance` shape. `providers/manifests` names the icon files each has, and `providers/icon` serves them as the real server does (data URIs over the WebSocket), as invented shapes, none of them a real service's logo: Dev Files has a flat shape to tint (`monochrome`) and a colored one (`default`, svg), Spotify only a colored png (`default`), SoundCloud only colors for a dark ground (`dark`, svg), and RadioBrowser, Music Assistant and the player providers none, so the app shows its own generic source icon for them (a radio station in the queue, for example). Living Room, Kitchen and Bedroom say they are reached over AirPlay, Chromecast and DLNA while they have something to play; the other speakers name no protocol. The dev server has no Sendspin, so this device is never one of its speakers: the stages for this device's own output show only with the debug switch `own_player`.

## What it imitates

- The WebSocket protocol on `/ws`: the hello frame on connect (`server_version` 2.10.16 with `schema_version` 65, or 2.11 with 133, `name` "CasaAmp Dev"), `auth/login` (failures as `{"success": false, ...}`, not an error), `auth`, `auth/logout` (revokes the token and closes its sockets), `time`.
- Errors: a command before `auth` gets 20, a bad token 23, a playback or queue command of the visitor 22 (from 2.11), an unknown command 12, music for an unavailable player 10 (its volume and mute commands do nothing and succeed, as there), music from an empty queue 8, a seek past the end 12, a command that plays, moves or changes the volume of a speaker the user may not see 22, `next`, `previous`, `seek` and `skip` for the own queue of a speaker that plays along 12, an item the queue does not have 3.
- `providers` (no filter by type).
- `providers/manifests` (`domain`, `icon`, `icon_images` and the other manifest keys) and `providers/icon` (`provider` a domain or instance id, `variant` default `default`): a data URI, or null for a variant the provider has no file for.
- The Party plugin (only with `CASAAMP_DEV_PARTY=1`; error 12 without it): `party/url` (the guests' link: the external address, else the one of remote access, else the server's own; null without guest access), `party/player` (the speaker from its settings, else the one that plays; without guest access null on 2.10 and still answered from 2.11), and `config/providers/get_value` for its `enable_guest_access` (22 for the visitor). A test sets `server.party` and calls `setGuestAccess`. Guests cannot join, add or boost.
- `auth/me` and `auth/scopes` (what each role may do; the guest role lost control of speakers and queues in 2.11).
- `config/player_queues/save` (only `values.volume_normalization`; answers nothing), `config/players/dsp/get` and `save` (the whole DSP setup, with `player_dsp_config_updated`). `config/players/save` (a speaker's `name`, told as `player_updated`, which wins over the one it registers with, and an empty one brings that back, and `output_channels`, which every speaker but the light has for itself, and Living Room, Kitchen and Bedroom also for the protocol they are reached over; `player_config_updated`, in 2.10 under the protocol's id for its own; other keys are ignored; the music does not start again as it does on the real server). An admin only. `config/players/get` for everyone: the plain settings, with `enabled`, and those channels; 999 for a speaker it has no settings of.
- `players/all`, `players/cmd/play_pause`, `play`, `pause` `volume_set`, `volume_mute`, `set_members`, and `group_volume_up` and `group_volume_down` (a step of 1 to 3 for the loudest member; the others move with it).
- `players/currently_playing_track` (2.11; `library_only`): the track that plays, or the one a radio station names, as the library has it if it does.
- `players/sleep_timer/set` (`seconds`, or, from 2.11, `mode` `end_of_item`; without `seconds` 2.10 answers 999), `get` and `clear`: they go to the group leader, a timer set before a speaker joined stays on that speaker, and a timer shows as `sleep_timer_expires_at` and, from 2.11, `sleep_timer_mode` on the player and stops what it plays along with.
- `player_queues/all`, `items` (`limit`, `offset`), `play_pause`, `pause`, `resume`, `next`, `previous`, `skip`, `seek`, `play_index`, `shuffle`, `repeat`, `move_item`, `delete_item` (for an item that was played or is playing 2.11 answers 12 and 2.10 does nothing), `clear`, `transfer`, `save_as_playlist`, `autoplay` (on adds 5 tracks whenever fewer than 5 are left; only from 2.11 are those marked `added_by_autoplay`, does off remove the ones still to play, and does a queue that repeats answer 12), `crossfade`, `set_playback_speed` (for any track, while the real server takes only audiobooks and podcast episodes), `overlay` (`enabled` only).
- `player_queues/play_media`: `media` as a uri, an item object with a `uri`, or a list of those. An artist plays the artist's tracks, an album or playlist its tracks in order, a track or radio station itself. `option`: `play` inserts after the current item and starts it, `replace` replaces the queue and starts at the first item, `next` inserts after the current item without changing what plays, `replace_next` replaces what comes after the current item, `add` appends (no `option` means `play`). `start_item` (an item id or uri) starts at that track of an album or playlist: the tracks before it are left out, or join the rest when the play is shuffled; one that is not in it gets 2. For anything else it only keeps the first item first in a shuffled play. `shuffle` true shuffles what `play` and `replace` start and leaves the queue's shuffle on; without it a queue whose shuffle is on shuffles too, except for an album, which turns it off. A `radio_playlist://playlist/<uri>` (an endless mix; `radio_mode` true makes one of every uri) plays 5 tracks of that item and 20 others: a single batch, while the real server goes on for as long as it plays. As there, the queue is then `is_dynamic`, and `shuffle` and `repeat` get 12. A bad uri gets 14, an unknown item 2. A radio station never ends and cannot be seeked.
- `music/recommendations`, `music/recommendations/items` (`provider` and `item_id`, both required: a missing one gets 3; an unknown row or a provider other than `recommendations` gets an empty list; from 2.11 a row stops at 10 items, as the real server's do). As on the real server, Recently added albums sends summary albums (artists, provider mappings, artwork in `metadata.images`, no top-level `image`); the other rows send item mappings (a top-level `image`, no artists).
- `music/browse` (`path`, none or `root` for the providers that have folders; `limit` and `offset` from 2.11, while 2.10 ignores them and sends a folder whole). Every folder starts with the one that leads back up, which counts in a page. Dev Files has a folder for each of the first four artists, with one for each album in it, "Empty Crate" (nothing in it), "Loose Takes" (240 files, more than one page) and one file beside them; each file is listed by its name alone, as there, and is a track of the library. Spotify has "Albums" and "New Releases" (which can be played whole), RadioBrowser stations two folders down and an empty category. Music Assistant and SoundCloud cannot be browsed. A folder that does not exist gets 999, and a provider that is not loaded only the way back to the start. `play_media` with `<provider>://folder/<folder>` plays all below it. From 2.11 also `discover://recommendations/<item_id>`: the folder that leads back up, then the whole row (Recently added albums is all 60 generated albums there, so it scrolls); 2.10 knows no such path and gives only the folder that leads back up.
- Whole numbers sent as floats, as real providers pass them on: a third of the tracks' durations go out as `30.4` and a third as `30.0`, every 44.1 kHz `sample_rate` as `44100.0` (as Qobuz listings send it), the years of odd-year albums as `2021.0` and the disc numbers of even-numbered tracks as `1.0`.
- `music/{artists,albums,tracks,playlists,radios}/library_items` (`limit`, `offset`, `order_by`, `album_artists_only`, `favorite` true or, for dislikes, false, which on 2.10 is all that is not liked, `provider` an instance id or a list of them) as summary items: null-valued keys left out, provider mappings with their `audio_format` (as the recorded real server sends, though the reference says `[]`), `metadata` with only the images, album and artists as item mappings (an artist named inside another item has no image, as on the real server). `sort_name` drops a leading "the", "a" or "an". `order_by` takes `sort_name` and `name` with their `_desc`, `timestamp_added_desc`, `play_count_desc` and `last_played_desc` (made up from each item's id; playing something does not change them), `random` (from 2.11 kept by `random_seed`; without one every page is shuffled anew), `year_desc` and `album_artist_name` for albums and `track_artist_name` for tracks; any other gets 3 from 2.11 and leaves the list unsorted on 2.10.
- `music/{artists,albums,tracks,playlists,radios}/count` (`album_artists_only` for artists).
- `statistics/plays_over_time` (`day` and `month` only), `statistics/top_items` (tracks, artists, albums) and `statistics/listening_time` (by artist only) from 2.11, for the signed-in user. `users` and `all_users` are ignored.
- `music/favorites/set_item` (2.11: true likes, false dislikes, null neither), `add_item` and `remove_item` (2.10), and `music/get_library_item`. Liking or disliking an album or track only Spotify has gives it a library id, but does not list it in the library.
- Audiobooks and podcasts: `music/{audiobooks,podcasts}/library_items`, `get` and `count`, and `music/podcasts/podcast_episodes`, which 2.10 sends whole, as the service lists them (oldest first here) and in partial replies of 500, and 2.11 in one reply, the newest first, with `limit` and `offset`. They are found by `music/search`, and the ones in progress at the start are the Home row "In progress". "The Lighthouse That Kept Its Own Hours" (12 chapters, 2:03:04 into it, a description in HTML) and "The Ferryman's Almanac" (25 minutes, 40 s into it) are in progress, "Kettles: A Short History" is new and names its author as text only, "A Rough Guide to Quiet Places" is played and has no chapters. "The Kettle Hour Podcast" has two played episodes, two in progress (the fifth with chapters) and two new ones; "Nobody Has Recorded This Yet" has none. `play_media` goes on half a second before where an audiobook or episode was left, starts a finished one over, starts an audiobook at the chapter whose number is `start_item` (3 for one it does not have), and plays a podcast from the episode in `start_item`, else from the oldest that is not played, on to the newest. How far one is played is noted when it is paused, stopped or left, as one for every user; the real server keeps it for each and also notes it while it plays.
- `music/playlists/add_playlist_tracks`: at once instead of in the background; a track the playlist has is left out, as on the real server. Both this and `save_as_playlist` last until the server stops.
- `music/genres/overview`, and `library_items` and `get` for genres.
- `music/{artists,albums,tracks}/letter_index` and `music/artists/artist_appears_on` from 2.11, and `music/artists/similar_artists`.
- `music/albums/album_versions`: what Spotify and SoundCloud have under the album's name by its artist, less the copies the album maps to. "Weather for Two" (61) has three and "Borrowed Staircase" (64) one, on SoundCloud, both with more from Hollin Vey; "The Orchard Sessions" (23) has neither, as the only album of Ruben Castellane-Holt.
- `music/tracks/track_versions` and `track_albums`: what Spotify and SoundCloud have under the track's name by its artist, and the albums these and the library's are on, one of each name and version. `music/tracks/similar_tracks`: 12 for a track by an artist on Spotify, none for others. "Weather for Two" (track 513, the first of album 61) shows all three shelves on its page: similar tracks, three other versions and two more albums. "Lanterns Over Quill Bay" (track 1) shows none.
- `music/artists/top_tracks` (see Hollin Vey above), and `artist_albums` for a provider: Spotify's listing for its artist id, an empty list for the files provider (which has no artist albums listing). `get`, `album_tracks` and `play_media` also take Spotify's items, named by instance id or domain.
- `music/{type}s/get`, `album_tracks`, `artist_albums`, `artist_tracks`, `playlist_tracks` as full items (`metadata.images`, no top-level `image`); playlist tracks carry `position` (from 1). As 2.10 the lists of `album_tracks`, `artist_albums`, `artist_tracks`, `top_tracks` and `playlist_tracks` are whole whatever `limit` says, and `playlist_tracks` comes in partial replies of 500. From 2.11 each is one reply and takes `limit` and `offset`: 500 items when `limit` is missing, all of them for 0, so a list the app forgets to ask for in full is cut here too. Spotify lists an artist's releases 100 at a time, newest first: 2.10 and a `limit` of 0 give the first 100; on 2.11 an `offset` past them with `sort_field` `release_date` and `sort_direction` `desc` loads up to 200 more. An unknown item gets 2.
- `music/search` (`search_query`, `media_types`, `limit` per type, default 25, `providers` a list of instance ids or domains with `library` for the library, all of them when missing): case-insensitive substring match on names, full items, every result key present; a blank query finds nothing. The library, Spotify and SoundCloud take turns up to the limit, then the library's come first; the services give only albums and tracks the library does not have. "harbour" finds albums in each.
- The events the real server sends for those: `player_updated` (whole player), `queue_updated` (whole queue), `queue_items_updated` followed by `queue_updated`, `queue_time_updated` (bare float) on start, seek and skip. As there, `player_updated` comes after the reply, once for each speaker however often it changed; without the delay of a quarter of a second. Events only flow after `auth`. What someone else does to the server is up to a test: `world.removePlayer`, `disablePlayer` and `addPlayer` (`player_removed`, or `player_updated` as unavailable, then `player_added` and `queue_added`), `unloadProvider` and `loadProvider` (`providers_updated`), and `saveHomeLayout` (`user_updated`, from 2.11, to that user only).
- The full wire shapes of players, queues and items, including the legacy alias keys (`state`, `group_childs`, `display_name`, `hide_player_in_ui`, `extra_data`).
- Grouping: the leader's `group_members` lists its own id first; a member's `synced_to` is the leader and its `active_source` is the leader's queue. `can_group_with` names players: none for a member, and never the leader of a group that is playing or paused. A speaker already in another group leaves that one first. A speaker that cannot join is left out of `set_members` without an error, as on the real server; only a target without the `set_members` feature gets 9. To see the Speakers panel's pending state, start with `CASAAMP_DEV_EVENT_DELAY_MS=4000`; with `15000` a change is not confirmed in time and fails.
- A queue that stays paused for 30 s stops: it is idle and goes on from the same position when it is played. Bedroom, paused from the start, stays paused until it has been played. A queue that played to its end has `ended`: it stays on its last item, starts over when it is played, and goes on with what `add` gives it; any other option starts it afresh. `next` on the last item does nothing, `previous` starts a track again once it has played for 5 s, a `move_item` past either end does nothing, and turning shuffle off puts what is still to play back in order.
- A speaker that plays along and is given music of its own leaves its group.
- Transfer moves the items, position and playing state to the target queue and clears the source.
- Position: a playing queue's `elapsed_time_last_updated` is when it started; it moves to the next item when the current one's duration has passed.
- `metadata/get_track_lyrics` (`track` the whole track object, answered by its `item_id`) as a 2-element array `[plain, lrc]`; lyrics in `metadata.lyrics` and `metadata.lrc_lyrics` of full tracks.
- `POST /auth/login` over HTTP, as a browser on another device calls it to sign in for CasaAmp: JSON `{"provider_id": "builtin", "credentials": {"username", "password"}, "device_name"}`, answered `{"success": true, "token", "user"}` or `{"success": false, "error"}` with 401 (a body that is not a JSON object gets 400). Every answer and the `OPTIONS` preflight carry the real server's CORS headers (`Access-Control-Allow-Origin: *`). The dev server does not imitate the 403 "Setup required" answer.
- `GET /info` (the hello JSON) and `GET /imageproxy/<64 hex>?size=` (a PNG gradient derived from the id; 400 for a bad id or a size outside 0, 80, 160, 256, 512, 1024; 404 for an id the world does not have).
- `current_media.image_url` points at the stream server (`http://127.0.0.1:8097/imageproxy/...`), as on a real server, so the app's rewrite to the entered address is exercised.

## What it does not imitate

- Audio. Nothing plays; time just passes. A setting that restarts the music on the real server only shows its new state here.
- Commands of one connection that run at the same time: one waits for the one before it, except behind `beforePlayback`.
- Every command not listed above (they get error 12), including the other playlist commands, browsing anything but the rows of Home, a single podcast episode, and the versions and collections of audiobooks and podcasts. Playing something does not change Recently played.
- Group players (sync groups and universal groups), a leader handing its group over when it leaves, group volume commands, player options, Sendspin.
- The lyrics lookup's normalizing (LRC text found in the plain field is not moved to `lrc`).
- Token expiry. Any token the dev server issued is accepted after a restart (with the same token epoch) until it is revoked, and revocations are forgotten on restart.
- The cut at 500 that 2.10 makes, whatever is asked, in an artist's library albums and tracks. Partial replies for anything but `playlist_tracks` and `podcast_episodes`, the outbound queue limit and the 25 s heartbeat timing beyond Ktor's own pings.
- Server-side search ranking and caching, shuffle-aware `add`, and the per-type default when `option` is missing.

## Debug switches

Debug builds and the perf build (not release builds) have a receiver that sets the display and audio preferences from a computer, for scripted runs. The normal way to choose a look is in Settings, Appearance. It is protected by the `DUMP` permission, which the adb shell holds:

```sh
adb shell am broadcast -n com.skullpluggery.casaamp.dev/com.skullpluggery.casaamp.debug.DebugPreferencesReceiver --es now_playing_look vinyl --ez reduce_effects false
```

- `color_source`: where the colors come from, `dynamic` or `oled_black` (`ColorSource`, see `docs/theming.md`).
- `now_playing_look`: how now playing looks, `cover` or `vinyl` (`NowPlayingLook`, see `docs/theming.md`).
- `reduce_effects`: no motion: the lyrics and the title do not ease, the backdrop, the hero and the cover switch without a crossfade, the tonearm moves at once, and the record stands still.
- `show_lyrics`: the lyrics on now playing, as the lyrics button sets them.
- `open_now_playing_on_play` and `now_playing_when_idle` (both default true): the "Open now playing when music starts" and "Show now playing after a minute" rows in Settings.
- `own_player`: the id of a speaker to treat as this device (`--es own_player dev-kitchen`; an empty value clears it). The dev server has no Sendspin, so this is the only way to see this device's own part of the audio path (the Output stage, with the emulator's real output, and its changes) against it. For the dev server only: against a real server this device names itself when its speaker connects.
- `dev_servers` (default false, emulator only): `--ez dev_servers true` makes Connect and Settings find dev servers instead of looking at the network. `10.0.2.2` is the host computer only inside the emulator; on a real device it is an ordinary private address on its network, which the switch would ask for `/info`, so never turn it on anywhere but the emulator. Every other scan announces three addresses, `http://10.0.2.2:8095`, `:8098` and `:8099`, with the ids `casaamp-dev-0000000000000001`, `…02` and `…03` (the second with a long name, the third with a name that pretends to be an address); the scans between announce nothing, to see the list empty while a row has focus. Only the copies that run and answer with that id are listed: start them with `CASAAMP_DEV_PORT=8098 CASAAMP_DEV_SERVER_ID=casaamp-dev-0000000000000002 ./gradlew :core:devServer` and the same for 8099 and `…03`. It applies to screens opened after it: on Connect, press Back to leave the app and start it again without stopping it. `--ez dev_servers false` brings back the real network scan.
- `match_output` (default true, the same as the "Match this device's audio output" row in Settings): this TV asks the server for what its audio output really plays. On an output of 48 kHz and 16 bits, that is PCM at 48 kHz and 16 bits only, so the server makes the one resample and the 16-bit dither. On another 16-bit output it asks for FLAC at 16 bits. `--ez match_output false` brings back FLAC at 24 bits (16 below Android 12) at 44.1 and 48 kHz whatever the output. A change reconnects this TV's speaker, which restarts a stream that is playing.

Any extra may be left out. The change applies at once and is saved like a setting.

### Sign in from another device

The Connect screen's code opens a page the app serves on the emulator's own network address (`10.0.2.15`, on a port the system picks), which this computer cannot reach directly, and which `adb forward` cannot reach either (it connects to the emulator's loopback, where the page does not listen). Forward it through the emulator instead, with a free port of this computer:

```sh
adb -s emulator-5554 reverse tcp:8095 tcp:8095           # the app reaches the dev server at http://127.0.0.1:8095
adb -s emulator-5554 emu redir add tcp:18731:<page port>  # this computer reaches the page at http://127.0.0.1:18731/<code>
adb -s emulator-5554 emu redir del tcp:18731
adb -s emulator-5554 reverse --remove tcp:8095
```

Enter `http://127.0.0.1:8095` on Connect (with `--ez dev_servers true` so the real network is not scanned), read the page's port and code under the QR code, and open `http://127.0.0.1:18731/<code>` in a browser on this computer: it signs in to the dev server at the same `127.0.0.1:8095` the app uses. Both forwards listen on this computer's loopback only. Each new code has a new port, so the `redir` is set again for it.

### Graphics floor

A third receiver, under the same protection, opens a screen that measures what the graphics chip costs for almost nothing. It draws a frame at every vsync, each with a one-pixel mark moved, over one opaque color (`color`) or over the app's backdrop alone, with no artwork (`backdrop`), and closes itself after the given seconds. It sends nothing to any server and plays nothing:

```sh
adb shell am broadcast -n com.skullpluggery.casaamp.dev/com.skullpluggery.casaamp.debug.FloorReceiver --es mode color --ei seconds 10
```

Reset the app's frame statistics a second after it opens (`adb shell dumpsys gfxinfo com.skullpluggery.casaamp.dev reset`) and read them before it closes: the frame and GPU percentiles are the floor every screen pays on top of its own drawing.

### Audio output probe

A second debug receiver (also in the perf build), under the same `DUMP` protection, shows which audio outputs the box lets an app reach. It writes to logcat under the tag `CasaAmp.AudioProbe`:

```sh
adb logcat -s CasaAmp.AudioProbe
adb shell am broadcast -n com.skullpluggery.casaamp.dev/com.skullpluggery.casaamp.debug.AudioOutputProbeReceiver --es mode report
adb shell am broadcast -n com.skullpluggery.casaamp.dev/com.skullpluggery.casaamp.debug.AudioOutputProbeReceiver --es mode play
adb shell am broadcast -n com.skullpluggery.casaamp.dev/com.skullpluggery.casaamp.debug.AudioOutputProbeReceiver --es mode play --ei only 5
```

- `report` logs the output devices with their formats, the direct profiles and mixer attributes, and a support matrix (direct and offloaded playback for PCM 16, 24, 32 bit and float at 44.1 to 192 kHz in stereo, 5.1 and 7.1). It takes a second or two.
- `play` opens ten test tracks in turn (plain stereo, offloaded, 5.1 and 7.1, tunneled, 24 bit), logs `PLAY <n> <label>` with what each track really got, and plays each for 4 seconds with a 1 second gap. It writes digital silence only, never a tone, so nothing is heard. A full run takes about a minute and ends with `PLAY done`. `--ei only <n>` runs one track. While it plays, `adb shell dumpsys media.audio_flinger` shows whether the track went to a mixer or a direct output thread and at which sample rate.

Stop the app's own playback first, and keep the app open while `play` runs, so Android does not stop its process in the middle of a run.

## The perf build and frame timing

`./gradlew :android-app:assemblePerf` builds the release build (R8, shrunk resources, the libraries' baseline profiles) signed with the debug key, with the app's logs and the debug switches above. Like the debug build it is "CasaAmp Dev" (`com.skullpluggery.casaamp.dev`): it installs over a debug copy and keeps its sign-in, and beside a release copy, which it does not touch. `assembleRelease` stays unsigned; sign it with the debug key from the command line to install it.

`scripts/tv-frames.sh` measures CasaAmp Dev only, and has two modes. `watch <adb serial> <seconds> <label>` sends nothing: it resets the app's frame statistics, waits while a person uses the app, then prints the frames, the janky frames (deadline missed) and the frame time percentiles; it is the only mode for a real TV (step 28 of `docs/real-tv-checklist.md`). `route <emulator serial>` drives a fixed D-pad route through Home, an album, the top bar, now playing, its controls, the queue panel and Library on the emulator only, signed in to this dev server: it presses OK on an album card, the top bar's compact player, Library and Home, and the queue button, and Back to jump to a page's top, to close the panel and to leave pages, and it checks the screen with `uiautomator dump` before each OK and Back, stopping on any surprise. It refuses any serial that is not `emulator-…`. Before either, install `android-app/build/outputs/apk/perf/android-app-perf.apk` and compile it as Android does after its idle maintenance (`adb shell cmd package compile -m speed-profile -f com.skullpluggery.casaamp.dev`); a sideloaded app otherwise runs interpreted. The emulator's times say nothing about a TV's; compare frame counts there.
