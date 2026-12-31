package com.skullpluggery.casaamp.ui.tv.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.PagedList
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.ScreenMessage
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.previewShelfItems
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme

@Composable
fun RowScreen(title: String, page: PagedList.State<MediaItem>, baseUrl: String, onLoadMore: () -> Unit, onItem: (MediaItem) -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = title,
            style = CasaType.screenTitle,
            color = CasaTheme.colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = CasaSpace.control, top = ScrollRoom, end = CasaSpace.control),
        )
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                page.items.isNotEmpty() ->
                    CardGrid(page, openAt = 0, baseUrl = baseUrl, paging = Paging(more = onLoadMore, before = {}, toTop = {}), onItem = onItem)
                page.failed -> ScreenMessage(stringResource(R.string.home_failed)) {
                    CasaPill(text = stringResource(R.string.action_retry), onClick = onLoadMore)
                }
                page.endReached -> ScreenMessage(stringResource(R.string.browse_empty))
                else -> SkeletonGrid(CasaTheme.shapes.card)
            }
        }
    }
}

@Composable
private fun RowPreview(page: PagedList.State<MediaItem>) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
            RowScreen(title = "Recently played", page = page, baseUrl = "", onLoadMore = {}, onItem = {})
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun RowReadyPreview() = RowPreview(PagedList.State(previewShelfItems, endReached = true))

@Preview(device = "id:tv_1080p")
@Composable
private fun RowLoadingPreview() = RowPreview(PagedList.State(loading = true))

@Preview(device = "id:tv_1080p")
@Composable
private fun RowFailedPreview() = RowPreview(PagedList.State(failed = true))
