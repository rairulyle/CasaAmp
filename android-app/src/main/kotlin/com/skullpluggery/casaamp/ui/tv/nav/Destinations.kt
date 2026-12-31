package com.skullpluggery.casaamp.ui.tv.nav

import androidx.navigation3.runtime.NavKey
import com.skullpluggery.casaamp.core.model.MediaType
import kotlinx.serialization.Serializable

@Serializable
sealed interface Destination : NavKey {
    @Serializable data object Home : Destination
    @Serializable data object Search : Destination
    @Serializable data object Library : Destination
    @Serializable data object Stats : Destination
    @Serializable data object Settings : Destination
    @Serializable data object Accounts : Destination
    @Serializable data object NowPlaying : Destination
    @Serializable data object Licences : Destination
    @Serializable data object Gpl : Destination
    @Serializable data object ApacheLicence : Destination
    @Serializable data object OtherLicences : Destination
    @Serializable data object Diagnostics : Destination
    @Serializable data object ReportProblem : Destination

    /* A page that is one list of its own. */
    sealed interface Listed : Destination {
        val name: String
    }

    @Serializable data class Row(val itemId: String, val provider: String, override val name: String) : Listed

    @Serializable data class Folder(val path: String, override val name: String) : Listed

    @Serializable
    data class Item(
        val mediaType: MediaType,
        val itemId: String,
        val provider: String,
        val name: String,
        val uri: String,
        val artProxyId: String?,
        val totalEpisodes: Int? = null,
    ) : Destination
}
