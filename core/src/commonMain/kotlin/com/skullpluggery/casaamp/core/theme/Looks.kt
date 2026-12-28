package com.skullpluggery.casaamp.core.theme

/* The viewer's choices in Settings, each on its own: where the colours of the whole app come from, and how each part of
   it is laid out. */

/* DYNAMIC: the artwork in view. OLED_BLACK: black and greys, with only the accent from the artwork. */
enum class ColorSource { DYNAMIC, OLED_BLACK }

enum class HomeLook { STANDARD }

/* COVER: the artwork, melting into the backdrop. VINYL: a record on a turntable. */
enum class NowPlayingLook { COVER, VINYL }

enum class LibraryLook { STANDARD }
