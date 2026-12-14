package com.skullpluggery.casaamp.core

object Fixtures {
    const val PROXY_ID = "ab12cd34ef56ab12cd34ef56ab12cd34ef56ab12cd34ef56ab12cd34ef56ab12"
    const val ALBUM_PROXY_ID = "cd34ef56ab12cd34ef56ab12cd34ef56ab12cd34ef56ab12cd34ef56ab12cd34"

    private const val DEVICE_INFO =
        """"device_info":{"identifiers":{"ip_address":"192.168.1.40"},"ip_address":"192.168.1.40",""" +
            """"mac_address":null,"manufacturer":"Acme","manufacturer_id":null,"model":"Box","model_id":null,"software_version":"1.0"}"""

    const val LIVING_ROOM = """{
        "player_id":"living","provider":"airplay--abc","type":"player","name":"Living Room","display_name":"Living Room",
        "available":true,"enabled":true,"playback_state":"playing","state":"playing",
        "volume_level":35,"volume_muted":false,"group_members":[],"group_childs":[],"can_group_with":["kitchen"],
        "synced_to":null,"active_group":null,"active_source":"living",
        "current_media":{"uri":"library://track/7","media_type":"track","title":"Neon Rain","artist":"The Lanterns",
            "album":"Midnight Avenue","image_url":"http://192.168.1.50:8097/imageproxy/$PROXY_ID?size=512&fmt=jpeg",
            "duration":215,"queue_item_id":"qi-2","elapsed_time":40,"elapsed_time_last_updated":1700000000.5},
        "supported_features":["pause","volume_set","volume_mute","set_members","next_previous","play_media"],
        "hide_in_ui":false,"hide_player_in_ui":["when_unavailable","when_synced","when_group_active"],
        "private":false,"icon":"speaker","group_volume":0,"extra_attributes":{},"extra_data":{},$DEVICE_INFO,
        "power_control":"none","volume_control":"native","mute_control":"native","output_protocols":[]
    }"""

    const val KITCHEN = """{
        "player_id":"kitchen","provider":"chromecast--def","type":"player","name":"Kitchen","display_name":"Kitchen",
        "available":true,"enabled":true,"playback_state":"idle","state":"idle",
        "volume_level":20,"volume_muted":true,"group_members":[],"group_childs":[],"can_group_with":["living"],
        "synced_to":null,"active_group":null,"active_source":null,"current_media":null,
        "supported_features":["volume_set","volume_mute"],"hide_in_ui":false,"hide_player_in_ui":["when_unavailable"],
        "private":false,"icon":"speaker","group_volume":0,$DEVICE_INFO,"needs_setup":false
    }"""

    const val PATIO = """{
        "player_id":"patio","provider":"sonos--ghi","type":"player","name":"Patio","display_name":"Patio",
        "available":false,"enabled":true,"playback_state":"idle","state":"idle",
        "volume_level":null,"volume_muted":null,"group_members":[],"group_childs":[],"can_group_with":[],
        "synced_to":null,"active_group":null,"active_source":null,"current_media":null,
        "supported_features":[],"hide_in_ui":false,"private":false,"icon":"speaker","sleep_timer_expires_at":null
    }"""

    const val OFFICE_HIDDEN = """{
        "player_id":"office","provider":"airplay--abc","type":"player","name":"Office","display_name":"Office",
        "available":true,"enabled":true,"playback_state":"idle","state":"idle","volume_level":50,"volume_muted":false,
        "group_members":[],"can_group_with":[],"supported_features":["volume_set"],
        "hide_in_ui":true,"hide_player_in_ui":["always"],"private":false,"icon":"speaker"
    }"""

    const val WEB_PRIVATE = """{
        "player_id":"web-1","provider":"sendspin","type":"player","name":"Web Browser","display_name":"Web Browser",
        "available":true,"enabled":true,"playback_state":"idle","state":"idle","volume_level":100,"volume_muted":false,
        "group_members":[],"can_group_with":[],"supported_features":["volume_set","pause"],
        "hide_in_ui":true,"private":true,"icon":"browser","expose_to_ha":false
    }"""

    const val PLAYERS = "[$LIVING_ROOM,$KITCHEN,$PATIO,$OFFICE_HIDDEN,$WEB_PRIVATE]"

    const val ALBUM_MAPPING =
        """{"item_id":"21","provider":"library","name":"Midnight Avenue","version":"","sort_name":"midnight avenue",""" +
            """"uri":"library://album/21","external_ids":[],"is_playable":true,"media_type":"album","available":true,""" +
            """"image":{"type":"thumb","path":"/music/midnight.jpg","provider":"filesystem--x","remotely_accessible":false,""" +
            """"proxy_id":"$ALBUM_PROXY_ID"},"year":2021}"""

    private const val ARTIST_MAPPING =
        """{"item_id":"5","provider":"library","name":"The Lanterns","sort_name":"lanterns","uri":"library://artist/5",""" +
            """"external_ids":[],"is_playable":true,"media_type":"artist","available":true,"image":null}"""

    private fun track(id: Int, title: String) =
        """{"item_id":"$id","provider":"library","name":"$title","version":"","sort_name":"${title.lowercase()}",""" +
            """"uri":"library://track/$id","external_ids":[],"is_playable":true,"media_type":"track","provider_mappings":[],""" +
            """"metadata":{"images":[{"type":"thumb","path":"/music/$id.jpg","provider":"filesystem--x",""" +
            """"remotely_accessible":false,"proxy_id":"$PROXY_ID"}],"explicit":false,"lyrics":null},""" +
            """"favorite":false,"duration":200,"artists":[$ARTIST_MAPPING],"album":$ALBUM_MAPPING,""" +
            """"disc_number":1,"track_number":$id,"last_played":0,"position":null,"date_added":null}"""

    private fun queueItem(index: Int, title: String) =
        """{"queue_id":"living","queue_item_id":"qi-$index","name":"The Lanterns - $title","duration":200,"sort_index":$index,""" +
            """"streamdetails":null,"media_item":${track(index, title)},""" +
            """"image":{"type":"thumb","path":"/music/midnight.jpg","provider":"filesystem--x","remotely_accessible":false,""" +
            """"proxy_id":"$ALBUM_PROXY_ID"},"index":$index,"available":true,"extra_attributes":{}}"""

    val CURRENT_ITEM: String =
        """{"queue_id":"living","queue_item_id":"qi-2","name":"The Lanterns - Neon Rain","duration":215,"sort_index":2,""" +
            """"streamdetails":{"provider":"filesystem--x","item_id":"2","audio_format":{"content_type":"flac","codec_type":"?",""" +
            """"sample_rate":96000,"bit_depth":24,"channels":2,"output_format_str":"flac","bit_rate":0},"media_type":"track",""" +
            """"stream_type":"local_file","duration":215,"stream_title":null},""" +
            """"media_item":${track(2, "Neon Rain")},"image":null,"index":2,"available":true,"extra_attributes":{}}"""

    val RADIO_ITEM: String =
        """{"queue_id":"living","queue_item_id":"qi-6","name":"Night Radio","duration":null,"sort_index":6,""" +
            """"streamdetails":null,"media_item":null,"image":null,"index":6,"available":true,"extra_attributes":{}}"""

    val QUEUE_ITEMS: String = listOf(
        queueItem(1, "Streetlight"),
        CURRENT_ITEM,
        queueItem(3, "Afterglow"),
        queueItem(4, "Paper Moon"),
        queueItem(5, "Last Train"),
        RADIO_ITEM,
    ).joinToString(",", "[", "]")

    val PLAYING_QUEUE: String =
        """{"queue_id":"living","active":true,"display_name":"Living Room","available":true,"items":6,""" +
            """"shuffle_enabled":false,"repeat_mode":"all","crossfade_enabled":false,"autoplay_enabled":true,""" +
            """"dont_stop_the_music_enabled":true,"overlay_enabled":false,"overlay_source":null,"overlay_volume":100,""" +
            """"smart_fades_active":false,"smart_shuffle_active":false,"current_index":1,"index_in_buffer":1,"ended":false,""" +
            """"elapsed_time":40.0,"elapsed_time_last_updated":1700000000.5,"playback_speed":1.0,"state":"playing",""" +
            """"current_item":$CURRENT_ITEM,"next_item":${queueItem(3, "Afterglow")},"sources":[],"flow_mode":false,""" +
            """"resume_pos":0,"is_dynamic":false,"extra_attributes":{},"radio_source":[]}"""

    const val EMPTY_QUEUE =
        """{"queue_id":"kitchen","active":false,"display_name":"Kitchen","available":true,"items":0,""" +
            """"shuffle_enabled":false,"repeat_mode":"off","crossfade_enabled":false,"autoplay_enabled":false,""" +
            """"dont_stop_the_music_enabled":false,"current_index":null,"index_in_buffer":null,"ended":false,""" +
            """"elapsed_time":0,"elapsed_time_last_updated":0.0,"playback_speed":1.0,"state":"idle",""" +
            """"current_item":null,"next_item":null,"sources":[],"flow_mode":false,"resume_pos":0,""" +
            """"is_dynamic":false,"extra_attributes":{"play_action_in_progress":false},"radio_source":[]}"""

    val QUEUES: String = "[$PLAYING_QUEUE,$EMPTY_QUEUE]"

    private const val AUDIO_FORMAT =
        """{"content_type":"flac","codec_type":"?","sample_rate":44100,"bit_depth":16,"channels":2,""" +
            """"output_format_str":"flac","bit_rate":0}"""

    private const val ALBUM_PROVIDER_MAPPING =
        """{"item_id":"/music/midnight","provider_domain":"filesystem_local","provider_instance":"filesystem--x",""" +
            """"available":true,"in_library":true,"is_unique":null,"audio_format":$AUDIO_FORMAT,"url":"/music/midnight","details":null}"""

    private fun image(type: String, proxyId: String) =
        """{"type":"$type","path":"/music/midnight-$type.jpg","provider":"filesystem--x","remotely_accessible":false,""" +
            """"proxy_id":"$proxyId"}"""

    val ALBUM_FULL: String =
        """{"item_id":"21","provider":"library","name":"Midnight Avenue","version":"","sort_name":"midnight avenue",""" +
            """"uri":"library://album/21","external_ids":[["barcode","0000000000021"]],"is_playable":true,"media_type":"album",""" +
            """"provider_mappings":[$ALBUM_PROVIDER_MAPPING],"favorite":false,"position":null,"date_added":"2026-01-02T03:04:05",""" +
            """"year":2021,"album_type":"album","artists":[{"item_id":"5","provider":"library","name":"The Lanterns",""" +
            """"version":"","sort_name":"lanterns","uri":"library://artist/5","external_ids":[],"is_playable":true,""" +
            """"media_type":"artist","provider_mappings":[],"metadata":{"images":[],"description":"A band."},""" +
            """"favorite":false,"position":null,"artist_type":"singer"}],""" +
            """"metadata":{"description":"An album.","explicit":null,"genres":["indie"],"lyrics":null,"lrc_lyrics":null,""" +
            """"images":[${image("fanart", PROXY_ID)},${image("thumb", ALBUM_PROXY_ID)}],"last_refresh":1700000000}}"""

    val ALBUM_SUMMARY: String =
        """{"item_id":"21","provider":"library","name":"Midnight Avenue","version":"","sort_name":"midnight avenue",""" +
            """"uri":"library://album/21","external_ids":[],"is_playable":true,"media_type":"album","available":true,""" +
            """"favorite":false,"album_type":"album","provider_mappings":[$ALBUM_PROVIDER_MAPPING],""" +
            """"artists":[$ARTIST_MAPPING],"metadata":{"images":[${image("thumb", ALBUM_PROXY_ID)}]}}"""

    const val TRACK_WITHOUT_ALBUM =
        """{"item_id":"31","provider":"library","name":"Loose Single","version":"","sort_name":"loose single",""" +
            """"uri":"library://track/31","external_ids":[],"is_playable":true,"media_type":"track","provider_mappings":[],""" +
            """"metadata":{"images":[],"explicit":null},"favorite":false,"duration":180,"artists":[$ARTIST_MAPPING],""" +
            """"album":null,"disc_number":0,"track_number":0,"last_played":0,"position":3,"date_added":null,"audio_metadata":null}"""

    private fun row(itemId: String, provider: String, name: String, subtitle: String?, enabled: Boolean): String {
        val subtitleJson = subtitle?.let { "\"$it\"" } ?: "null"
        return """{"item_id":"$itemId","provider":"$provider","name":"$name","version":"","sort_name":"${name.lowercase()}",""" +
            """"uri":"$provider://$itemId","external_ids":[],"is_playable":false,"media_type":"folder",""" +
            """"path":"$provider://$itemId","image":null,"icon":"mdi-album","items":[],""" +
            """"subtitle":$subtitleJson,"type":"default",""" +
            """"enabled_by_default":$enabled,"supports_provider_filter":false}"""
    }

    val RECOMMENDATIONS: String = listOf(
        row("recently_played", "recommendations", "Recently played", null, true),
        row("forgotten_albums", "recommendations", "Forgotten albums", null, false),
        row("made_for_you", "spotify--abc", "Made for you", "Mixes picked for you", true),
    ).joinToString(",", "[", "]")

    const val FOLDER_ITEM =
        """{"item_id":"mixes","provider":"spotify--abc","name":"More mixes","uri":"spotify--abc://mixes",""" +
            """"media_type":"folder","path":"spotify--abc://mixes","image":null,"is_playable":false}"""

    const val ARTIST_SUMMARY =
        """{"item_id":"5","provider":"library","name":"The Lanterns","version":"","sort_name":"lanterns",""" +
            """"uri":"library://artist/5","external_ids":[],"is_playable":true,"media_type":"artist","available":true,""" +
            """"favorite":false,"provider_mappings":[],"metadata":{"images":[]}}"""

    const val PLAYLIST_SUMMARY =
        """{"item_id":"8","provider":"library","name":"Late Drives","version":"","sort_name":"late drives",""" +
            """"uri":"library://playlist/8","external_ids":[],"is_playable":true,"media_type":"playlist","available":true,""" +
            """"favorite":false,"owner":"dev","is_editable":true,"provider_mappings":[],"metadata":{"images":[]}}"""

    const val RADIO_SUMMARY =
        """{"item_id":"3","provider":"library","name":"Night Radio","version":"","sort_name":"night radio",""" +
            """"uri":"library://radio/3","external_ids":[],"is_playable":true,"media_type":"radio","available":true,""" +
            """"favorite":false,"duration":0,"provider_mappings":[],"metadata":{"images":[]}}"""

    fun playlistTrack(position: Int) =
        """{"item_id":"${100 + position}","provider":"library","name":"Track $position","version":"",""" +
            """"sort_name":"track $position","uri":"library://track/${100 + position}","external_ids":[],"is_playable":true,""" +
            """"media_type":"track","provider_mappings":[],"metadata":{"images":[]},"favorite":false,"duration":200,""" +
            """"artists":[$ARTIST_MAPPING],"album":$ALBUM_MAPPING,"disc_number":1,"track_number":$position,""" +
            """"last_played":0,"position":$position,"date_added":null,"audio_metadata":null}"""

    val SEARCH: String =
        """{"artists":[$ARTIST_SUMMARY],"albums":[$ALBUM_SUMMARY,$ALBUM_MAPPING],"genres":[],""" +
            """"tracks":[${track(2, "Neon Rain")},$TRACK_WITHOUT_ALBUM],"playlists":[$PLAYLIST_SUMMARY],""" +
            """"radio":[$RADIO_SUMMARY],"audiobooks":[],"podcasts":[],"sound_effects":[]}"""
}
