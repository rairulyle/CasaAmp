package com.skullpluggery.casaamp.ui.tv.nav

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
sealed interface Destination : NavKey {
    @Serializable data object Home : Destination
    @Serializable data object Settings : Destination
    @Serializable data object NowPlaying : Destination
}
