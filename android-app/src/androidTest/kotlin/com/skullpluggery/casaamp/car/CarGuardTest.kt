package com.skullpluggery.casaamp.car

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.Process
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ControllerInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.skullpluggery.casaamp.playback.SessionTrack
import com.skullpluggery.casaamp.playback.metadataOf
import kotlinx.coroutines.MainScope
import org.koin.core.context.GlobalContext
import java.io.FileNotFoundException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private const val SOMEONE = 19_999

/* The service and the provider of covers are open to every app on the device. */
class CarGuardTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val koin = GlobalContext.get()

    private object NoPlayer : SimpleBasePlayer(Looper.getMainLooper()) {
        override fun getState(): State = State.Builder().build()
    }

    private fun isLetIn(name: String, uid: Int, trusted: Boolean): Boolean {
        var letIn = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val ids = koin.get<CarIds>()
            val session = MediaSession.Builder(context, NoPlayer).setId("guard").build()
            val callback = CarSessionCallback(context, koin.get(), CarTree(context, ids) { "" }, ids, { false }, {}, MainScope())
            letIn = callback.onConnectAsync(session, ControllerInfo.createTestOnlyControllerInfo(name, 1, uid, 1, 1, trusted, Bundle.EMPTY, true)).get().isAccepted
            session.release()
        }
        return letIn
    }

    @Test
    fun onlyAnAppThatMayControlMediaIsLetIn() {
        assertEquals(false, isLetIn("com.example.other", SOMEONE, trusted = false))
        assertEquals(false, isLetIn(ANDROID_AUTO, SOMEONE, trusted = false), "a name that is not its own")
        assertEquals(true, isLetIn("com.example.other", SOMEONE, trusted = true))
        assertEquals(true, isLetIn(context.packageName, Process.myUid(), trusted = true))
    }

    @Test
    fun thePlayersOwnPictureDoesNotNameTheServer() {
        val address = "https://music.example.com/imageproxy/abc?size=512"
        val metadata = metadataOf(SessionTrack("1", "Neon Rain", "The Lanterns", address, 200_000)) { CarArtProvider.uriOf(context, it) }
        assertEquals("content", metadata.artworkUri?.scheme)
        assertEquals(address, CarArtProvider.addressOf(checkNotNull(metadata.artworkUri)))
        assertEquals(false, metadata.toBundle().toString().contains("music.example.com"))
    }

    @Test
    fun aCoverIsFoundOnlyByTheNameItWasGiven() {
        val address = "https://music.example.com/imageproxy/abc?size=512"
        val given = CarArtProvider.uriOf(context, address)
        assertEquals(address, CarArtProvider.addressOf(given))
        assertEquals(false, given.toString().contains("music.example.com"))
        val base = "content://${context.packageName}.covers"
        listOf("$base/plain/unknown", "$base/plain/${Uri.encode(address)}", "$base/", base, "$given/x").forEach { uri ->
            assertFailsWith<FileNotFoundException>(uri) { context.contentResolver.openInputStream(Uri.parse(uri)) }
        }
    }
}
