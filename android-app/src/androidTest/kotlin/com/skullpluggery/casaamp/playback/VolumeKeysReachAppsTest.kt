package com.skullpluggery.casaamp.playback

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.view.KeyEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.skullpluggery.casaamp.MainActivity
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.ui.common.volumeKeysReachApps
import org.junit.Assume.assumeTrue
import org.koin.core.context.GlobalContext
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals

/* Nobody is signed in, so the app leaves the key to the system, which has a session that plays elsewhere to give it to. */
class VolumeKeysReachAppsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun whetherTheKeysReachASessionIsAsTheAppSays() {
        assumeTrue(GlobalContext.get().get<MaSession>().state.value is SessionState.SignedOut)
        val heard = LinkedBlockingQueue<Int>()
        lateinit var session: MediaSession
        instrumentation.runOnMainSync {
            session = MediaSession(context, "volume").apply {
                /* Without one the system's calls to the volume provider are dropped. */
                setCallback(object : MediaSession.Callback() {})
                setPlaybackToRemote(object : VolumeProvider(VOLUME_CONTROL_ABSOLUTE, 100, 50) {
                    override fun onAdjustVolume(direction: Int) {
                        if (direction != 0) heard.add(direction)
                    }
                })
                setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1f).build())
                isActive = true
            }
        }
        try {
            ActivityScenario.launch<Activity>(Intent(context, MainActivity::class.java)).use {
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_VOLUME_UP)
                assertEquals(volumeKeysReachApps(context), heard.poll(3, TimeUnit.SECONDS) != null)
            }
        } finally {
            session.release()
        }
    }
}
