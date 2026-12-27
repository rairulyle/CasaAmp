package com.skullpluggery.casaamp.ui.tv.item

import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.ArtistTracksKind
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.ui.common.Loadable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private val someTracks = Loadable.Ready(listOf(MediaItem(itemId = "t1", name = "t1", mediaType = MediaType.TRACK)))

class ArtistTracksTitleTest {
    @Test fun titledOnlyOnceTheKindIsKnown() {
        assertNull(artistTracksTitleOf(null, Loadable.Loading))
        assertNull(artistTracksTitleOf(null, someTracks))
        assertEquals(R.string.item_popular, artistTracksTitleOf(ArtistTracksKind.POPULAR, someTracks))
        assertEquals(R.string.item_tracks, artistTracksTitleOf(ArtistTracksKind.ARTIST, someTracks))
    }

    @Test fun aFailedOrEmptyListIsNotTitled() {
        assertNull(artistTracksTitleOf(null, Loadable.Failed))
        assertNull(artistTracksTitleOf(ArtistTracksKind.POPULAR, Loadable.Failed))
        assertNull(artistTracksTitleOf(ArtistTracksKind.POPULAR, Loadable.Loading))
        assertNull(artistTracksTitleOf(ArtistTracksKind.ARTIST, Loadable.Ready(emptyList())))
    }
}
