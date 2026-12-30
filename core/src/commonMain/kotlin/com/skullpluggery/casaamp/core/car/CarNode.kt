package com.skullpluggery.casaamp.core.car

import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.image.Placeholder
import com.skullpluggery.casaamp.core.image.placeholderOf
import com.skullpluggery.casaamp.core.model.MediaImage
import com.skullpluggery.casaamp.core.model.MediaType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/* Not the default, "type", which is a field of some places. */
private val ids = Json { classDiscriminator = "at" }

/* A place in what the car shows, or something to play there. A car keeps only its id and may ask for it after the app was
   started anew, so the id holds all that is needed to open or play it. */
@Serializable
sealed interface CarNode {
    /* What a car lists: everything but `Play`. */
    sealed interface Folder : CarNode

    @Serializable
    @SerialName("root")
    data object Root : Folder

    @Serializable
    @SerialName("home")
    data object Home : Folder

    @Serializable
    @SerialName("library")
    data object Library : Folder

    @Serializable
    @SerialName("kind")
    data class Kind(val kind: LibraryKind, val from: Int = 0) : Folder

    @Serializable
    @SerialName("page")
    data class Page(val type: MediaType, val itemId: String, val provider: String, val uri: String, val name: String, val from: Int = 0) : Folder

    /* `page` is the one it is listed on, whose rest plays after it. */
    @Serializable
    @SerialName("play")
    data class Play(val uri: String, val type: MediaType, val title: String, val byline: String = "", val page: Page? = null) : CarNode

    val id: String get() = ids.encodeToString(serializer(), this)

    companion object {
        fun of(id: String): CarNode? = runCatching { ids.decodeFromString(serializer(), id) }.getOrNull()
    }
}

/* The heading items stand under. */
sealed interface CarSection {
    data class Named(val name: String) : CarSection
    data class Of(val group: CarGroup) : CarSection
}

enum class CarGroup { ARTISTS, ALBUMS, EPS, SINGLES, TRACKS, POPULAR, PLAYLISTS, RADIO, AUDIOBOOKS, PODCASTS }

/* `title` is null for the app's own places, which it names in the user's language, and for the way to the rest of a long list. */
data class CarItem(
    val node: CarNode,
    val title: String? = null,
    val subtitle: String = "",
    val image: MediaImage? = null,
    val section: CarSection? = null,
) {
    val placeholder: Placeholder
        get() = placeholderOf(
            when (node) {
                is CarNode.Page -> node.type
                is CarNode.Play -> node.type
                else -> null
            },
        )

    /* Known by its picture, so shown as a tile; what is known by its name is a row. */
    val isTile: Boolean
        get() = when (node) {
            is CarNode.Page -> title != null
            is CarNode.Play -> node.type != MediaType.TRACK && node.type != MediaType.PODCAST_EPISODE
            else -> false
        }
}

/* No more than four fit in a car, and each may only be opened, not played. Playlists are what is mostly started on the road,
   so they are one press away; the library has them as well, beside everything else. */
val carTabs: List<CarNode.Folder> = listOf(CarNode.Home, CarNode.Kind(LibraryKind.PLAYLISTS), CarNode.Library)
