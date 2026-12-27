package com.skullpluggery.casaamp.ui.tv.search

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType

/* A search asked for from outside the Search screen, which opens for it. */
sealed interface SearchRequest {
    data object Field : SearchRequest
    data object Voice : SearchRequest
}

@Stable
class SearchRequests {
    var pending by mutableStateOf<SearchRequest?>(null)
}

enum class SearchKeyUse { NotOurs, Open, Swallow }

/* The Assistant keys (KEYCODE_ASSIST, KEYCODE_VOICE_ASSIST) never reach an app. The search key does, and left
   unhandled its release opens the system's assistant, so all of the press is taken. */
fun searchKeyUse(key: Key, type: KeyEventType, repeats: Int): SearchKeyUse = when {
    key != Key.Search -> SearchKeyUse.NotOurs
    type == KeyEventType.KeyDown && repeats == 0 -> SearchKeyUse.Open
    else -> SearchKeyUse.Swallow
}
