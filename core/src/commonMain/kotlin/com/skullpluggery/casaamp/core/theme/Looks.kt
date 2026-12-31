package com.skullpluggery.casaamp.core.theme

/* The viewer's choices in Settings, each on its own: where the colours of the whole app come from, and how each part of
   it is laid out. */

/* DYNAMIC: the artwork in view. OLED_BLACK: black, white and grays, where only the pictures themselves have a color. */
enum class ColorSource { DYNAMIC, OLED_BLACK }

enum class HomeLook { STANDARD }

/* COVER: the artwork, melting into the backdrop. VINYL: a record on a turntable. */
enum class NowPlayingLook { COVER, VINYL }

/* How synced lyrics look and move from line to line (`LyricsStyle`). */
enum class LyricsLook { CLASSIC, CASCADE, SPOTLIGHT, BOUNCE }

enum class LibraryLook { STANDARD }
