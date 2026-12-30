package com.skullpluggery.casaamp.car

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.car.CarGroup
import com.skullpluggery.casaamp.core.car.CarItem
import com.skullpluggery.casaamp.core.car.CarNode
import com.skullpluggery.casaamp.core.car.CarSection
import com.skullpluggery.casaamp.core.car.CarTrouble
import com.skullpluggery.casaamp.core.library.LibraryKind

private val LibraryKind.label: Int
    @StringRes get() = when (this) {
        LibraryKind.ARTISTS -> R.string.library_tab_artists
        LibraryKind.ALBUMS -> R.string.library_tab_albums
        LibraryKind.PLAYLISTS -> R.string.library_tab_playlists
        LibraryKind.TRACKS -> R.string.library_tab_tracks
        LibraryKind.RADIO -> R.string.library_tab_radio
        LibraryKind.GENRES -> R.string.library_tab_genres
        LibraryKind.AUDIOBOOKS -> R.string.library_tab_audiobooks
        LibraryKind.PODCASTS -> R.string.library_tab_podcasts
    }

private val LibraryKind.icon: Int
    @DrawableRes get() = when (this) {
        LibraryKind.ARTISTS -> R.drawable.ic_car_artists
        LibraryKind.ALBUMS -> R.drawable.ic_car_albums
        LibraryKind.RADIO -> R.drawable.ic_car_radio
        LibraryKind.AUDIOBOOKS -> R.drawable.ic_car_audiobooks
        LibraryKind.PODCASTS -> R.drawable.ic_car_podcasts
        LibraryKind.PLAYLISTS, LibraryKind.TRACKS, LibraryKind.GENRES -> R.drawable.ic_car_playlists
    }

private val CarGroup.label: Int
    @StringRes get() = when (this) {
        CarGroup.ARTISTS -> R.string.library_tab_artists
        CarGroup.ALBUMS -> R.string.item_albums
        CarGroup.EPS -> R.string.item_eps
        CarGroup.SINGLES -> R.string.item_singles
        CarGroup.TRACKS -> R.string.item_tracks
        CarGroup.POPULAR -> R.string.item_popular
        CarGroup.PLAYLISTS -> R.string.library_tab_playlists
        CarGroup.RADIO -> R.string.library_tab_radio
        CarGroup.AUDIOBOOKS -> R.string.library_tab_audiobooks
        CarGroup.PODCASTS -> R.string.library_tab_podcasts
    }

internal fun Context.nameOf(node: CarNode): String = when (node) {
    CarNode.Root -> getString(R.string.app_name)
    CarNode.Home -> getString(R.string.nav_home)
    CarNode.Library -> getString(R.string.nav_library)
    is CarNode.Kind -> getString(node.kind.label)
    is CarNode.Page -> node.name
    is CarNode.Play -> node.title
}

/* A place of the app's own that starts further on is the rest of a long list. */
internal fun Context.nameOf(item: CarItem): String = item.title ?: if (item.node.isRest) getString(R.string.car_more) else nameOf(item.node)

internal val CarNode.isRest: Boolean get() = this is CarNode.Kind && from > 0 || this is CarNode.Page && from > 0

internal fun Context.nameOf(section: CarSection): String = when (section) {
    is CarSection.Named -> section.name
    is CarSection.Of -> getString(section.group.label)
}

/* Null for what has a picture of its own. */
@DrawableRes
internal fun iconOf(node: CarNode): Int? = when {
    node.isRest -> R.drawable.ic_car_more
    node == CarNode.Home -> R.drawable.ic_car_home
    node == CarNode.Library -> R.drawable.ic_car_library
    node is CarNode.Kind -> node.kind.icon
    else -> null
}

internal val CarTrouble.message: Int
    @StringRes get() = when (this) {
        CarTrouble.SIGNED_OUT -> R.string.car_signed_out
        CarTrouble.NOT_CONNECTED -> R.string.car_not_connected
        CarTrouble.LOCAL_NETWORK_WANTED -> R.string.local_network_wanted
        CarTrouble.NOT_ON_THIS_DEVICE -> R.string.car_not_on_this_device
        CarTrouble.PLAYS_WITH_OTHERS -> R.string.car_plays_with_others
        CarTrouble.PAUSED_WITH_OTHERS -> R.string.car_paused_with_others
        CarTrouble.NOTHING_FOUND -> R.string.car_nothing_found
        CarTrouble.FAILED -> R.string.car_failed
    }

/* Neighbors under one heading, each as tiles or as rows: mixed ones are tiles. */
internal data class CarBlock(val heading: String?, val items: List<CarItem>, val tiles: Boolean)

internal fun blocksOf(items: List<CarItem>, headingOf: (CarItem) -> String?): List<CarBlock> =
    items.fold(emptyList<CarBlock>()) { blocks, item ->
        val last = blocks.lastOrNull()
        val heading = headingOf(item)
        val joins = last != null && last.heading == heading && (heading != null || last.tiles == item.isTile)
        if (joins) blocks.dropLast(1) + last.copy(items = last.items + item, tiles = last.tiles || item.isTile) else blocks + CarBlock(heading, listOf(item), item.isTile)
    }

internal fun Context.blocksOf(items: List<CarItem>): List<CarBlock> = blocksOf(items) { item -> item.section?.let { nameOf(it) } }
