/*
 * Contains parts adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music),
 * licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026.
 */
package com.skullpluggery.casaamp.car

import androidx.annotation.DrawableRes
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridSection
import androidx.car.app.model.Header
import androidx.car.app.model.Row
import androidx.car.app.model.RowSection
import androidx.car.app.model.SectionedItemTemplate
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.car.CarItem
import com.skullpluggery.casaamp.core.car.CarNode
import com.skullpluggery.casaamp.core.car.CarTrouble
import com.skullpluggery.casaamp.core.car.CarTroubleException
import com.skullpluggery.casaamp.core.car.outdates
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.library.followLibrary
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.session.baseUrl
import com.skullpluggery.casaamp.core.session.newConnections
import com.skullpluggery.casaamp.ui.common.drawable
import kotlinx.coroutines.launch

/* The car takes no row without a title. */
private const val NAMELESS = "–"

private val shuffled = setOf(MediaType.ALBUM, MediaType.PLAYLIST, MediaType.ARTIST)

internal sealed interface CarList {
    data object Loading : CarList
    data class Ready(val items: List<CarItem>) : CarList
    data class Failed(val trouble: CarTrouble) : CarList
}

internal suspend fun CarApp.listOf(node: CarNode.Folder): CarList = try {
    CarList.Ready(playback.children(node))
} catch (e: CarTroubleException) {
    CarList.Failed(e.trouble)
}

internal fun CarApp.icon(@DrawableRes id: Int): CarIcon = CarIcon.Builder(IconCompat.createWithResource(carContext, id)).build()

private fun CarApp.coverOf(item: CarItem): CarIcon {
    val url = artworkUrl(session.state.value.baseUrl, item.image, ArtSize.S512) ?: return icon(iconOf(item.node) ?: item.placeholder.drawable)
    return CarIcon.Builder(IconCompat.createWithContentUri(CarArtProvider.uriOf(carContext, url, rounded = true))).build()
}

internal fun CarApp.pick(item: CarItem) = when (val node = item.node) {
    is CarNode.Play -> play(node)
    is CarNode.Folder -> open(node, carContext.nameOf(node))
}

internal fun CarApp.rowOf(item: CarItem, pick: () -> Unit = { pick(item) }): Row = Row.Builder()
    .setTitle(carContext.nameOf(item).ifBlank { NAMELESS })
    .apply { if (item.subtitle.isNotBlank()) addText(item.subtitle) }
    .apply { iconOf(item.node)?.let { setImage(icon(it), Row.IMAGE_TYPE_ICON) } ?: setImage(coverOf(item), Row.IMAGE_TYPE_LARGE) }
    .setBrowsable(item.node is CarNode.Folder)
    .setOnClickListener(pick)
    .build()

private fun CarApp.tileOf(item: CarItem): GridItem = GridItem.Builder()
    .setTitle(carContext.nameOf(item).ifBlank { NAMELESS })
    .apply { if (item.subtitle.isNotBlank()) setText(item.subtitle) }
    .setImage(coverOf(item), GridItem.IMAGE_TYPE_LARGE)
    .setOnClickListener { pick(item) }
    .build()

private fun CarBlock.isOfArtists() = items.all { (it.node as? CarNode.Page)?.type == MediaType.ARTIST }

/* `retry` reads the list again, and `rest` opens what a long one goes on with. */
internal fun CarApp.templateOf(list: CarList, header: Header?, before: List<Row> = emptyList(), retry: () -> Unit, rest: (CarNode.Folder) -> Unit): Template {
    val template = SectionedItemTemplate.Builder().apply { if (header != null) setHeader(header) }
    when (list) {
        CarList.Loading -> return template.setLoading(true).build()
        is CarList.Failed -> template.addSection(RowSection.Builder().addItem(retryRow(list.trouble, retry)).build())
        is CarList.Ready -> {
            if (before.isNotEmpty()) template.addSection(RowSection.Builder().setItems(before).build())
            val blocks = carContext.blocksOf(list.items)
            blocks.forEach { block ->
                val section = if (block.tiles) {
                    GridSection.Builder().setItemSize(GridSection.ITEM_SIZE_LARGE)
                        .setItems(block.items.take(tileLimit).map(::tileOf))
                        .apply { if (block.isOfArtists()) setItemImageShape(GridSection.ITEM_IMAGE_SHAPE_CIRCLE) }
                        .apply { block.heading?.let(::setTitle) }
                        .build()
                } else {
                    RowSection.Builder()
                        .setItems(block.items.take(rowLimit).map { item -> if (item.node.isRest) rowOf(item) { rest(item.node as CarNode.Folder) } else rowOf(item) })
                        .apply { block.heading?.let(::setTitle) }
                        .build()
                }
                template.addSection(section)
            }
            if (blocks.isEmpty() && before.isEmpty()) template.addSection(RowSection.Builder().setNoItemsMessage(carContext.getString(R.string.car_empty)).build())
        }
    }
    return template.addAction(playerButton()).build()
}

private fun CarApp.retryRow(trouble: CarTrouble, retry: () -> Unit): Row = Row.Builder()
    .setTitle(carContext.getString(trouble.message))
    .addText(carContext.getString(R.string.car_try_again))
    .setImage(icon(R.drawable.ic_car_alert), Row.IMAGE_TYPE_ICON)
    .setOnClickListener(retry)
    .build()

private fun CarApp.playerButton(): Action = Action.Builder(Action.MEDIA_PLAYBACK).setOnClickListener { showNowPlaying() }.build()

/* A list on a screen of its own. */
internal class CarListScreen(
    private val app: CarApp,
    private val node: CarNode.Folder,
    private val title: String,
    private var list: CarList = CarList.Loading,
) : Screen(app.carContext) {
    /* What was read anew, until this is the screen that shows. */
    private var newer: CarList.Ready? = null

    init {
        if (list == CarList.Loading) load()
        lifecycleScope.launch { followLibrary(app.changes, app.session.state.newConnections(), { it.outdates(node) }, ::readAgain) }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                lifecycleScope.launch { showNewer() }
            }
        })
    }

    private suspend fun readAgain() {
        newer = (app.listOf(node) as? CarList.Ready)?.takeIf { it != list } ?: return
        showNewer()
    }

    private fun showNewer() = newer?.let { app.replace(this, CarListScreen(app, node, title, it)) }

    private fun load() {
        lifecycleScope.launch {
            list = app.listOf(node)
            invalidate()
        }
    }

    override fun onGetTemplate(): Template {
        val header = Header.Builder().setStartHeaderAction(Action.BACK).setTitle(title.ifBlank { NAMELESS })
        val page = (node as? CarNode.Page)?.takeIf { it.type in shuffled && (list as? CarList.Ready)?.items?.isNotEmpty() == true }
        if (page != null) header.addEndHeaderAction(shuffle(page))
        return app.templateOf(list, header.build(), retry = ::load) { app.replace(this, CarListScreen(app, it, title)) }
    }

    private fun shuffle(page: CarNode.Page): Action = Action.Builder()
        .setIcon(app.icon(R.drawable.ic_car_shuffle))
        .setTitle(carContext.getString(R.string.action_shuffle))
        .setOnClickListener { app.play(page, shuffled = true) }
        .build()
}
