# Audio path recon (MA server 2.10.16, models 1.1.205, official app 21a0900)

Paths: `S:` = `ma-server/music_assistant/`, `M:` = `ma-models/music_assistant_models/`, `A:` = `ma-mobile-app/composeApp/src/commonMain/kotlin/io/music_assistant/client/`.
Extends `docs/reference/ma-api-2.10.16.md` (does not repeat it).

## 0. Headline

- `StreamDetails.audio_processing` EXISTS in 2.10.16 and IS populated by the server (`M:streamdetails.py:97`, comment "Complete audio processing chain; None until resolved by the server."). Filled by `AudioProcessingManager` (`S:controllers/streams/audio_processing.py`, `_publish_item` L546-584), reached via `self.mass.streams.audio_processing`.
- It describes the chain PER OUTPUT PLAYER: `outputs: list[AudioOutputDetails]`, one entry per distinct output path, players with identical processing merged into one entry via `player_ids` (`_group_outputs` L767, `_output_details_equal_ignoring_players` L868). The queue-level part (`queue_processing`) is shared before fan-out.
- There is NO `DSPDetails`, `output_limiter` or `get_player_dsp_details` command in 2.10.16. `controllers/streams/README.md:125` mentions `get_player_dsp_details`, `get_stream_dsp_details`; grep over the whole server finds no definition (stale README). The official app's `DSPSettings` DTO (`A:data/model/server/ServerQueueItem.kt:51,97`, `StreamDetails.dsp: Map<String, DSPSettings>`) is a legacy shape; `M:streamdetails.py` has no `dsp` field (UNCONFIRMED whether any older server sent it; 2.10.16 does not).
- Effective DSP per output is inside `audio_processing.outputs[].dsp` (`AudioDSPDetails`). The only read-only DSP commands are the stored CONFIG commands (section 2).

## 1. StreamDetails as serialized (extends the API doc)

`M:streamdetails.py`. Serialized fields only (`path`, `data`, `decoded_audio_format`, `extra_input_args`, `decryption_key`, `allow_seek`, `can_seek`, `is_realtime`, `expiration`, callbacks, `fade_in`, `seek_position`, `queue_id`, `queue_session_id`, `seconds_streamed`, `stream_error`, `buffer`, `created_at`, `stream_metadata_last_updated` are `serialize="omit"` or `compare=False` server-only; the omit ones are L103-275).

| JSON | Type | Nullable | Notes |
|---|---|---|---|
| provider | str | no | provider INSTANCE id of the actual stream (may differ from media_item provider: "track linking", L68-71). |
| item_id | str | no | |
| audio_format | AudioFormat | no | SOURCE format as the provider/ffmpeg probe reports it (below). |
| media_type | MediaType str | no | default "track". |
| stream_type | StreamType str | no | `http, encrypted_http, hls, icy, shoutcast, in_band, local_file, named_pipe, other_ffmpeg, custom, unknown` (`M:enums.py:831-870`). Describes how the SERVER fetches the source, not what the player gets. Default `custom`. |
| duration, size | int | yes | |
| stream_metadata | StreamMetadata | yes | radio only. |
| audio_processing | AudioProcessingChain | yes | section 1.2. |
| loudness | float | yes | LUFS measured (set by loudness analysis). Never set by this code path in `_get_stream_details`; filled by the stream controller (comment L209-211). |
| loudness_album | float | yes | |
| prefer_album_loudness | bool | no | default false; set per stream in `_get_stream_details` (`S:controllers/streams/audio.py` ~L3470). |
| volume_normalization_mode | VolumeNormalizationMode | yes | enum below. Null before resolved. |
| volume_normalization_gain_correct | float | yes | dB actually applied. Set at stream time (`audio.py:1650`, `streamdetails.volume_normalization_gain_correct = gain_correct`); null for DYNAMIC (loudnorm has no static gain) and DISABLED. |
| target_loudness | float | yes | LUFS, from config `volume_normalization_target`, validated to the entry range (`audio.py` ~L3455-3470). Set for every non-sourced stream, even when mode is DISABLED. |
| stream_title | str | yes | computed legacy alias, added in `__post_serialize__` (L308). |

`VolumeNormalizationMode` (`M:enums.py:874-889`): `disabled, dynamic, measurement_only, fallback_fixed_gain, fixed_gain, fallback_dynamic, source, unknown`.
- Preferences a user can configure: disabled/measurement_only/fallback_fixed_gain/fallback_dynamic (+dynamic/fixed_gain). `source` and `unknown` are OUTCOME ONLY (`S:controllers/streams/constants.py:20-23`). Default preference `fallback_dynamic` (`constants.py:13`).
- Resolution `S:helpers/audio.py:864-923` `get_normalization_mode`: queue normalization off -> DISABLED; AUDIO_SOURCE -> DISABLED; provider already levelled (`delivers_normalized_audio`) -> SOURCE; SOUND_EFFECT -> DISABLED; no target -> DISABLED; no measurement + pref fallback_dynamic -> DYNAMIC; no measurement + measurement_only -> DISABLED; no measurement + fallback_fixed_gain -> FIXED_GAIN; measurement present and pref not in (disabled, fixed_gain, dynamic) -> MEASUREMENT_ONLY; else the preference itself.
- Application `audio.py:1612-1660`: DYNAMIC = ffmpeg `loudnorm=I=<target>:TP=-2.0:LRA=10.0` (live measurement, no static gain); FIXED_GAIN = `volume=<config fixed gain>dB` (config `volume_normalization_fixed_gain_tracks|radio`); MEASUREMENT_ONLY = `volume=<target - loudness(_album)>dB` (gain 0 if no measurement); a positive gain adds `alimiter=limit=-2.0dB` unless DSP is active for the queue (`NORMALIZATION_LIMITER_CEILING_DB = -2.0`, `constants.py:26`, `_is_dsp_active_for_queue` `audio.py:4644`). Note: the mode "fallback_fixed_gain"/"fallback_dynamic" are preferences and do not appear as the resolved mode when a measurement was missing (the resolved mode becomes FIXED_GAIN/DYNAMIC). They can still appear as the resolved mode if a measurement exists (falls to "return preference", L920) — UNCONFIRMED whether that last branch is reachable for these two (loudness present, pref fallback_*: it matches the MEASUREMENT_ONLY branch first, so no).

### 1.1 AudioFormat (`M:media_items/audio_format.py`)

| JSON | Type | Notes |
|---|---|---|
| content_type | ContentType str | container-or-codec, default "?" (UNKNOWN). |
| codec_type | ContentType str | codec; "?" until ffmpeg probes. `get_audio_quality` prefers codec_type over content_type (`audio_processing.py:648-652`). |
| sample_rate | int | default 44100. |
| bit_depth | int | default 16. For lossy sources this is the decoded depth, not meaningful quality. |
| channels | int | default 2. |
| output_format_str | str | auto-built if empty: PCM -> `pcm;codec=pcm;rate=R;bitrate=B;channels=C`; WAV -> `wav;rate=..;bitrate=..;channels=..`; else content_type value. "describes how the audio is rendered rather than what it is" (L68-71 doc of `__eq__`). |
| bit_rate | int | kbps. ALWAYS an int on the wire: `__post_serialize__` sets `d["bit_rate"] = d["bit_rate"] or 0` (L86-91), so 0 = unknown. `__post_init__` divides values > 10000 by 1000 (bps -> kbps, L40-42). |

Equality (`__eq__` L64) = content_type, sample_rate, bit_depth, channels only.
For PCM outputs the server estimates bit_rate: `get_bit_rate(fmt)` (`S:helpers/audio.py:789-793`) = fmt.bit_rate if set (kbps) else `calculate_content_length(fmt,1s)/1000*8` (uncompressed rate). Used in `get_output_format` (`audio.py:1279`).

### 1.2 AudioProcessingChain (`M:audio_processing.py`)

All dataclasses are `kw_only` DataClassDictMixin; unknown enum values fall back to `unknown` (test `ma-models/tests/test_audio_processing.py:205`); extra keys are tolerated (L232-241).

`AudioProcessingChain` (L111)

| JSON | Type | Null | Meaning |
|---|---|---|---|
| input_fidelity | AudioFidelity | no (default quality unknown) | fidelity of the SOURCE. "Input provider and audio format come from the containing StreamDetails." |
| queue_processing | AudioQueueProcessing | yes | shared processing BEFORE output fan-out. |
| outputs | list[AudioOutputDetails] | no (may be empty) | one per distinct output path/player group. |

`AudioFidelity` (L46): `quality: AudioQuality = "unknown"`; `bit_perfect: bool | null` ("None when bit-perfect status cannot be determined").
`AudioQuality` (L15): `unknown, low, standard, lossless, hi_res`.

`AudioQueueProcessing` (L71)

| JSON | Type | Null | Meaning |
|---|---|---|---|
| pcm_format | AudioFormat | yes | "Internal PCM format shared by queue processing, including F32 headroom." |
| normalization | AudioNormalizationDetails | yes | null when mode is DISABLED/UNKNOWN/None (`get_normalization_details` `audio_processing.py:673-711`). |
| playback_speed | float | no, 1.0 | atempo; audiobooks/podcasts. |
| crossfade_mode | CrossfadeMode | no | `DISABLED` = none active. See enum below. |
| overlay_active | bool | no | ambient-sound overlay mixed in. |

`AudioNormalizationDetails` (L55): `mode: VolumeNormalizationMode`, `measurement_source: AudioNormalizationMeasurementSource` (`unknown, track, album, live, fallback`), `target_lufs: float?`, `measured_lufs: float?`, `applied_gain_db: float?`. Derivation (`audio_processing.py:683-711`): mode SOURCE -> only `mode` set (all else null/unknown); DYNAMIC -> source `live`; FIXED_GAIN -> `fallback`; prefer_album_loudness and loudness_album -> `album` + measured; loudness -> `track` + measured; else `fallback`. `applied_gain_db` = `gain_correct` passed in (null for DYNAMIC).

`CrossfadeMode` (`M:enums.py:411`): `smart_crossfade, standard_crossfade, disabled, source, unknown`. `source` = the live source crossfades itself ("Distinct from DISABLED"). Alias `SmartFadesMode`.

`AudioOutputDetails` (L98)

| JSON | Type | Null | Meaning |
|---|---|---|---|
| player_ids | list[str] | no | destination player ids (user-facing parent id: protocol players resolved to `protocol_parent_id`, `get_player_output_plan` `audio.py:1127-1135`, `resolve_output_player_ids` `helpers/audio.py:796`). Group: members listed. |
| dsp | AudioDSPDetails | no | effective DSP for this output. |
| source_channel | AudioChannel (`ALL`,`FL`,`FR`) | yes | set ONLY for explicit left/right/mono routing (config `output_channels`). `FL`=left, `FR`=right, `ALL`=mono downmix (`audio.py:1178-1202`). Never set when source is mono. |
| output_format | AudioFormat | yes | "Furthest downstream format known to Music Assistant." |
| fidelity | AudioFidelity | no | EFFECTIVE quality + bit_perfect for this output (computed at publish, `_get_output_fidelity` L784). |

`AudioDSPDetails` (L84): `state: DSPState` (`enabled, disabled, disabled_by_unsupported_group, unknown`), `input_gain: float` dB, `filters: list[DSPFilter]` (only EFFECTIVE ones: enabled AND emitting ffmpeg params; neutral 0 dB gain / centered balance and a convolution with a missing IR are excluded, `audio.py:1149-1174`), `output_gain: float` dB, `preset_id: str?`. When DSP is disabled for the player, gains are 0.0 and filters is `[]` even if a config is stored (`audio.py:1208-1211`).
`DSPState` semantics (`audio.py:1140-1147`): `disabled_by_unsupported_group` = config is enabled but grouping prevents DSP (`is_grouping_preventing_dsp`, `helpers/audio.py:816`).

DSP filter union (`M:dsp.py:339-351`), discriminated by `type` (`DSPFilterType`: `parametric_eq, tone_control, gain, balance, convolution, high_low_pass, stereo_width, crossfeed, transpose, safety_limiter, compressor`). All have `enabled: bool`.
- `parametric_eq`: `preamp: float?`, `per_channel_preamp: {AudioChannel: float}`, `bands: [{frequency Hz, q, gain dB, type (peak|high_shelf|low_shelf|high_pass|low_pass|notch|unknown), enabled, channel (ALL|FL|FR)}]`.
- `tone_control`: `bass_level`, `mid_level`, `treble_level` (dB).
- `gain`: `gain` dB. `balance`: `balance` -100..100. `convolution`: `ir_id: str`, `gain` dB.
- `high_low_pass`: `mode` (high_pass|low_pass), `frequency` Hz, `slope` int 12|24|48.
- `stereo_width`: `width` 0..2. `crossfeed`: `strength`, `soundstage`. `transpose`: `semitones`.
- `safety_limiter`: `ceiling` dB (default -2.0, "matches the server's global output limiter ceiling"). `compressor`: `threshold, ratio, attack, release, knee, makeup`.
(Output limiter is just the `safety_limiter` filter type; there is no separate `output_limiter` bool in the 2.10.16 models. `output_limiter` only appears in `S:controllers/config/migrations.py:58,1701` as a legacy config key being migrated.)

`ActiveSourceAudioDetails` (L121), on `Player.active_source_audio` (nullable): `input_format: AudioFormat` (required), `input_fidelity`, `crossfade_mode: CrossfadeMode = unknown`, `volume_normalization_mode: VolumeNormalizationMode = unknown`, `outputs: list[AudioOutputDetails]`. Published by `_publish_source` (`audio_processing.py:510-544`), only when the player has a live AudioSource session (Spotify Connect, AirPlay receiver, Sendspin source, etc.), `streamdetails` exists and `context_ready`. `crossfade_mode`/`volume_normalization_mode` are source-reported: `update_source_context` (L203-235): None -> unknown; true -> `source`; false -> `disabled`. Cleared (`None`) by `clear_source` and "if the active source is Music Assistant itself" (`M:player.py:472-475`).

### 1.3 When audio_processing is null / populated

- Attached to a QueueItem's `streamdetails` ONLY once: a chain exists when `item.queue_processing` and at least one output entry exist (`_publish_item` L561: `if item and item.queue_processing and output_entries`). Otherwise `chain = None`.
- `queue_processing` is set when the stream controller prepares the item (`controller.py:_update_audio_processing_context` L2190-2230, called from the single-item path L945 and the flow path L1368) and `update_item_runtime` from `audio.py:1685`. Outputs are set by `get_player_output_plan(..., queue_id, session_id)` (single path `controller.py:988`, flow path `:1380`, sendspin `providers/sendspin/playback.py:1227`, airplay `providers/airplay/stream_session.py:1442`, snapcast `providers/snapcast/ma_stream.py:250,355`, squeezelite `providers/squeezelite/provider.py:250`, msx_bridge, universal_group `player.py:647`, `controller.py:1991`).
- It is null for: items not yet streamed/prepared (next items are partly prepared ahead; `streamdetails` itself is often null on unplayed items); played items before `current_index` (`_prune_played_items` L597-611 sets `audio_processing = None`); after the session is cleared/restarted (`clear`, `start_session` L108-120, `_clear_streamdetails`); any player whose audio does NOT go through `get_player_output_plan` with a queue/session id (UNCONFIRMED per provider: grep shows the call sites above; providers not listed there, e.g. native casts that fetch the HTTP stream go through `controller.py` and are covered, but anything that streams directly from a provider URL would not set outputs). If outputs get reconciled away (`retain_outputs` L320) the chain also becomes None.
- When `audio_processing` is null a client CANNOT tell whether the stream was resampled/normalized/faded (see gaps).
- It updates live: queue `queue_updated` signals are fired when the current item's chain changes (`signal_update`), so re-read `current_item.streamdetails.audio_processing` on every `queue_updated`.

## 2. DSP commands and events (read-only)

`S:controllers/config/dsp.py`, scopes in `required_scope`:

| Command | Args | Returns | Scope | Notes |
|---|---|---|---|---|
| `config/players/dsp/get` (L59) | `player_id: str` | `DSPConfig` | CONFIG_PLAYERS_READ | STORED config; default `enabled=false` config if none. Not the effective per-stream details. |
| `config/dsp_presets/get` (L100) | none | `list[DSPConfigPreset]` | CONFIG_PLAYERS_READ | `{name, config: DSPConfig, preset_id?}`. |
| `config/dsp_irs/list` (L153) | none | `list[dict]` | CONFIG_PLAYERS_READ | impulse-response metadata. |

`DSPConfig` (`M:dsp.py:355`): `enabled: bool=false`, `filters: list[DSPFilter]`, `input_gain: float`, `output_gain: float`, `preset_id: str?`. Write commands (`save`, `apply_preset`, `*_save/remove`, `dsp_irs/upload/remove`) exist: do not call.
No command returns effective DSP details for a player or queue item: read them from `audio_processing.outputs[].dsp`. `streams/info` (`controller.py:312`) only returns `{base_url}`.

Events (`M:enums.py` EventType; emitted `S:controllers/config/dsp.py`):
- `player_dsp_config_updated`: `object_id` = player_id, `data` = `DSPConfig` (L300, 317, 342). Fires on save and when a preset removal clears assignments.
- `dsp_presets_updated`: L134, 149, 358; `dsp_irs_updated`: L247, 274.
After a DSP save while enabled, `on_player_dsp_change` re-publishes the chain; when only the preset id changes with DSP disabled, `update_player_dsp_preset` (`audio_processing.py:381`) patches `preset_id` in cached outputs. Either way the queue is `signal_update`d.

## 3. What the server does to the audio

Pipeline (`controllers/streams/README.md` "Streaming Pipeline"): Provider -> `get_media_stream` -> ffmpeg decode to raw PCM -> AudioBuffer -> optional ffmpeg (normalization, limiter after positive gain, speed, fade-in) -> optional Smart Fades mixer -> final ffmpeg encode to output format with per-player filters (DSP, channel mix, resample).

Internal PCM format:
- Default `INTERNAL_PCM_FORMAT = f32le, 32-bit, 48000 Hz, 2 ch` (`S:constants.py:941-947`; "always prefer float32 ... headroom"; rate and channels "static for flow stream, dynamic for anything else").
- `_pick_pcm_bit_depth` (`audio.py:4684-4716`): F32 when crossfade, overlay, normalization mode not in (DISABLED, SOURCE), or ANY output player's DSP enabled; else the source's arriving bit depth (`ContentType.from_bit_depth`: 16 -> s16le, 24 -> s24le, else s32le). Unknown source -> F32.
- Visible to client as `audio_processing.queue_processing.pcm_format`. A float32 `content_type` ("f32le", `bit_depth` 32) there means headroom processing was active (or conservatively assumed); an integer PCM equal to the source means no processing needing headroom.

Resampling and rate choice:
- Single-item streams (`select_pcm_format`, `audio.py:1282-1333`): rate = highest player-supported rate <= source rate (never upsample); if the source rate is below every supported rate, the LOWEST supported rate. Channels `min(source,2)`; forced 2 when crossfade/overlay. AUDIO_SOURCE items use `_select_audio_source_pcm_format` (passthrough rate/depth, snapped DOWN if unsupported, no F32 widening).
- Flow streams (`select_flow_pcm_format`, L1335-1426): rate from per-player config `flow_mode_sample_rate` (`S:constants.py:132,388-399`): `smart` (default) and `bit_perfect`: first track's rate snapped UP to the nearest supported rate; `48000`/`96000`: snapped down to <= target; `highest`: max supported. The session rate is FIXED for the whole flow stream: later tracks with a different rate are resampled to it. Rates shared by all group members (intersection), else `AudioError`.
- Output format (`get_output_format`, L1240-1280): output rate = source (PCM) rate if the player supports it else the player's MAX supported rate; bit depth = min(content depth, max depth paired with that rate); lossy codecs forced to 16-bit and rate <= 48000; non-track/non-audio-source media forced <= 16-bit; channels 1 unless `output_channels` == "stereo" (then 2). `bit_rate` set via `get_bit_rate`.
- Player capabilities: `Player.get_supported_sample_rates()` (`S:models/player.py:1484`): declared `supported_sample_rates`, else config `sample_rates`, else `[(44100,16)]`. NOT sent to clients as a field (see gaps).

Output codec (single and flow): `resolve_stream_url` (`S:controllers/streams/controller.py:609-679`) puts the format in the stream URL: player(protocol) config `output_codec` (`S:constants.py:186,493-503`; options `flac|mp3|aac|wav`, default `flac`, advanced; some providers hide/force it: `CONF_ENTRY_OUTPUT_CODEC_ENFORCE_MP3|ENFORCE_FLAC|DEFAULT_MP3|DEFAULT_AAC|HIDDEN`); `prefer_wav_for_live_sources` forces WAV for AUDIO_SOURCE. Raw PCM codec without specifiers -> `;codec=pcm;rate=44100;bitrate=16;channels=2` default string. The result is `audio_processing.outputs[].output_format.content_type` ("flac"/"mp3"/"aac"/"wav"/"alac" for AirPlay...). AirPlay: the cliairplay binary always uses ALAC (`S:providers/airplay/helpers.py:397-408`, same rate/depth/channels).
- ffmpeg "final encode" comment: converts raw lossless PCM "into the desired output format for the player including any player specific filter params such as channels mixing, DSP, resampling and, only if needed, encoding to lossy formats" (`controller.py` ~L1004, L1386). A WAV AUDIO_SOURCE with no filters and identical format skips the encode ffmpeg entirely (`_wav_passthrough_stream`, `controller.py` ~L1000).

Volume normalization: see section 1; fields `volume_normalization_mode`, `volume_normalization_gain_correct`, `target_loudness`, `loudness*` on streamdetails, plus `queue_processing.normalization`.

Crossfade / smart fades:
- `PlayerQueue.crossfade_enabled` is the per-queue toggle (override or global default `crossfade_enabled`, `S:controllers/player_queues/controller.py:2072`).
- Effective mode `get_crossfade_mode(queue)` (`S:controllers/streams/controller.py:379-400`): disabled if toggle off; else config `crossfade_mode` (default smart when `smart_fades_available`, else standard); SMART only if available. `PlayerQueue.smart_fades_active` = mode == SMART_CROSSFADE (`:418`). Standard duration config `crossfade_duration` 1-15 s default 8 (`S:constants.py:480-490`).
- Crossfade needs gapless: if the player lacks `PlayerFeature.GAPLESS_PLAYBACK` crossfade is dropped with a warning in the single path (`controller.py` ~L2193-2200), otherwise flow mode is forced for the player(protocol) that is not gapless (`crossfade_needs_flow_mode`, `resolve_stream_url` L657-664).
- What is ACTUALLY applied per item is reported by `_report_crossfade_mode` (`audio.py:4082-4118`, call sites 1858, 2161, 2576, 2792) into `queue_processing.crossfade_mode` ("only the audio layer knows whether one really happens"). The controller's initial context always writes DISABLED (`controller.py:2222-2229` docstring: "Our own crossfade is left out on purpose"). So `queue_processing.crossfade_mode` is the truth; `PlayerQueue.crossfade_enabled`/`smart_fades_active` are intent/config. Smart fades add EQ/beat-match mixing in `controllers/streams/smart_fades/` (not read in depth).

Flow mode (one continuous stream across tracks):
- `PlayerQueue.flow_mode: bool` (`M:player_queue.py:78`). Reset to false when a play starts (`player_queues/controller.py:2247`) and set true when a flow stream actually starts (`audio.py:2320`). Decision `resolve_stream_url` (`controller.py:669-679`): `flow_mode = protocol_player.flow_mode OR crossfade_needs_flow_mode OR overlay_needs_flow_mode`, never for RADIO or AUDIO_SOURCE. URL path `/flow/...` vs `/single/...`.
- In flow mode the sample rate of the whole session is fixed (above); output outputs are keyed with `queue_item_id=None` (shared output) and overlaid on per-item outputs (`_get_outputs` L586-595), so every item shows the same output path.

Sendspin (`S:providers/sendspin/`):
- Internal session format is always F32: `_DEFAULT_PCM_FORMAT` f32le 32-bit 48000 stereo (`playback.py:46-58`); `_select_session_pcm_formats` (L1275-1301): `sample_rate = leader preferred rate` (fallback 48000), capped at 48000 if leader's codec is OPUS/MP3/AAC (`_LOSSY_MAX_SAMPLE_RATE`, L75). "Member clients with a different preferred rate up/down-sample in their own DSP step on the receiving side."
- Output format reported in `audio_processing` is NOT the negotiated wire format but a derivation `_get_member_output_format` (L1303-1345): from the client's `preferred_format`/`preferred_codec` on its `player@v1` role: FLAC -> content_type flac; OPUS -> opus; else PCM by bit depth; rate/depth/channels from the preferred format. If there is no preferred format, it falls back to the internal F32 `_pcm_format`. Bridge roles use bridge constants. The actual codec/format on the wire is chosen by the aiosendspin library (`aiosendspin[server]==11.0.0`), which is not in the clones: UNCONFIRMED.
- How the preferred format is chosen (`player.py:2348-2412`, `_apply_preferred_format`): config `preferred_sendspin_format` (`CONF_PREFERRED_SENDSPIN_FORMAT`, options built from the client's advertised `supported_formats`, "automatic" default). Fixed value -> `set_preferred_format(format, codec)` (if the client no longer lists it, server falls back to client default, L1394-1404). Automatic -> `_session_format`: among formats in the codec of the client's OWN top choice (`_top_codec_formats`: formats[0].codec, client priority order), pick those matching the session sample rate; best = max by (same channels as default, bit_depth); no match or rate equal to formats[0] -> `(None, None)` i.e. "let the client decide" (its first advertised format).
- `supported_sample_rates` for a Sendspin player (`player.py:1387-1410`) = the (rate, depth) pairs of its top-codec formats (or the single fixed format), fallback `[(44100,16)]`. Group members' pipelines apply the same `get_player_output_plan` per member (`playback.py:1213-1257`), so DSP/channel mix is per member.
- Official app behaviour (corroboration, `ma-mobile-app/.claude/architecture.md`, Sendspin section): app advertises preferred codec at configured bit depth at 48 kHz first, then 44.1 kHz, then 16-bit PCM 48 kHz; Opus always 16-bit 48 kHz; "the server builds the audio chain and the quality badge when a stream starts, and a reconnect starts no stream", so after a codec change the app restarts the stream to refresh the badge. See `docs/reference/sendspin-kmp.md` for details.

## 4. Player and PlayerQueue fields

`PlayerQueue` (`M:player_queue.py`): `crossfade_enabled: bool` (L37), `smart_fades_active: bool` (L46-49, derived, read-only), `flow_mode: bool` (L78, set by stream controller, false when idle/before first stream), `overlay_enabled/overlay_source/overlay_volume`, `current_item: QueueItem?`, `next_item: QueueItem?` (the next item's chain may be partially prepared), `index_in_buffer`.

`Player` (`M:player.py`):
- `output_protocols: list[OutputProtocol]` (L450; see API doc for fields; `M:player.py:28-45`: `output_protocol_id` ("native" or protocol player_id), `name`, `protocol_domain` (airplay, dlna, ...), `is_native`, `priority` lower = preferred, `available`, `derived_from`).
- `active_output_protocol: str?` (L455): which protocol is currently used for playback; null = none or native without explicit selection. Does NOT carry format.
- `active_source_audio: ActiveSourceAudioDetails?` (L475; shape in 1.2).
- `device_info: DeviceInfo` (L49-100): `model`, `manufacturer`, `software_version?`, `model_id?`, `manufacturer_id?`, `identifiers: {IdentifierType: str}`; plus serialized aliases `mac_address`, `ip_address` (L512-519). Identifies the device only; says nothing about its DAC/resampler.
- There is no player field listing supported sample rates or the delivered format. The only place the delivered format appears is `audio_processing.outputs[].output_format` and `active_source_audio.outputs[].output_format`.
- `PlayerFeature.GAPLESS_PLAYBACK`, `GAPLESS_DIFFERENT_SAMPLERATE`, `MULTI_DEVICE_DSP` in `supported_features` hint at gapless/crossfade capability (`M:enums.py:506-536`).
- Config entries relevant to the path are readable via `config/players/get` (existing command; not re-read here): `output_codec`, `flow_mode_sample_rate`, `sample_rates`, `output_channels`, `preferred_sendspin_format`, `http_profile` (names from `S:constants.py` and `providers/sendspin/player.py`; UNCONFIRMED which scope/shape the client gets).

## 5. How the official app presents it

Files (`A:` prefix, repo `ma-mobile-app`):
- Dialog: `ui/compose/home/players/AudioChainDialog.kt` (L49-184).
- Badge: `ui/compose/home/players/PlayerItems.kt` L725-800 (`val tier = currentQueueItem?.qualityTier`, `isLq = tier == QualityTier.LQ`, badge text `(tier ?: QualityTier.LQ).name`; badge hidden (alpha 0) when `tier == null` or the player is powered off; clicking opens the dialog, `.clickable(enabled = tier != null)`).
- Tier logic: `data/model/client/QueueTrack.kt` L26-48.
- DTOs: `data/model/server/ServerQueueItem.kt` L33-95; `AudioFormat` DTO `data/model/server/ServerMediaItem.kt` L203-211; `AudioFormat.description` `data/model/client/items/AppMediaItem.kt` L173-177.
- Strings `composeResources/values/strings.xml` L490-494: title "Audio chain", "Input", "Output", "Playing from %1$s", "Open %1$s".

Dialog rows, in order:
1. Title "Audio chain".
2. Stage "Input": name = provider display name (`queueTrack.provider` -> `providerDetails(...)?.name`, from `streamdetails.provider`); format line = `AudioFormat.description`; footer (if `queueTrack.origin` non-null, server 2.11+ only): "Playing from {container}", tappable when `opensItemDetails`.
3. For EACH `audio_processing.outputs[]`: divider, then stage "Output": name = name of the FIRST id in `player_ids` looked up in a map {selected player, its `childrenBinds`, its `parentBind`} (null if not found); format line = `output.output_format.description`.
`description` = `listOfNotNull(contentType, "$sampleRate Hz", "$bitDepth bit").joinToString()` e.g. `flac, 44100 Hz, 16 bit`. It does NOT show codec_type, channels, bit_rate, DSP, normalization, crossfade, pcm_format, flow mode, source_channel or `bit_perfect`. No numbers for quality; the dialog itself shows no tier badge.

Tier / badge logic (`QueueTrack.kt`):
```
inputQuality  = mapQualityTier(audioProcessingChain?.inputFidelity?.quality)
outputQuality = audioProcessingChain?.outputs.mapNotNull{ mapQualityTier(it.fidelity?.quality) }.minOrNull()
qualityTier   = if (input != null && output != null) min(input, output) else input
mapQualityTier: "low"->LQ, "standard"->SQ, "lossless"->HQ, "hi_res"->HR, else null
enum QualityTier { LQ, SQ, HQ, HR }  (declaration order = ordering, min = worst)
```
So the app does NO lossless/hi-res calculation of its own: the strings come from the server (`get_audio_quality`, below). Note: when the chain is null (`audio_processing` null) the tier is null and the badge is hidden. If outputs is empty the tier is the input tier only.

The app's DSP DTO `DSPSettings` (`outputFormat` only, rest commented out) hangs off a `dsp` map key that 2.10.16 models do not define: unused in practice (grep: no consumer outside the DTO).

## 6. Lossless / lossy

`ContentType.is_lossless()` (`M:enums.py:340-358`): `is_pcm()` (L336: `self.name.startswith("PCM")`) OR in {`DSF, FLAC, AIFF, WAV, ALAC, WAVPACK, TAK, APE, TRUEHD, DSD_LSBF, DSD_MSBF, DSD_LSBF_PLANAR, DSD_MSBF_PLANAR, RA_144`}.
Consequences:
- `is_pcm()` includes ALL members named `PCM_*`: `PCM_S16LE/S24LE/S32LE/F32LE/F64LE`, `PCM_S16BE/S24BE/S32BE`, `PCM_BLURAY`, `PCM_DVD`, AND `PCM_ALAW`, `PCM_MULAW` (G.711 voice companding, lossy in practice) and the generic `PCM` ("pcm"). The enum member `ADPCM_*` (names start with ADPCM) are NOT matched.
- Lossless-capable containers that are NOT in the list, so reported lossy/unknown quality: `M4A, MP4, MP4A, M4B, OGG, MPEG, WAVPACK` is in; `DTSHD` and `DTSX` (lossless-capable) are NOT; `OGG`/`M4A` containers (FLAC-in-Ogg / ALAC-in-M4A) are only recognized via `codec_type` when ffmpeg probes it (hence `get_audio_quality` prefers `codec_type`). `MP4`-style containers with unknown codec_type -> falls through to the lossy branch.
- Lossy: MP3, AAC, OPUS, VORBIS, WMA*, AC3, EAC3, DTS, MP2/MP1, MUSEPACK, etc.

Server quality tier `get_audio_quality(audio_format)` (`S:controllers/streams/audio_processing.py:640-661`), quoted rules:
```
content_type = codec_type if codec_type != UNKNOWN else content_type
UNKNOWN content_type            -> unknown
content_type.is_lossless():
    bit_depth > 16 or sample_rate > 48000 -> hi_res
    else                                   -> lossless
not bit_rate                    -> unknown          (bit_rate 0 / None)
get_bit_rate(fmt) >= 256        -> standard
else                            -> low
```
- So lossy sources can never be rated above `standard`; `standard` needs >= 256 kbps; hi-res = lossless AND (> 16 bit OR > 48 kHz). Note a 24-bit/44.1 or 16-bit/96 source is hi_res; 16/48 is lossless; DSD (`dsf`) is lossless/hi_res by its reported depth/rate (UNCONFIRMED how providers report DSD depth).
- Thresholds are server-side only; no 128/192 split exists (low = < 256 kbps).
Lossy bit rate: `AudioFormat.bit_rate` kbps from provider/ffprobe, 0 when unknown (so lossy + unknown bit_rate -> `unknown`). `AudioFormat.quality` (score property, `audio_format.py:44-57`) is a SORT score only (lossless: kHz+bits; lossy: bit_rate/channels/100, default 320, +1 for AAC/OGG), not serialized.

Effective output quality: `_get_effective_quality(input_format=streamdetails.audio_format, output_format)` = `min` by rank (`unknown 0 < low 1 < standard 2 < lossless 3 < hi_res 4`, `_QUALITY_RANK` L34), but `unknown` if EITHER is unknown (L799-808). So the output rating reflects both the source and the delivered format (e.g. FLAC source delivered as 16-bit/44.1 FLAC after downsample -> `lossless`; delivered as MP3 -> `standard` or `low`).

`bit_perfect` (`_is_bit_perfect`, L811-865), `AudioOutputDetails.fidelity.bit_perfect`:
- null when output_format or queue_processing.pcm_format is missing.
- false when: item.alters_audio (fade-in); output quality not lossless/hi_res; ANY stage in [source, decoded_audio_format, item input, queue pcm, output.input, handoff/output format] has a different sample rate, a bit depth LOWER than the source's, or a different channel count (wider containers like F32 are allowed, "a wider container carries the source samples untouched"); normalization active with mode != SOURCE; playback_speed != 1; crossfade_mode not in (disabled, source); overlay; DSP enabled AND (filters or non-zero gain); `source_channel` set.
- otherwise true. It is a SERVER ASSERTION about MA's chain only; it does not include the receiving device.

## 7. Gaps (what a client cannot learn)

- Whether the receiving device resamples, its DAC rate/depth, OS mixer (Android AudioTrack/AudioFlinger): nothing in `Player`/`DeviceInfo`; `output_format` is "furthest downstream format known to Music Assistant". For the local Sendspin player the CasaAmp client knows its own sink; the server does not.
- When `audio_processing` is null: no knowledge of resampling, normalization applied, crossfade, flow, DSP. Only source `audio_format`, `volume_normalization_mode`, `volume_normalization_gain_correct`, `target_loudness`, `loudness*` on streamdetails (if present), and `PlayerQueue.crossfade_enabled/smart_fades_active/flow_mode` (intent).
- Resampling is not a flag: infer it by comparing `streamdetails.audio_format.sample_rate/bit_depth/channels` with `queue_processing.pcm_format` (decode/resample before processing) and `outputs[].output_format` (final). The server snaps rates per section 3, so a mismatch = resampled (or bit-depth changed) by MA; equal rates = not resampled by MA. Caveat for lossy sources (decoded to PCM anyway, depth reported 16).
- The player's supported rate list, `output_codec` setting, and `flow_mode_sample_rate` are not part of `Player`; the first comes only via config entries (shape UNCONFIRMED), the latter two via `config/players/get`.
- For Sendspin: the codec/format actually negotiated on the wire is chosen inside aiosendspin; MA only exposes its derivation of "preferred format" in `output_format`. `UNCONFIRMED` that the wire format always equals it.
- `normalization.measured_lufs` exists only when mode is measurement_only (track/album); DYNAMIC (loudnorm) has no measured value or applied gain.
- Whether the SOURCE provider already transcoded: `stream_type`/`provider` only; `decoded_audio_format` is NOT serialized. `audio_format.bit_rate` may be a ffprobe estimate and `codec_type` may be "?" until probed.
- Gapless/crossfade across the track boundary: `queue_processing.crossfade_mode` is per item and may change as the boundary decides; `next_item` chain may be incomplete.
- Group playback: one `outputs[]` per distinct processing path; `player_ids` lists members; a player group with different member capabilities can yield several entries.
- No per-stage latency/buffer info, no clock/sync info in the chain.

## What a client can state with certainty

Source
- Provider (instance id): `current_item.streamdetails.provider`.
- Container/codec, rate, depth, channels: `streamdetails.audio_format.{content_type,codec_type,sample_rate,bit_depth,channels}`. Lossy bit rate (kbps, 0 = unknown): `audio_format.bit_rate`.
- Source rating: `audio_processing.input_fidelity.quality` (rules in section 6), only when the chain exists.
- Fetch method: `streamdetails.stream_type`.
- Lossless vs lossy: derive from `codec_type` (else `content_type`) using the `is_lossless` list in section 6, or just trust `input_fidelity.quality` (lossless/hi_res vs low/standard).

Server processing (all need `audio_processing != null`)
- Internal PCM format / F32 headroom: `queue_processing.pcm_format`.
- Normalization: `queue_processing.normalization` (null = none) with `mode`, `measurement_source`, `target_lufs`, `measured_lufs`, `applied_gain_db`; also `streamdetails.volume_normalization_mode`, `volume_normalization_gain_correct`, `target_loudness`, `loudness`.
- Crossfade actually applied: `queue_processing.crossfade_mode` (`smart_crossfade|standard_crossfade|disabled|source`). Intent: `PlayerQueue.crossfade_enabled`, `smart_fades_active`.
- Playback speed / overlay: `queue_processing.playback_speed`, `overlay_active`.
- DSP: `outputs[].dsp.{state,input_gain,filters,output_gain,preset_id}`; channel routing `outputs[].source_channel`.
- Flow mode: `PlayerQueue.flow_mode` (true only after a flow stream started).

Delivery
- Format MA delivers to the player (codec, rate, depth, channels): `outputs[].output_format`, destination players `outputs[].player_ids`.
- Server's verdict: `outputs[].fidelity.{quality,bit_perfect}` (bit_perfect null = unknown, never claim true without it).
- Active transport: `Player.active_output_protocol` with the `output_protocols` list (`protocol_domain`).
- For a live external source (no queue item): same facts under `Player.active_source_audio` (`input_format`, `input_fidelity`, `crossfade_mode`, `volume_normalization_mode`, `outputs`).
- NOT knowable from the server: anything downstream of the delivery format (device resampling, DAC, mixer).
