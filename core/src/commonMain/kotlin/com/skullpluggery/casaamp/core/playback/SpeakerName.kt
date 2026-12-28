package com.skullpluggery.casaamp.core.playback

/** The name this device's speaker takes from what was typed, or null when nothing but spaces was typed. */
fun speakerNameOf(input: String): String? = input.trim().ifEmpty { null }

/** What this device's speaker is called: the name Music Assistant shows for it, or the one stored here while it shows none. */
fun ownSpeakerName(shown: String?, stored: String): String = shown?.ifBlank { null } ?: stored
