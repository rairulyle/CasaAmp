package com.skullpluggery.casaamp.core.playback

/** The name this device's speaker takes from what was typed, or null when nothing but spaces was typed. */
fun speakerNameOf(input: String): String? = input.trim().ifEmpty { null }
