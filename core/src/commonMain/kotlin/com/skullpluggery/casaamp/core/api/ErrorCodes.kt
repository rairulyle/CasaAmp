package com.skullpluggery.casaamp.core.api

/* Music Assistant's error codes (music_assistant_models/errors.py). */
private const val NOT_FOUND = 2
internal const val INVALID_DATA = 3
internal const val QUEUE_EMPTY = 8
internal const val PLAYER_COMMAND_FAILED = 11
internal const val INVALID_COMMAND = 12

/* What the server answers for an error of its own that has no code, such as settings it does not have. */
internal const val UNKNOWN_ERROR = 999

val MaException.isNotFound: Boolean get() = errorCode == NOT_FOUND
