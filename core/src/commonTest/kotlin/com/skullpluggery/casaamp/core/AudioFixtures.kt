package com.skullpluggery.casaamp.core

/* Shapes from docs/reference/ma-audio-path-2.10.16.md and ma-models tests/test_audio_processing.py. */
object AudioFixtures {
    fun format(contentType: String, rate: Int, depth: Int, codec: String = "?", bitRate: Int = 0) =
        """{"content_type":"$contentType","codec_type":"$codec","sample_rate":$rate,"bit_depth":$depth,"channels":2,""" +
            """"output_format_str":"$contentType","bit_rate":$bitRate}"""

    const val PARAMETRIC_EQ =
        """{"type":"parametric_eq","enabled":true,"preamp":-3.0,"per_channel_preamp":{},""" +
            """"bands":[{"frequency":120.0,"q":0.7,"gain":3.5,"type":"low_shelf","enabled":true,"channel":"ALL"}]}"""

    val CHAIN: String =
        """{"input_fidelity":{"quality":"hi_res","bit_perfect":null},""" +
            """"queue_processing":{"pcm_format":${format("f32le", 96000, 32)},""" +
            """"normalization":{"mode":"measurement_only","measurement_source":"track","target_lufs":-17.0,""" +
            """"measured_lufs":-11.2,"applied_gain_db":-5.8},"playback_speed":1.0,"crossfade_mode":"standard_crossfade",""" +
            """"overlay_active":false},""" +
            """"outputs":[{"player_ids":["living","kitchen"],"dsp":{"state":"enabled","input_gain":0.0,""" +
            """"filters":[$PARAMETRIC_EQ],"output_gain":-1.5,"preset_id":"preset-1"},"source_channel":null,""" +
            """"output_format":${format("flac", 48000, 24)},"fidelity":{"quality":"hi_res","bit_perfect":false}},""" +
            """{"player_ids":["patio"],"dsp":{"state":"disabled","input_gain":0.0,"filters":[],"output_gain":0.0,""" +
            """"preset_id":null},"source_channel":"FL","output_format":${format("mp3", 44100, 16, bitRate = 320)},""" +
            """"fidelity":{"quality":"standard","bit_perfect":false}}]}"""

    fun streamDetails(chain: String?, provider: String = "qobuz--a1", format: String = format("flac", 96000, 24)) =
        """{"provider":"$provider","item_id":"77","audio_format":$format,"media_type":"track","stream_type":"http",""" +
            """"duration":215,"size":null,"stream_metadata":null,"audio_processing":${chain ?: "null"},"loudness":-11.2,""" +
            """"loudness_album":null,"prefer_album_loudness":false,"volume_normalization_mode":"measurement_only",""" +
            """"volume_normalization_gain_correct":-5.8,"target_loudness":-17.0,"stream_title":null}"""
}
