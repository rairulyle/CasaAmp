package com.skullpluggery.casaamp.core.car

import com.skullpluggery.casaamp.core.library.LibraryChange
import com.skullpluggery.casaamp.core.library.Outdated
import com.skullpluggery.casaamp.core.library.SortOrder
import com.skullpluggery.casaamp.core.library.changesPageOf
import com.skullpluggery.casaamp.core.library.outdates
import com.skullpluggery.casaamp.core.model.MediaItem

/** Whether what a car lists at `node` has to be read again. What was only played changes nothing there: a car minds a list that
 *  is another one after every song. */
fun LibraryChange.outdates(node: CarNode.Folder): Outdated = when {
    this is LibraryChange.Played || this is LibraryChange.Recommended || this is LibraryChange.Liked -> Outdated.NO
    node is CarNode.Kind -> outdates(node.kind, loaded = emptyList(), SortOrder.NAME_A_TO_Z, likedOnly = false)
    node is CarNode.Page ->
        if (changesPageOf(MediaItem(node.itemId, node.provider, node.name, uri = node.uri, mediaType = node.type))) Outdated.YES else Outdated.NO
    node == CarNode.Root || outdated.isEmpty() -> Outdated.NO
    else -> Outdated.YES
}
