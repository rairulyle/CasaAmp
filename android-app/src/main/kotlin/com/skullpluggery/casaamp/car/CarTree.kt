package com.skullpluggery.casaamp.car

import android.app.SearchManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.car.CarAsk
import com.skullpluggery.casaamp.core.car.CarItem
import com.skullpluggery.casaamp.core.car.CarNode
import com.skullpluggery.casaamp.core.car.CarTrouble
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.model.MediaType
import kotlin.math.min

/* Cars ask for a list without pages, which comes as one page as long as can be. */
internal fun <T> List<T>.pageOf(page: Int, pageSize: Int): List<T> {
    val from = page.toLong() * pageSize
    return if (from !in 0..<size) emptyList() else subList(from.toInt(), min(from + pageSize, size.toLong()).toInt())
}

private val heardKinds = mapOf(
    MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE to (MediaType.ARTIST to MediaStore.EXTRA_MEDIA_ARTIST),
    MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE to (MediaType.ALBUM to MediaStore.EXTRA_MEDIA_ALBUM),
    MediaStore.Audio.Media.ENTRY_CONTENT_TYPE to (MediaType.TRACK to null),
    @Suppress("DEPRECATION") MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE to (MediaType.PLAYLIST to "android.intent.extra.playlist"),
    "vnd.android.cursor.item/radio" to (MediaType.RADIO to null),
)

/* An assistant says in `extra` what kind of thing it heard, and the name of that alone; the query has every word. */
internal fun spokenAsk(query: String, extra: (String) -> String?): CarAsk.Spoken {
    val (wanted, nameKey) = heardKinds[extra(MediaStore.EXTRA_MEDIA_FOCUS)] ?: return CarAsk.Spoken(query)
    return CarAsk.Spoken(nameKey?.let(extra)?.takeIf { it.isNotBlank() } ?: query, wanted)
}

/* Null for an item that is not from this app. */
internal fun askOf(item: MediaItem, ids: CarIds): CarAsk? {
    val request = item.requestMetadata
    val query = request.searchQuery ?: request.extras?.getString(SearchManager.QUERY)
    return if (query != null) spokenAsk(query) { request.extras?.getString(it) } else ids.nodeOf(item.mediaId)?.let { CarAsk.Item(it) }
}

private val CarNode.mediaType: Int?
    get() = when (this) {
        is CarNode.Play -> when (type) {
            MediaType.RADIO -> MediaMetadata.MEDIA_TYPE_RADIO_STATION
            MediaType.AUDIOBOOK -> MediaMetadata.MEDIA_TYPE_AUDIO_BOOK
            MediaType.PODCAST_EPISODE -> MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE
            else -> MediaMetadata.MEDIA_TYPE_MUSIC
        }
        is CarNode.Page -> when (type) {
            MediaType.ARTIST -> MediaMetadata.MEDIA_TYPE_ARTIST
            MediaType.ALBUM -> MediaMetadata.MEDIA_TYPE_ALBUM
            MediaType.PLAYLIST -> MediaMetadata.MEDIA_TYPE_PLAYLIST
            MediaType.PODCAST -> MediaMetadata.MEDIA_TYPE_PODCAST
            MediaType.GENRE -> MediaMetadata.MEDIA_TYPE_GENRE
            else -> null
        }
        else -> null
    }

/* What a car lists, as the browse tree of the media session gives it. */
@OptIn(UnstableApi::class)
internal class CarTree(private val context: Context, private val ids: CarIds, private val baseUrl: () -> String) {
    fun root(): MediaItem = item(CarNode.Root, context.nameOf(CarNode.Root), extras = styles())

    fun itemOf(node: CarNode): MediaItem = item(node, context.nameOf(node), iconOf(node)?.let(::resource))

    fun itemsOf(items: List<CarItem>): List<MediaItem> = context.blocksOf(items).flatMap { block -> block.items.map { itemOf(it, block.heading, block.tiles) } }

    private fun itemOf(item: CarItem, heading: String?, tile: Boolean): MediaItem = item(
        node = item.node,
        title = context.nameOf(item),
        art = iconOf(item.node)?.let(::resource) ?: artworkUrl(baseUrl(), item.image, ArtSize.S512)?.let { CarArtProvider.uriOf(context, it) },
        subtitle = item.subtitle,
        extras = Bundle().apply {
            if (heading != null) putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, heading)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_SINGLE_ITEM, styleOf(item, tile))
        },
    )

    /* In place of a list that could not be read: opening it reads that list again. */
    fun retryItem(node: CarNode, trouble: CarTrouble): MediaItem =
        item(node, context.getString(trouble.message), resource(R.drawable.ic_car_alert), context.getString(R.string.car_try_again))

    private fun styleOf(item: CarItem, tile: Boolean) = when {
        tile -> MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
        iconOf(item.node) != null -> MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM
        else -> MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
    }

    fun styles() = Bundle().apply {
        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM)
        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
    }

    private fun resource(id: Int): Uri =
        Uri.Builder().scheme("android.resource").authority(context.packageName).appendPath("drawable").appendPath(context.resources.getResourceEntryName(id)).build()

    private fun item(node: CarNode, title: String, art: Uri? = null, subtitle: String = "", extras: Bundle = Bundle.EMPTY): MediaItem = MediaItem.Builder()
        .setMediaId(ids.idOf(node))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle.ifEmpty { null })
                .setArtworkUri(art)
                .setMediaType(node.mediaType ?: MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .setIsBrowsable(node is CarNode.Folder)
                .setIsPlayable(node is CarNode.Play)
                .setExtras(extras)
                .build(),
        )
        .build()
}
