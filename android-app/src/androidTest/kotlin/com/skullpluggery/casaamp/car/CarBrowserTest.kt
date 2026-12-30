package com.skullpluggery.casaamp.car

import android.content.ComponentName
import android.content.Context
import android.media.browse.MediaBrowser
import android.media.browse.MediaBrowser.MediaItem
import android.media.session.MediaController
import android.media.session.PlaybackState
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.car.carTabs
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.playback.PlaybackService
import org.junit.Assume.assumeTrue
import org.koin.core.context.GlobalContext
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/* A car is a platform media browser: this is what one sees of an app nobody is signed in to. */
class CarBrowserTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val ids = GlobalContext.get().get<CarIds>()
    private val connected = CompletableFuture<Boolean>()
    private lateinit var browser: MediaBrowser

    private fun onMain(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    @BeforeTest
    fun connect() {
        assumeTrue(GlobalContext.get().get<MaSession>().state.value is SessionState.SignedOut)
        val callback = object : MediaBrowser.ConnectionCallback() {
            override fun onConnected() = connected.complete(true).let {}
            override fun onConnectionFailed() = connected.complete(false).let {}
        }
        onMain {
            browser = MediaBrowser(context, ComponentName(context, PlaybackService::class.java), callback, null)
            browser.connect()
        }
        assertTrue(connected.get(10, TimeUnit.SECONDS))
    }

    @AfterTest
    fun disconnect() = onMain { if (::browser.isInitialized) browser.disconnect() }

    /* Null for a list that failed. */
    private fun childrenOf(id: String): List<MediaItem>? {
        val loaded = CompletableFuture<List<MediaItem>?>()
        onMain {
            browser.subscribe(id, object : MediaBrowser.SubscriptionCallback() {
                override fun onChildrenLoaded(parentId: String, children: List<MediaItem>) = loaded.complete(children).let {}
                override fun onError(parentId: String) = loaded.complete(null).let {}
            })
        }
        return loaded.get(10, TimeUnit.SECONDS)
    }

    @Test
    fun theRootHasTheTabs() {
        val tabs = childrenOf(browser.root).orEmpty()
        assertEquals(carTabs, tabs.map { ids.nodeOf(checkNotNull(it.mediaId)) })
        assertTrue(tabs.all { it.isBrowsable && !it.isPlayable && it.description.iconUri != null })
    }

    @Test
    fun signedOutTheCarSaysWhatToDo() {
        assertNull(childrenOf(ids.idOf(carTabs.first())))
        val controller = MediaController(context, browser.sessionToken)
        /* The system hands the state on a moment after the list. */
        val state = generateSequence { controller.playbackState }.take(20).onEach { if (it.state != PlaybackState.STATE_ERROR) Thread.sleep(100) }
            .firstOrNull { it.state == PlaybackState.STATE_ERROR }
        assertEquals(PlaybackState.STATE_ERROR, state?.state)
        assertEquals(context.getString(R.string.car_signed_out), state?.errorMessage)
        assertEquals(context.getString(R.string.car_open_app), state?.extras?.getString("android.media.extras.ERROR_RESOLUTION_ACTION_LABEL"))
    }
}
