# Music Assistant WebSocket API recon (server 2.10.16, schema 65)

Refs read (all from source, nothing executed):
- `music-assistant/server` tag `2.10.16` = commit `6a730449f3b740f506fd8577c326f92f4dddcf1c` (exact tag exists). `API_SCHEMA_VERSION = 65`, `MIN_SCHEMA_VERSION = 28`.
- `music-assistant/models` tag `1.1.205` (pinned by server `pyproject.toml`: `music-assistant-models==1.1.205`) = `99df2a56...`.
- `music-assistant/mobile-app` default-branch HEAD `21a09006...` (NEWER than 2.10.16; it already references 2.11). Used only for corroboration (sendspin wire dialect, paging comments).

Conventions: `?` after type = nullable/optional-with-default. JSON key names are the Python field names. Unknown args sent by a client are ignored (non-strict `parse_arguments`); missing required args error.

---------------------------------------------------------------------------
## 0. Transport, handshake, auth

| Item | Fact |
|---|---|
| WS endpoint | `GET /ws` on the main web server (default port 8095). Server pings (`heartbeat=25`). |
| HTTP info | `GET /info` -> same JSON as ServerInfoMessage, unauthenticated, CORS `*`. |
| JSON-RPC | `POST /api` also exists (same command names). `GET /api-docs/commands.json` lists every command with args (use it to verify against a live server). |
| On connect | Server immediately sends a `ServerInfoMessage` (no request). If the server has no users yet (onboarding) it sends `{message_id:"connection", error_code:503, details:"Setup required"}` and closes. |
| Client msg | `{"message_id": "<str>", "command": "<cmd>", "args": {...}}` (`args` optional/null). |
| Success reply | `{"message_id", "result": <any>, "partial": false}` |
| Error reply | `{"message_id", "error_code": int, "details": str|null}` (+ `translation_key/args/owner` only when no locale resolver is active). Classification in `parse_message`: has `event` -> event; has `error_code` -> error; has `result` -> success; has `sdk_version` -> server info. |
| Event | `{"event": "<EventType>", "object_id": str|null, "data": any}` |

### ServerInfoMessage (`music_assistant_models/api.py`)
| field | type | note |
|---|---|---|
| server_id | str | |
| server_version | str | e.g. "2.10.16" |
| schema_version | int | 65 |
| min_supported_schema_version | int | 28 |
| base_url | str? | deprecated alias, mirrored with internal_url both ways |
| homeassistant_addon | bool | |
| onboard_done | bool | |
| name | str? | schema 29 |
| status | CoreState | `starting`/`running`/`stopping`/`stopped` |
| internal_url | str? | schema 32 |
| external_url | str? | schema 32 |
| has_remote_access | bool | schema 32 |

### Auth flow (required before any command except those marked `authenticated=False`)
| Command | Args | Reply |
|---|---|---|
| `auth/login` (no auth needed) | `username: str?`, `password: str?`, `provider_id: str = "builtin"`, `device_name: str?`, plus provider-specific extras | success: `{"success": true, "access_token": str, "user": {"user_id","username","display_name","role"}}`; failure: `{"success": false, "error": str}` (NOT an error_code reply). Token is short-lived: 30-day SLIDING expiry (renews on use), JWT absolute max applies (`TOKEN_ABSOLUTE_MAX_EXPIRATION`, value UNCONFIRMED). **Login does NOT authenticate the socket.** |
| `auth` (special-cased in websocket_client, not an `@api_command`) | `token: str` (also accepts `access_token`), `locale: str?` | `{"authenticated": true, "user": User}`. Errors: missing token -> code 20 (AuthenticationRequired); bad token -> code 23 (InvalidToken). Events only start flowing after a successful `auth`. |
| `auth/logout` | none | `null`; revokes the current token and disconnects sockets using it. |
| `auth/me` | none | `User` |
| `auth/token/create` | `name: str`, `user_id: str?` | `str` long-lived token (1 year, no auto-renew). Use this for a persistent client token. |
| `auth/providers` (no auth) | none | `list[dict]` |
| `translations/set_locale` | `locale: str` | `{"locale": str}` (special-cased) |

`User`: `user_id: str, username: str, role: str, enabled: bool=true, created_at: datetime(iso), display_name: str?, avatar_url: str?, preferences: dict, provider_filter: list[str], player_filter: list[str]`.

### Liveness / no-op commands
| Command | Auth | Returns |
|---|---|---|
| `time` | **no** (`authenticated=False`) | `float` server UTC epoch seconds. Cheapest ping; also needed to correct clock skew for `elapsed_time_last_updated`. |
| `info` | yes (default) | `ServerInfoMessage` |
| `GET /info` | no | ServerInfoMessage JSON |

### Error codes (`errors.py`)
1 ProviderUnavailable, 2 MediaNotFound, 3 InvalidData, 4 AlreadyRegistered, 5 SetupFailed, 6 LoginFailed, 7 AudioError, 8 QueueEmpty, 9 UnsupportedFeature, 10 PlayerUnavailable, 11 PlayerCommandFailed, 12 InvalidCommand, 13 UnplayableMedia, 14 InvalidProviderURI, 15 InvalidProviderID, 16 RetriesExhausted, 17 ResourceTemporarilyUnavailable, 18 ProviderPermissionDenied, 19 ActionUnavailable, 20 AuthenticationRequired, 21 AuthenticationFailed, 22 InsufficientPermissions, 23 InvalidToken, 24 ResourceBusy, 25 RateLimited, 26 UnsupportedSystem, 27 UserNotFound. Unknown-exception fallback: `error_code` 999 (or exception's own code). Bad command name -> code 12 (`InvalidCommand`), details `Invalid command: <cmd>`.

---------------------------------------------------------------------------
## 1. Commands

Scopes omitted (guest/user roles cover all below except config/admin ones). `queue_id` == `player_id` of the owning player (queues are 1:1 with non-protocol players).

### 1.1 Players (`controllers/players/controller.py`)
| Command | Args (name: type = default) | Returns |
|---|---|---|
| `players/all` | `return_unavailable: bool = true`, `return_disabled: bool = false`, `provider_filter: str? = null`, `return_protocol_players: bool = false` | `list[Player]` (server calls it `PlayerState`; same dataclass as models `Player`). Protocol-type players are hidden unless `return_protocol_players=true`. Also filtered by the user's `player_filter`. |
| `players/get` | `player_id: str`, `raise_unavailable: bool = false` | `Player?` |
| `players/get_by_name` | `name: str` | `Player?` |
| `players/cmd/play` | `player_id` | null. Ignored if already playing. If not paused and MA queue active -> redirects to `player_queues/resume`. |
| `players/cmd/pause` | `player_id` | null. Redirects to `player_queues/pause` when a queue is active. |
| `players/cmd/play_pause` | `player_id` | null. Toggle: `playback_state==playing` -> pause else play. |
| `players/cmd/stop` | `player_id` | null. Redirects to queue stop when queue active. |
| `players/cmd/resume` | `player_id`, `source: str?`, `media: PlayerMedia?` | null |
| `players/cmd/next` / `previous` | `player_id` | null |
| `players/cmd/seek` | `player_id`, `position: int` (seconds) | null |
| `players/cmd/shuffle` | `player_id`, `shuffle_enabled: bool`, `source_id: str?` | null |
| `players/cmd/repeat` | `player_id`, `repeat_mode: RepeatMode`, `source_id: str?` | null |
| `players/cmd/power` | `player_id`, `powered: bool` | null |
| `players/cmd/volume_set` | `player_id`, `volume_level: int` (clamped 0..100) | null. For a GROUP-type player redirects to group volume. |
| `players/cmd/volume_up` / `volume_down` | `player_id` | null (step size server-chosen; group players redirect to `group_volume_up/down`) |
| `players/cmd/volume_mute` | `player_id`, `muted: bool` | null (group player redirects to `group_volume_mute`) |
| `players/cmd/group_volume` | `player_id` (group player or sync leader), `volume_level: int` | null. Interpolates children preserving balance; falls back to `volume_set` if not a group. |
| `players/cmd/group_volume_up` / `group_volume_down` | `player_id` | null |
| `players/cmd/group_volume_mute` | `player_id`, `muted: bool` | null (EXISTS). Group/sync leader mutes all members; sync child redirects to leader. |
| `players/cmd/set_members` | `target_player: str`, `player_ids_to_add: list[str]? = null`, `player_ids_to_remove: list[str]? = null` | null. Target must have `PlayerFeature.set_members` else code 9. Redirects to the active group player if target is a member of one. Canonical grouping command. |
| `players/cmd/group` | `player_id`, `target_player` | null. = `set_members(target_player, add=[player_id])` |
| `players/cmd/group_many` | `target_player`, `child_player_ids: list[str]` | null. Deprecated alias of set_members add. |
| `players/cmd/ungroup` | `player_id` | null. Silently ignored if not grouped. |
| `players/cmd/ungroup_many` | `player_ids: list[str]` | null |
| `players/cmd/select_source` | `player_id`, `source: str?` | null |
| `players/cmd/select_sound_mode` | `player_id`, `sound_mode: str` | null |
| `players/cmd/set_option` | `player_id`, `option_key: str`, `option_value: bool\|float\|int\|str` | null |
| `players/cmd/play_announcement` | `player_id`, `url?`, `pre_announce: bool?`, `volume_level: int?`, `pre_announce_url?`, `message?`, `tts_engine?`, `language?` | null (answers after announcement finished) |
| `players/sleep_timer/get` / `set` / `clear` | `player_id` (+ `seconds: int` for set) | `float?` expiry epoch / `float` / null |
| `players/add_currently_playing_to_favorites` | `player_id` | null |

**Play/pause recommendation:** use `player_queues/play_pause` (or `play`/`pause`) with `queue_id = <player_id>` when `Player.active_source == queue_id` (MA is the source) or null; use `players/cmd/*` for everything else (external/native sources, protocol players). Player-level `play`/`pause`/`stop` already redirect to the active queue, so `players/cmd/play_pause` is the safe single call for a generic UI. For a grouped/synced child, the active queue is the LEADER's queue: `player_queues/get_active_queue(player_id)` resolves it (follows `synced_to`, then `active_group`, then `active_source`).
Player-level `next`/`previous`/`seek` check `supported_features` (`next_previous`, `seek`); `pause` feature absent means pause is mapped to stop.

### 1.2 Queues (`controllers/player_queues/controller.py`)
| Command | Args | Returns |
|---|---|---|
| `player_queues/all` | none | `list[PlayerQueue]` (JSON array) |
| `player_queues/get` | `queue_id` | `PlayerQueue?` |
| `player_queues/items` | `queue_id: str`, `limit: int = 500`, `offset: int = 0` | `list[QueueItem]` plain list (slice of queue items; NO total, NO clamp; total is `PlayerQueue.items`). Unknown queue -> `[]`. |
| `player_queues/get_active_queue` | `player_id` | `PlayerQueue?` |
| `player_queues/play_media` | `queue_id: str`, `media: MediaItem-dict \| ItemMapping-dict \| str(uri) \| list of those`, `option: QueueOption? = null`, `radio_mode: bool = false` (deprecated), `start_item: PlayableMediaItem-dict \| str(item_id/uri)? = null`, `sort_by: str? = null`, `start_from_beginning: bool = false`, `shuffle: bool? = null` | null |
| `player_queues/play` | `queue_id` | null (server must have queue; else code 10) |
| `player_queues/pause` | `queue_id` | null |
| `player_queues/play_pause` | `queue_id` | null |
| `player_queues/resume` | `queue_id`, `fade_in: bool?` | null |
| `player_queues/stop` | `queue_id` | null |
| `player_queues/next` / `previous` | `queue_id` | null |
| `player_queues/seek` | `queue_id`, `position: int = 10` (ABSOLUTE seconds). Error code 12 if queue inactive, no item, item has no duration, or position > duration. | null |
| `player_queues/skip` | `queue_id`, `seconds: int = 10` (RELATIVE; negative = back; computes `elapsed_time + seconds` then seek) | null |
| `player_queues/play_index` | `queue_id`, `index: int \| str(queue_item_id)`, `seek_position: int = 0`, `fade_in: bool = false` | null |
| `player_queues/shuffle` | `queue_id`, `shuffle_enabled: bool` | null |
| `player_queues/repeat` | `queue_id`, `repeat_mode: RepeatMode` | null |
| `player_queues/autoplay` | `queue_id`, `autoplay_enabled: bool` | null (new name) |
| `player_queues/dont_stop_the_music` | `queue_id`, `dont_stop_the_music_enabled: bool` | null (old name, still registered) |
| `player_queues/crossfade` | `queue_id`, `crossfade_enabled: bool` | null |
| `player_queues/overlay` | `queue_id`, `enabled: bool?`, `source: str?`, `volume: int?` | null |
| `player_queues/set_playback_speed` | `queue_id`, `speed: float`, `queue_item_id: str?` | null |
| `player_queues/move_item` | `queue_id`, `queue_item_id: str`, `pos_shift: int = 1` | null. `pos_shift>0` = down by N, `<0` = up by N, `0` = move to front of upcoming ("play next"). Items already played/buffered raise IndexError. **There is no `move_item_up`/`down`/`next`.** |
| `player_queues/move_item_end` | `queue_id`, `queue_item_id` | null |
| `player_queues/delete_item` | `queue_id`, `item_id_or_index: int \| str` | null (items already buffered are silently ignored) |
| `player_queues/clear` | `queue_id`, `skip_stop: bool = false` | null (also resets shuffle) |
| `player_queues/transfer` | `source_queue_id`, `target_queue_id`, `auto_play: bool? = null` (null => true iff source was playing) | null |
| `player_queues/save_as_playlist` | `queue_id`, `name` | `BackgroundTask` |

`QueueOption` values (see section 3): `play` (insert at current pos + start), `replace` (replace all, play from 0), `next` (after current/buffered), `replace_next` (replace items after current), `add` (append; not at end if shuffle on). **When `option` is null the server uses the per-media-type config default** (`default_enqueue_option_<media_type>`; radio + audio_source share one key), so always pass `option` explicitly for deterministic behavior. Unknown strings deserialize to `unknown`.

Accepted `media` forms: URI string `"<provider_instance_or_domain>://<media_type>/<item_id>"` (e.g. `library://track/12`, `spotify--abcd://album/xyz`), a full MediaItem JSON object, an ItemMapping JSON object (server resolves via its `uri`), or a list mixing any of these. Plain http(s) URLs are accepted via the `builtin` provider (UNCONFIRMED exact form; `music/item` special-cases `builtin` + `media_type unknown/track/radio`). A URI naming a live AudioSource is forwarded to `select_source` instead of being enqueued.

### 1.3 Music / library (`controllers/music/controller.py`, `controllers/music/media/*.py`)
Per-type commands are registered as `music/{artists,albums,tracks,playlists,radios,audiobooks,podcasts,genres}/<cmd>` (note plural "radios"). `get_<type>` names are **backward-compat aliases (still work, hidden from docs)** of the generic `get`.

| Command | Args | Returns |
|---|---|---|
| `music/recommendations` | none | `list[RecommendationFolder]` **descriptors with EMPTY `items`** (rows only; interleaved across library + providers). |
| `music/recommendations/items` | `provider: str` (row's `provider` field, library rows use `"recommendations"`), `item_id: str` (row's `item_id`), `providers: list[str]? = null` (only honored when row has `supports_provider_filter`) | `list[MediaItem \| ItemMapping \| BrowseFolder]` (rows' items). Failures/timeouts yield `[]`, not an error. |
| `music/recently_played_items` | `limit: int = 10`, `media_types: list[MediaType]? = null`, `userid: str?`, `queue_id: str?`, `fully_played_only: bool = true`, `user_initiated_only: bool = false`, `played_after_timestamp: int?`, `providers: list[str]?`, `always_include_media_types: list[MediaType]?` | `list[ItemMapping]` (NOT full items). **`fully_played_only` defaults true.** |
| `music/in_progress_items` | `limit: int = 10`, `all_users: bool = false`, `providers: list[str]? ` | `list[ItemMapping]` (audiobooks + podcast episodes only) |
| `music/recently_added_tracks` | `limit: int = 10` | `list[Track]` |
| `music/search` | `search_query: str`, `media_types: list[MediaType] = MediaType.ALL (artist, album, track, playlist, radio, audiobook, podcast, genre)`, `limit: int = 25` (per type), `library_only: bool = false` (deprecated), `providers: list[str]? = null` (instance id/domain; `"library"` = library only) | `SearchResults`. Empty/blank query returns empty SearchResults. Cached server-side. |
| `music/browse` | `path: str? = null` (null/`"root"` = root), `player_id: str? = null` | `list[MediaItem \| ItemMapping \| BrowseFolder]`; use a returned `BrowseFolder.path` as the next `path`. Root folders have `path = "<instance_id>://"`. |
| `music/item` | `media_type: MediaType`, `item_id: str`, `provider_instance_id_or_domain: str`, `allow_update_metadata: bool = true` | `MediaItem \| BrowseFolder` (full) |
| `music/item_by_uri` | `uri: str`, `allow_update_metadata: bool = false` | `MediaItem \| BrowseFolder` |
| `music/get_library_item` | `media_type`, `item_id`, `provider_instance_id_or_domain` | `MediaItem?` |
| `music/{type}s/library_items` | see table below | `list[<Type>]` plain list; **summary items by default** |
| `music/{type}s/count` | `favorite_only: bool = false` | `int` |
| `music/{type}s/get` (alias `get_{type}`: `get_album`, `get_artist`, `get_track`, `get_playlist`, `get_radio`, ...) | `item_id: str`, `provider_instance_id_or_domain: str`, `allow_update_metadata: bool = true` | full `<Type>`; prefers library item, falls back to provider |
| `music/albums/album_tracks` | `item_id`, `provider_instance_id_or_domain`, `in_library_only: bool = false` | `list[Track]` (one message, no paging; library results sorted by disc, track) |
| `music/albums/album_versions` | `item_id`, `provider_instance_id_or_domain` | `list[Album]` |
| `music/artists/artist_albums` | `item_id`, `provider_instance_id_or_domain`, `provider_filter: str? = null` | `list[Album]` |
| `music/artists/artist_tracks` | `item_id`, `provider_instance_id_or_domain`, `provider_filter: str? = null` | `list[Track]` |
| `music/artists/top_tracks` / `top_albums` / `similar_artists` | (item_id, provider_instance_id_or_domain, ...) UNCONFIRMED extra args | `list[Track]` / `list[Album]` / `list[Artist]` |
| `music/playlists/playlist_tracks` | `item_id`, `provider_instance_id_or_domain`, `force_refresh: bool = false`, `allow_dynamic_tracks: bool = false` | async generator -> **chunked via `partial`** (section 6). Items carry `position`. No limit/offset args. |
| `music/playlists/{create_playlist, add_playlist_tracks, remove_playlist_tracks, export_playlist, import_playlist}` | not extracted | write ops |
| `music/tracks/{track_versions, track_albums, preview, similar_tracks}`; `music/radios/{radio_versions, radio_tracks}` | not extracted | |
| `music/favorites/add_item` | `item: str(uri) \| MediaItem \| ItemMapping` | null |
| `music/favorites/remove_item` | `media_type: MediaType`, `library_item_id: str\|int` | null |
| `music/library/add_item` | `item`, `overwrite_existing: bool=false` | `MediaItem` |
| `music/library/remove_item` | `media_type`, `library_item_id`, `recursive: bool = true` | null |
| `music/mark_played` / `mark_unplayed` | see source `music/controller.py:1546/1730` | null |

#### `library_items` args (all types share the base; extras per type)
Base (tracks, playlists, radios, albums, artists, audiobooks, podcasts, genres): `favorite: bool? = null`, `search: str? = null`, `limit: int = 500`, `offset: int = 0`, `order_by: str = "sort_name"`, `provider: str | list[str]? = null` (provider instance id filter), `genre: int | list[int]? = null`, `played_only: bool = false`, keyword-only `summary: bool = true`, `reachable_via: list[str]? = null`; base also `collapse_collections: bool = false` (return type then `list[Item | MediaCollection]`). Extra kwargs ignored.
- `albums`: + `album_types: list[AlbumType]? = null`
- `artists`: + `album_artists_only: bool = false`, `artist_type: ArtistType? = null` (`singer|author|narrator|unknown`)
- `tracks`: + `explicit: bool? = null`
- `playlists`, `radios`: base only.
- No server-side `limit` clamp found in `library_items`/`items` (UNCONFIRMED beyond reading `base.py`); mobile client uses page size 500 and stops at first short page.

`order_by` valid keys (`SORT_KEYS` in `media/base.py`; **unknown key silently = no ORDER BY**):
`name`, `name_desc`, `duration`, `duration_desc`, `sort_name`, `sort_name_desc`, `timestamp_added`, `timestamp_added_desc`, `timestamp_modified`, `timestamp_modified_desc`, `last_played`, `last_played_desc`, `play_count`, `play_count_desc`, `year`, `year_desc`, `position`, `position_desc`, `album_artist_name` (albums), `album_artist_name_desc`, `track_artist_name` (tracks), `track_artist_name_desc`, `random`, `random_play_count`. Not every key applies to every table (e.g. `year` only albums/tracks; `duration` not on artists) -> SQL error if the column is missing; UNCONFIRMED per-table validity.
Search note: for `albums`/`tracks`, a `search` containing `" - "` is split into "artist - title".

### 1.4 Lyrics / metadata
| Command | Args | Returns |
|---|---|---|
| `metadata/get_track_lyrics` | `track: Track` (**the whole Track JSON object**, not an id/uri) | `[lyrics: str\|null, lrc_lyrics: str\|null]` (JSON array of 2, from a Python tuple). `lyrics` = plain text; `lrc_lyrics` = LRC (`[mm:ss.xx] line`). Server normalizes: LRC text found in the plain tag is promoted into `lrc_lyrics`. If `track.metadata.lyrics` is already set it returns the track's own values without lookup. |
| `metadata/update_metadata` | `item: str(uri) \| MediaItem`, `force_refresh: bool = false` | `MediaItem` |
| `metadata/get_image_palette` | `image_id: str` (a `proxy_id`) | `MediaItemPalette?` (tuples of `[r,g,b]`) |

Lyrics are also in `Track.metadata.lyrics` / `.lrc_lyrics` on full tracks (`music/tracks/get`); summary items omit them.

### 1.5 Providers (`mass.py`)
| Command | Args | Returns |
|---|---|---|
| `providers` | `provider_type: ProviderType? = null` (`music`, `player`, `metadata`, `plugin`, ...) | `list[ProviderInstance]`: every loaded provider instance, as `Provider.to_dict()` (`models/provider.py`): `type: str`, `domain: str`, `name: str` (the user's custom name, else the manifest name, with ` [n]` appended when a domain has several instances), `instance_id: str`, `supported_features: list[str]`, `available: bool`, `is_streaming_provider: bool?` (music providers only; null for others), `lookup_key: str` (== `instance_id`, kept for older clients). Scope `PROVIDERS_READ`. For a user without the admin scope, music providers outside the user's `provider_filter` are left out; other types are always listed. |

| `providers/manifests` | none | `list[ProviderManifest]` (models `provider.py`): one per known provider domain (loaded or not), with `type`, `domain`, `name`, `description`, `codeowners`, `stage`, `builtin`, `multi_instance`, ..., `icon: str?` (a Material Design Icons name such as `"mdi-music"`, for clients that bundle that icon font) and `icon_images: list[ProviderIconVariant]`: which image files the provider folder holds, out of `default`, `dark`, `monochrome`. Scope `PROVIDERS_READ`. |
| `providers/manifests/get` | `instance_id_or_domain: str` | `ProviderManifest` (error when unknown) |
| `providers/icon` | `provider: str` (domain or instance id), `variant: ProviderIconVariant = "default"` | `str?`: the image as a **data URI**, `data:image/svg+xml;base64,...` or `data:image/png;base64,...`; `null` when the provider has no file for that variant (no fallback to another variant). Scope `PROVIDERS_READ`. |

**Provider icons.** The `providers` reply (`Provider.to_dict()`) carries no icon field; the manifest does. At start the server scans each provider's folder (`helpers/images.py` `detect_provider_icons`) for `icon.svg`/`icon.png` (`default`), `icon_dark.svg`/`.png` (`dark`, meant for a dark background) and `icon_monochrome.svg`/`.png` (`monochrome`, one flat shape on a transparent ground), preferring svg when both exist, keeps the bytes in memory (`mass._provider_icons`) and writes the variants it found into `manifest.icon_images` (`mass.py` ~L1210 for core controllers, ~L1471 for providers). `load_provider_icon` strips newlines from an svg and sends it as `image/svg+xml`; png as `image/png`. In 2.10.16 there is **no HTTP route** for provider icons (the webserver serves `/imageproxy/` for item artwork only): a client fetches one only over the authenticated WebSocket with `providers/icon`. Most of the server's own providers ship svg; a few ship png (`sonos_s1`); some ship none (`openai_tts`). The official mobile app (commit 21a0900, `ProviderViewModel.getProviderIcon`) asks `providers/icon` per domain with `variant: "dark"`, falls back to the default variant, caches the answer per domain, decodes the data URI and draws svg with Coil's svg decoder on a grey circle. CasaAmp reads `providers/manifests` with `providers` (once per connection) and asks only for a variant the manifest lists.

`is_streaming_provider` feeds the server's `non_streaming_providers` (`mass.py` ~L1526: every instance that is not a streaming music provider), which `ProviderMapping.priority` uses to rank such a mapping one point higher (after the +2 of the `filesystem_*` domains and the +1 of `in_library`). A filtered user does not see some music instances, so a client's copy of that set can miss them.

---------------------------------------------------------------------------
## 2. Models (models 1.1.205)

### Player (`music_assistant_models/player.py`; serialized with extra legacy aliases)
| field | JSON type | null? | notes |
|---|---|---|---|
| player_id | str | no | |
| provider | str | no | provider INSTANCE id |
| type | PlayerType | no | |
| name | str | no | alias `display_name` also sent |
| available | bool | no | |
| device_info | DeviceInfo | no | `{model: str, manufacturer: str, software_version: str?, model_id: str?, manufacturer_id: str?, identifiers: {IdentifierType: str}, mac_address: str?, ip_address: str?}` (last two are legacy aliases) |
| supported_features | list[PlayerFeature] | no (set -> array) | |
| playback_state | PlaybackState | no | alias **`state`** also sent (same value) |
| elapsed_time | float | yes | seconds |
| elapsed_time_last_updated | float | yes | UTC epoch; position now = `elapsed_time + (now - last_updated)` only while `playing` |
| powered | bool | yes | server forces `true` when `powered==null` and `power_control=="none"` |
| volume_level | int | yes | 0..100; null = no volume control |
| volume_muted | bool | yes | |
| group_members | list[str] | no | alias **`group_childs`** also sent. For a sync leader includes its own id first. |
| static_group_members | list[str] | no | cannot be ungrouped |
| can_group_with | list[str] | no | player_ids OR provider instance ids |
| synced_to | str | yes | leader's player_id |
| active_sound_mode | str | yes | |
| sound_mode_list | list[PlayerSoundMode] | no | `{id,name,passive,translation_key}` |
| options | list[PlayerOption] | no | |
| active_source | str | yes | queue id when MA is the source, else a native source id |
| source_list | list[PlayerSource] | no | `{id,name,passive,can_play_pause,can_seek,can_next_previous,can_shuffle,can_repeat,shuffle_enabled?,repeat_mode?,account_id?}` |
| active_group | str | yes | player_id of active group player |
| current_media | PlayerMedia | yes | |
| enabled | bool | no | |
| hide_in_ui | bool | no | user-configurable; legacy alias `hide_player_in_ui: list[str]` also sent (`["always"]` if hide_in_ui else `["when_unavailable","when_synced","when_group_active"]`) |
| private | bool | no | NEW: must not be offered to other clients as target (web/app clients, internal anchors) |
| expose_to_ha | bool | no | |
| icon | str | no | shared-icons id, default `"speaker"` |
| group_volume | int | **no on the wire** | **server rewrites `null` -> `0`** (compat hack); trust it only for GROUP/sync-leader |
| group_volume_muted | bool | yes | |
| extra_attributes | dict | no | alias `extra_data` also sent |
| power_control / volume_control / mute_control | str | no | `"none"` when absent |
| output_protocols | list[OutputProtocol] | no | `{output_protocol_id, name, protocol_domain, is_native, priority, available, derived_from?}` |
| active_output_protocol | str | yes | |
| needs_setup | bool | no | |
| setup_reason | str | yes | |
| has_setup_flow | bool | no | |
| sleep_timer_expires_at | float | yes | |
| active_source_audio | ActiveSourceAudioDetails | yes | shape UNCONFIRMED (see `audio_processing.py`) |

There is NO `group_childs`/`state`/`display_name`/`hide_player_in_ui` field in the dataclass any more; they are emitted by `__post_serialize__` only. Read the canonical names (`playback_state`, `group_members`, `name`, `hide_in_ui`).

### PlayerMedia
`uri: str`, `media_type: MediaType = "unknown"`, `title?`, `artist?`, `album?`, `album_artist?`, `image_url?: str`, `palette?: MediaItemPalette`, `duration?: int`, `stream_duration?: int`, `source_id?: str`, `queue_item_id?: str`, `custom_data?: dict`, `elapsed_time?: int`, `elapsed_time_last_updated?: float`. (`queue_session_id` is never serialized.)

### PlayerQueue
| field | type | note |
|---|---|---|
| queue_id | str | |
| active | bool | |
| display_name | str | |
| available | bool | |
| items | int | COUNT of items, not a list |
| shuffle_enabled | bool | |
| repeat_mode | RepeatMode | |
| crossfade_enabled | bool | |
| autoplay_enabled | bool | renamed from `dont_stop_the_music_enabled`, which is still emitted as a mirror |
| overlay_enabled / overlay_source (ItemMapping?) / overlay_volume (int=100) | | |
| smart_fades_active, smart_shuffle_active | bool | |
| current_index | int? | |
| index_in_buffer | int? | |
| ended | bool | finished-queue flag |
| elapsed_time | float | seconds |
| elapsed_time_last_updated | float | UTC epoch |
| playback_speed | float | default 1.0 |
| state | PlaybackState | queue uses key `state` (player uses `playback_state`) |
| current_item / next_item | QueueItem? | |
| sources | list[ItemMapping] | |
| flow_mode | bool | |
| resume_pos | int | |
| is_dynamic | bool | |
| extra_attributes | dict | |
| radio_source | list | deprecated, always `[]` |
| dont_stop_the_music_enabled | bool | deprecated mirror of autoplay_enabled |

Corrected position: if `state=="playing"`: `elapsed_time + (now - elapsed_time_last_updated) * playback_speed`, else `elapsed_time`.

### QueueItem
`queue_id: str`, `queue_item_id: str`, `name: str`, `duration: int?` (seconds), `sort_index: int = 0`, `streamdetails: StreamDetails?`, `media_item: Track|Radio|Audiobook|PodcastEpisode|SoundEffect|AudioSource (dict, check media_type)?`, `image: MediaItemImage?`, `index: int = 0`, `available: bool = true`, `extra_attributes: dict`. `name` for tracks is `"Artist1/Artist2 - Title (version)"`. `media_item.artists`/`album` are slimmed to ItemMapping. `image` falls back track -> album -> podcast.

### StreamDetails (as sent)
`provider: str`, `item_id: str`, `audio_format: AudioFormat`, `media_type: MediaType = "track"`, `stream_type: StreamType = "custom"`, `duration: int?`, `size: int?`, `stream_metadata: StreamMetadata?` (`{title, artist?, album?, image_url?, duration?, description?, uri?, elapsed_time?, elapsed_time_last_updated?}`), `audio_processing: AudioProcessingChain?`, `loudness: float?`, `loudness_album: float?`, `prefer_album_loudness: bool`, `volume_normalization_mode?`, `volume_normalization_gain_correct: float?`, `target_loudness: float?`, plus computed `stream_title: str?` (legacy alias, `"Artist - Title"` for radio). `path`, `data`, etc. are never serialized. `streamdetails` is often null on queue items that have not been played yet.

### AudioFormat
`content_type: ContentType = "?"`, `codec_type: ContentType = "?"`, `sample_rate: int = 44100`, `bit_depth: int = 16`, `channels: int = 2`, `output_format_str: str`, `bit_rate: int` (**serialized as `0` when unknown**; kbps).

### MediaItemImage
`type: ImageType`, `path: str`, `provider: str`, `remotely_accessible: bool = false`, `proxy_id: str?` (injected by server on outbound serialization; 64-char lowercase hex sha256).

### ItemMapping (minimized item)
`item_id: str`, `provider: str`, `name: str`, `version: str = ""`, `sort_name: str`, `uri: str`, `external_ids: list[[ExternalID, str]]`, `is_playable: bool = true`, `media_type: MediaType`, `translation_key: str?`, `available: bool = true`, `image: MediaItemImage?`, `year: int?`.

### MediaItem base (all full items)
`item_id`, `provider` (instance id or `"library"`), `name`, `version = ""`, `sort_name`, `uri`, `external_ids`, `is_playable`, `media_type`, `provider_mappings: list[ProviderMapping]`, `metadata: MediaItemMetadata`, `favorite: bool = false`, `position: int?` (playlist/album position), `date_added: datetime(iso)?`. `image` and `available` are PROPERTIES on full items and are NOT serialized: get artwork from `metadata.images` (prefer `type=="thumb"`).

| Model | Extra fields |
|---|---|
| Artist | `artist_type: ArtistType = "singer"` |
| Album | `year: int?`, `artists: list[Artist\|ItemMapping]`, `album_type: AlbumType = "unknown"` |
| Track | `duration: int = 0` (seconds), `artists: list[Artist\|ItemMapping]`, `last_played: int = 0`, `album: Album\|ItemMapping?`, `disc_number: int = 0`, `track_number: int = 0`, `audio_metadata: {bpm?: float, musical_key?: str}?` (only on full `get`) |
| Playlist | `owner: str = ""`, `is_editable: bool = false`, `is_dynamic: bool = false`, `supported_mediatypes: list[MediaType] = ["track"]`, `translation_key?`, `translation_params?` |
| Radio | `duration: int` (server forces `0` when none), `is_dynamic: bool`, `translation_key?`, `translation_params?` |
| Audiobook / Podcast / PodcastEpisode / SoundEffect / Genre / AudioSource | present (not detailed here); `AudioSource` has `can_play_pause`, `can_seek`, `can_next_previous`, `can_shuffle`, `can_repeat`, `exclusive`, `allow_external_trigger`, `can_initiate`, `account_id?` |

**Summary variants:** `library_items` (default `summary=true`) returns slim `*Summary` dicts: same shape but None-valued fields are OMITTED (absent keys, not null), `provider_mappings` is `[]` according to the source (**but the recorded real replies show `library_items` rows carrying their provider mappings with `audio_format`; trust the recorded shapes**), `available` is a plain bool field, `metadata` keeps only thumbnail-ish fields, album/artists are ItemMapping. Decode with the regular classes but treat every optional key as possibly absent. Pass `summary=false` for hydrated items.

### MediaItemMetadata (fields a UI needs; all optional)
`description: str?`, `description_language: str?`, `review: str?`, `explicit: bool?`, `images: list[MediaItemImage]?` (sorted by preference), `genres: list[str]?`, `mood`, `style`, `copyright`, `label`, `performers: list[str]?`, `popularity: int?`, `release_date: datetime?`, `languages: list[str]?`, `lyrics: str?` (tracks), `lrc_lyrics: str?` (tracks), `preview: str?`, `chapters: list[{position,name,start,end?}]?`, `links: list[{type,url}]?`, `life_span?`, `artist_entity_type?`, `transcript?`, `transcript_cues?`, `has_transcript?`, `grouping?`, `collections?`, `last_refresh: int?`.

### ProviderMapping
`item_id: str`, `provider_domain: str`, `provider_instance: str`, `available: bool = true`, `in_library: bool?`, `is_unique: bool?`, `audio_format: AudioFormat`, `url: str?`, `details: str?`.

### RecommendationFolder (extends BrowseFolder)
`item_id: str`, `provider: str`, `name: str`, `uri: str`, `media_type: "folder"`, `path: str` (defaults `"<provider>://<item_id>"`), `image: MediaItemImage?`, `is_playable: false`, `icon: str?` (mdi name e.g. `mdi-album`), `items: list[MediaItem|ItemMapping|BrowseFolder]` (EMPTY in `music/recommendations`; fill via `music/recommendations/items`), `subtitle: str?`, `type: "default"|"timeline"`, `enabled_by_default: bool = true`, `supports_provider_filter: bool = false`, `translation_key?`, `translation_params?`. Library row item_ids: `in_progress`, `recently_played`, `recently_added_tracks`, `recently_added_albums`, `random_artists`, `random_albums`, `recent_favorite_tracks`, `favorite_playlists`, `favorite_radio`, `recent_artists`, `recent_tracks`, `forgotten_tracks`, `forgotten_albums`, `forgotten_artists`, `most_played_tracks`, `never_played_tracks`. Rows with `enabled_by_default=false` are meant to be hidden until the user opts in.

### BrowseFolder
`item_id`, `provider`, `name`, `uri`, `media_type="folder"`, `path: str`, `image: MediaItemImage?`, `is_playable=false`, `translation_key?`, `translation_params?`.

### SearchResults
`artists: list[Artist|ItemMapping]`, `albums`, `genres`, `tracks`, `playlists`, **`radio`** (singular key!), `audiobooks`, `podcasts`, `sound_effects`. All default `[]`. Items may be full items or ItemMapping (discriminate by presence of `provider_mappings`).

---------------------------------------------------------------------------
## 3. Enums (exact string values)

| Enum | Values |
|---|---|
| PlaybackState (alias `PlayerState`) | `idle`, `paused`, `playing`, `unknown` |
| PlayerType | `player`, `stereo_pair`, `group`, `protocol`, `display`, `visualizer`, `light`, `source`, `unknown` |
| PlayerFeature | `power`, `volume_set`, `volume_mute`, `pause`, `set_members`, `multi_device_dsp`, `seek`, `next_previous`, `play_announcement`, `enqueue`, `select_sound_mode`, `select_source`, `options`, `gapless_playback`, `gapless_different_samplerate`, `play_media`, `unknown` |
| RepeatMode | `off`, `one`, `all`, `unknown` |
| QueueOption | `play`, `replace`, `next`, `replace_next`, `add`, `unknown` |
| MediaType | `artist`, `album`, `track`, `playlist`, `radio`, `audiobook`, `podcast`, `podcast_episode`, `folder`, `collection`, `announcement`, `flow_stream`, `plugin_source`, `audio_source`, `sound_effect`, `genre`, `unknown` |
| ImageType | `thumb`, `landscape`, `fanart`, `logo`, `clearart`, `banner`, `cutout`, `back`, `discart`, `other` |
| AlbumType | `album`, `single`, `live`, `soundtrack`, `compilation`, `ep`, `unknown` |
| ArtistType | `singer`, `author`, `narrator`, `unknown` |
| ContentType | `ogg`, `wav`, `aiff`, `mpeg`, `m4a`, `mp4`, `mp4a`, `m4b`, `dsf`, `flac`, `mp3`, `wma`, `wmav2`, `wmapro`, `wavpack`, `tak`, `ape`, `mpc`, `aac`, `alac`, `opus`, `vorbis`, `ac3`, `eac3`, `dts`, `truehd`, `dtshd`, `dtsx`, `cook`, `ralf`, `mp2`, `mp1`, `dra`, `atrac3`, `s16le`, `s24le`, `s32le`, `f32le`, `f64le`, `s16be`, `s24be`, `s32be`, `pcm_bluray`, `pcm_dvd`, `adpcm_ima_qt`, `adpcm_ms`, `adpcm_swf`, `dsd_lsbf`, `dsd_msbf`, `dsd_lsbf_planar`, `dsd_msbf_planar`, `amr_nb`, `amr_wb`, `speex`, `alaw`, `mulaw`, `g722`, `g726`, `pcm`, `nut`, `?` (unknown is the literal `"?"`) |
| EventType | `player_added`, `player_updated`, `player_removed`, `player_config_updated`, `player_dsp_config_updated`, `player_options_updated`, `player_sleep_timer_updated`, `dsp_presets_updated`, `dsp_irs_updated`, `queue_added`, `queue_updated`, `queue_items_updated`, `queue_time_updated`, `media_item_played`, `media_item_added`, `media_item_updated`, `media_item_deleted`, `playlog_updated`, `providers_updated`, `provider_event`, `setup_flow_updated`, `sync_tasks_updated`, `tasks_updated`, `dashboard_show`, `dashboard_hide`, `dashboards_updated`, `dashboard_sessions_updated`, `music_sync_completed`, `auth_session`, `core_state_updated`, `application_shutdown` (`SHUTDOWN`), `unknown` |
| RecommendationFolderType | `default`, `timeline` |
| IdentifierType | `mac_address`, `serial_number`, `uuid`, `cast_uuid`, `airplay_id`, `ip_address`, `unknown` |
| StreamType | `http`, `encrypted_http`, `hls`, `icy`, `shoutcast`, `in_band`, `local_file`, `named_pipe`, `other_ffmpeg`, `custom`, `unknown` |
| HidePlayerOption (legacy) | `never`, `when_off`, `when_group_active`, `when_synced`, `when_unavailable`, `always` |

---------------------------------------------------------------------------
## 4. Events

All events: `{"event": ..., "object_id": ..., "data": ...}`. Subscription starts after successful `auth`. Users with a `player_filter` only receive player/queue events for permitted ids (plus their own sendspin player).

| Event | `object_id` | `data` |
|---|---|---|
| `player_added` | player_id | full `Player` object (same JSON as `players/get`) |
| `player_updated` | player_id | full `Player` object (whole state every time, not a diff). Not sent for `protocol`-type players. Also fired with `available=false` when a player goes offline. |
| `player_removed` | player_id | **null** (no data) |
| `queue_added` | queue_id (= player_id) | full `PlayerQueue` |
| `queue_updated` | queue_id | full `PlayerQueue` |
| `queue_items_updated` | queue_id | full `PlayerQueue` (NOT the items). Client must re-fetch `player_queues/items`. A `queue_updated` for the same queue is sent right after. |
| `queue_time_updated` | queue_id | `float` elapsed_time seconds. **Not a per-second tick**: emitted on seeks/jumps > 2 s and at (re)start; the tracker suppresses `queue_updated` when only `elapsed_time` changed. Interpolate locally from `elapsed_time` + `elapsed_time_last_updated` (+ `time` command for clock offset). |
| `media_item_added` | item `uri` | full MediaItem (library item) |
| `media_item_updated` | item `uri` | full MediaItem |
| `media_item_deleted` | item `uri` | full MediaItem (the removed one) |
| `media_item_played` | item `uri` | `MediaItemPlaybackProgressReport` (playback_progress_report.py; shape not extracted) |
| `player_options_updated` | player_id | options list |
| `player_sleep_timer_updated`, `player_config_updated` etc. | player_id | UNCONFIRMED (not traced) |

---------------------------------------------------------------------------
## 5. Images

Server source: `controllers/metadata/images.py::get_image_url`, `handle_imageproxy`; constants in `controllers/metadata/constants.py`.

**Canonical form (2.10.16): `GET {webserver_base}/imageproxy/{proxy_id}?size={size}&fmt={fmt}`**
- `proxy_id` = `MediaItemImage.proxy_id`, injected by the server into every serialized image (WS replies AND events). It is `sha256(f"{provider}/{path}")` hex (64 lowercase hex chars), deterministic (`create_thumb_hash`), so a client COULD compute it, but the server must have seen/persisted the pair (it registers it when serializing); rely on `proxy_id` from the payload.
- Handler quote: `image_id = request.path[len("/imageproxy/"):].rstrip("/").lower()`; rejects if `len(image_id) != 64` or non-hex -> 400 `Invalid image id`. Unknown id -> 404.
- `size` query: int, default `0`; allowed set `{0, 80, 160, 256, 512, 1024}` (0 = original, no resize); anything else -> 400 `Unsupported size ...`. Non-integer -> 400.
- `fmt` query: one of `jpg`, `jpeg`, `png`, `svg` (case-insensitive); invalid/missing falls back to the extension of the original path (`.svg`->svg, `.png`->png, else jpg). `jpeg` = flatten transparency onto white; `jpg`/`png` keep alpha as PNG. SVG ignores size.
- Square thumbnail output. Response headers: `Cache-Control: max-age=31536000`, `Access-Control-Allow-Origin: *`. No auth check found on this route (dynamic route; UNCONFIRMED beyond reading `register_dynamic_route`), so `<img>`/Coil can fetch without a token.
- Server's own URL builder (`get_image_url`): if `not remotely_accessible or prefer_proxy or size` -> proxy URL `.../imageproxy/{image_id}?size={size}&fmt={fmt}`; else returns `image.path` directly (a public https URL). Client rule of thumb: always use the proxy with `proxy_id` + wanted `size`; use `path` directly only if `remotely_accessible` and no resize needed.
- Legacy `/imageproxy?provider=...&path=...&size=...` form: **NOT handled in 2.10.16** (only `/imageproxy/*` with a 64-hex id is registered; no query-based branch exists). `path` and `provider` are therefore only inputs to the hash, never sent by a client.
- Base URL: use the URL you connected to (scheme/host/port of the WS), not `ServerInfoMessage.base_url` (may be an internal IP).

**`PlayerMedia.image_url`**: built server-side in `player_queues/controller.py` (`player_media_from_queue_item`): `get_image_url(queue_item.image, size=512, image_format="jpeg", prefer_stream_server=True)` => `http://<stream-server-ip>:<streams port, default 8097>/imageproxy/<id>?size=512&fmt=jpeg`; falls back to `MASS_LOGO_ONLINE` when the item has no image. It points at the STREAM server (for dumb players), so it may be unreachable/wrong host for a remote client. **Prefer building from `QueueItem.image.proxy_id` (queue current_item) against the connected web server.**
**`QueueItem.image`** is a plain `MediaItemImage?` (thumb; track falls back to album image, podcast episode to podcast). `QueueItem.media_item.metadata.images` holds the full list.
Summary/`ItemMapping` items carry a single `image` (thumb) field; full items expose images only in `metadata.images`.

---------------------------------------------------------------------------
## 6. Paging and partial results

- `limit` default 500 for `library_items` and `player_queues/items` (both `offset` based, plain list reply, no total/has_more). Stop when a page returns `< limit` items. No server clamp found.
- `music/search`: `limit` is per media type (default 25).
- `music/recently_played_items`, `in_progress_items`, `recently_added_tracks`: `limit` default 10, no offset.
- `album_tracks`, `artist_albums`, `artist_tracks`: one message, no paging (2.10; mobile client notes 2.11 adds `limit` to album_tracks/playlist_tracks and says 2.10 ignores it).
- `partial`: ONLY for commands whose handler is an async generator (confirmed: `music/playlists/playlist_tracks`; other generator-based commands possible, e.g. podcast episodes, UNCONFIRMED). `websocket_client._run_handler`: collects items; every time it has 500 it sends `{"message_id": X, "result": [500 items], "partial": true}` and resets; at the end it ALWAYS sends the final `{"message_id": X, "result": [remaining items (possibly empty)], "partial": false}`. Client must concatenate all results for the same `message_id` until `partial` is false/absent.
- Outbound queue cap `MAX_PENDING_MSG = 512` per connection; a client that does not read fast enough is disconnected.

---------------------------------------------------------------------------
## 7. Sendspin on the server side

- Route `GET /sendspin` on the main web server (same host/port as `/ws`; `ws://`/`wss://`). It is an authenticated proxy to the in-process Sendspin server at `ws://<ip>:8927/sendspin` (`SENDSPIN_SERVER_PORT = 8927`, internal; connect retries 5x with backoff during startup).
- Auth: FIRST client text frame (10 s timeout) must be JSON `{"type": "auth", "token": "<MA access token>", "client_id": "<sendspin client id>"}`; `client_id` optional but should equal the Sendspin client's own id (hello `client_id`): the server then whitelists that player for the user's `player_filter` (`set_sendspin_player_for_token`). Success reply: `{"type": "auth_ok"}` (text). Failures close with code 4001 and a reason (`Authentication timeout`, `Invalid JSON in auth message`, `First message must be auth`, `Token required in auth message`, `Invalid or expired token`, `Expected text message for auth`). Internal failure -> 1011. After `auth_ok` everything (text and binary) is relayed verbatim both ways. Ingress/HA requests skip the auth message.
- Protocol: server 2.10.16 ships `aiosendspin[server]==11.0.0` => Sendspin spec 1.0.0-rc2 (mobile-app wire `SPEC_1_0_RC2` for 2.10.14+). Schema >= 45 requires encrypted-Sendspin support (mobile-app `ENCRYPTED_SENDSPIN_MIN_SCHEMA = 45`; pairing/approval flow, see `providers/sendspin/security.py`, `pairing`: not read in depth).
- Appearing as an MA player (provider domain `sendspin`, `providers/sendspin/player.py`): `player_id` = the Sendspin client's `client_id` verbatim (NO prefix). Exception: protocol bridges use `spb_<mac or uuid>` (`BRIDGE_PREFIX = "spb_"`). `name` = hello `name`. `device_info.model` = hello `device_info.product_name` (default "Unknown model"), `manufacturer` = `device_info.manufacturer`, `software_version`. A `client_id` that is a MAC is also stored as `mac_address` identifier.
- `type`: `player` if the client is a "web/app player", else `protocol`. Web/app heuristic: `device_info.product_name in ("Web Browser", "Web Player", "Mobile Application", "PWA")` OR `manufacturer == "Music Assistant"`. Such standalone players are also set `private = true`, `hidden_by_default` (=> `hide_in_ui` true unless config overrides), `expose_to_ha = false`. `protocol`-type players are hidden from `players/all` unless `return_protocol_players=true` and emit no player events, and get no queue unless linked to a parent. **To get a usable standalone MA player/queue, CasaAmp should announce `product_name` "Mobile Application" (or manufacturer "Music Assistant") or another listed product name.** Also a `visualizer`-type Sendspin player class exists.
- Sendspin player supported features include `play_media`, `pause`, `seek`, `next_previous`, `volume_set`, `volume_mute`, `set_members` (not fully traced: UNCONFIRMED).

---------------------------------------------------------------------------
## Gotchas for client authors

1. **`players/all` returns the dataclass `Player` under the name `PlayerState`**, and `PlayerState` the enum is now just an alias of `PlaybackState`. The wire still carries both `playback_state` and legacy `state`, `group_members` and `group_childs`, `name` and `display_name`, `extra_attributes` and `extra_data`, `hide_in_ui` and `hide_player_in_ui`. Parse the new names, ignore the aliases.
2. `group_volume` is never null on the wire (null becomes `0`); `powered` is forced `true` for players without power control. Use `volume_control`/`power_control` (`"none"`) and `supported_features` to decide whether a control is real.
3. Queue uses `state`, Player uses `playback_state`. `PlayerQueue.items` is an int count. `PlayerQueue.autoplay_enabled` replaced `dont_stop_the_music_enabled` (still mirrored); `radio_source` is always `[]`, use `sources`.
4. `queue_time_updated` data is a bare float and is not a heartbeat; `queue_items_updated` carries the queue, not items; `player_removed` has `data: null`. Events carry full objects, not diffs, and `player_updated` is NOT sent for protocol-type players.
5. `music/recommendations` now returns row DESCRIPTORS (empty `items`); call `music/recommendations/items(provider, item_id)` per row. `music/recently_played_items` / `in_progress_items` return `ItemMapping`s, and `fully_played_only` defaults to true.
6. `library_items` returns SUMMARY items by default (`summary=true`): None fields are omitted, lyrics/description absent (`provider_mappings` is empty per the source, but the recorded real replies carry it). Use `summary=false` or `music/{type}s/get` for full data. List replies are plain arrays with no total.
7. Per-type getters are `music/{albums,artists,tracks,playlists,radios}/get` (generic, args `item_id`, `provider_instance_id_or_domain`); `get_album`, `get_artist`, `get_track`, `get_playlist`, `get_radio` remain as hidden aliases. `radios` (plural) in command names but `SearchResults.radio` (singular) and `MediaType.radio`.
8. `metadata/get_track_lyrics` takes the whole `Track` object and returns a 2-element array `[plain, lrc]`, not an object.
9. `playlist_tracks` is the one chunked (`partial`) reply; there is no limit/offset. Always accumulate by `message_id` until `partial` is false.
10. Images: only `/imageproxy/{64-hex proxy_id}?size=&fmt=` with `size ∈ {0,80,160,256,512,1024}`; the old query-string form is gone. `PlayerMedia.image_url` points at the stream server (port 8097) and can be unreachable; prefer `proxy_id` on the connected host.
11. `auth/login` returns `{success:false}` instead of an error frame, and does not authenticate the socket; you must then send `auth {token}`. Short-lived tokens slide for 30 days; create a 1-year token with `auth/token/create` for a stored credential.
12. `MediaItem.image`, `available`, `Track.artist_str` are Python properties, not JSON fields (on full items); read `metadata.images`. `AudioFormat.bit_rate` is `0` when unknown, `Radio.duration` is `0` when unknown, `ContentType.unknown` is the string `"?"`.
13. `play_media` with `option=null` uses a server-side per-type default (config), so always set `option`. There is no `move_item_up/down/next`; use `move_item` with `pos_shift` (0 = play next). `skip` is relative seconds, `seek` is absolute seconds.
14. Protocol players (e.g. raw AirPlay/Cast/Sendspin children of a physical device) are hidden by default; grouping/`active_group`/`synced_to` and `can_group_with` (may hold provider instance ids, not just player ids) must be resolved before enabling group UI. Use `private` to exclude web/app clients from target pickers.
15. Unknown enum strings deserialize to `unknown` for QueueOption/RecommendationFolderType and several others, but not all enums: keep your own enums lenient.
16. `ServerInfoMessage.base_url` and `internal_url` are mirrors; `external_url` may be null.
17. `time` is the only truly unauthenticated, argument-free ping; `info` needs auth.

UNCONFIRMED summary: exact token absolute-max lifetime; per-table `order_by` validity; `players/cmd/*` redirect nuances for non-MA sources; `MediaItemPlaybackProgressReport` shape; `ActiveSourceAudioDetails` shape; Sendspin hello/pairing handshake details (spec 1.0.0-rc2, see aiosendspin / mobile-app `sendspin-kmp`); other generator-style commands that also use `partial`; `builtin` provider URL forms for raw stream URLs.
