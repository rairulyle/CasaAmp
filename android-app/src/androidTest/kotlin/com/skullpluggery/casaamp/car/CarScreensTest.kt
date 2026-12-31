package com.skullpluggery.casaamp.car

import androidx.car.app.model.GridSection
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.RowSection
import androidx.car.app.model.SectionedItemTemplate
import androidx.car.app.model.TabTemplate
import androidx.car.app.testing.ScreenController
import androidx.car.app.testing.TestCarContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.skullpluggery.casaamp.core.car.CarGroup
import com.skullpluggery.casaamp.core.car.CarItem
import com.skullpluggery.casaamp.core.car.CarNode
import com.skullpluggery.casaamp.core.car.CarSection
import com.skullpluggery.casaamp.core.car.CarTrouble
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.model.MediaImage
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.library.LibraryMembers
import org.koin.core.context.GlobalContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/* The templates check what they are given when they are built, by rules that only show there. */
class CarScreensTest {
    private val koin = GlobalContext.get()
    private val owner = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
    }

    private fun <T> withApp(block: (CarApp) -> T): T {
        var result: Result<T>? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            result = runCatching {
                owner.lifecycle.currentState = Lifecycle.State.RESUMED
                block(CarApp(TestCarContext.createCarContext(ApplicationProvider.getApplicationContext()), owner, koin.get(), koin.get(), koin.get(), koin.get(), koin.get<LibraryMembers>().changes))
            }
        }
        return checkNotNull(result).getOrThrow()
    }

    private fun page(type: MediaType, name: String, section: CarSection? = null) =
        CarItem(CarNode.Page(type, name, "library", "library://x/$name", name), name, "Someone", MediaImage(path = "cover", proxyId = "abc"), section)

    private fun track(name: String, section: CarSection? = null) = CarItem(CarNode.Play("library://track/$name", MediaType.TRACK, name), name, section = section)

    private fun sectionsOf(vararg items: CarItem) =
        withApp { it.templateOf(CarList.Ready(items.toList()), header = null, retry = {}) {} }.let { assertIs<SectionedItemTemplate>(it).sections }

    @Test
    fun shelvesAreTilesAndTracksAreRows() {
        val sections = sectionsOf(
            page(MediaType.ALBUM, "Slow Comet", CarSection.Named("Recently played")), track("Neon Rain", CarSection.Named("Recently played")),
            track("", CarSection.Of(CarGroup.POPULAR)), page(MediaType.ARTIST, "Hollin Vey", CarSection.Of(CarGroup.ARTISTS)),
        )
        assertEquals(listOf(true, false, true), sections.map { it is GridSection })
        assertEquals(listOf("Recently played", "Popular", "Artists"), sections.map { it.title.toString() })
        assertEquals(GridSection.ITEM_IMAGE_SHAPE_CIRCLE, assertIs<GridSection>(sections.last()).itemImageShape)
    }

    @Test
    fun aLongListAnEmptyOneAndAFailedOneCanBeShown() {
        val long = List(100) { page(MediaType.ALBUM, "Album $it") } + CarItem(CarNode.Kind(LibraryKind.ALBUMS, from = 100))
        assertEquals(2, sectionsOf(*long.toTypedArray()).size)
        assertEquals(1, sectionsOf().size)
        CarTrouble.entries.forEach { trouble ->
            val template = withApp { it.templateOf(CarList.Failed(trouble), header = null, retry = {}) {} }
            assertIs<RowSection>(assertIs<SectionedItemTemplate>(template).sections.single())
        }
    }

    @Test
    fun theFirstScreenOpens() {
        val template = withApp { app -> ScreenController(CarTabsScreen(app)).moveToState(Lifecycle.State.RESUMED).let { CarTabsScreen(app).onGetTemplate() } }
        if (koin.get<MaSession>().state.value is SessionState.SignedOut) assertIs<MessageTemplate>(template) else assertTrue(assertIs<TabTemplate>(template).isLoading)
    }

    @Test
    fun thePlayerTheLyricsAndTheSearchCanBeShown() = withApp { app ->
        listOf(CarNowPlayingScreen(app), CarLyricsScreen(app), CarSearchScreen(app), CarListScreen(app, CarNode.Home, "")).forEach { it.onGetTemplate() }
    }
}
