package com.skullpluggery.casaamp.debug

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.browse.MediaBrowser
import android.media.browse.MediaBrowser.MediaItem
import android.media.session.MediaController
import android.os.Bundle
import android.view.KeyEvent
import com.skullpluggery.casaamp.playback.PlaybackService
import com.skullpluggery.casaamp.playback.playbackLog

private val log = playbackLog("CarProbe")

/* Browses, searches and plays through the media session as Android Auto does, with the platform's own browser, and logs what
   comes back (docs/android-auto.md). */
@SuppressLint("StaticFieldLeak") // It keeps the application's own context.
class CarProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        if (intent.hasExtra("reset")) return forget()
        withBrowser(app) { browser ->
            val controls = MediaController(app, browser.sessionToken).transportControls
            intent.getStringExtra("open")?.let { path -> open(browser, browser.root, path.split('/').filter { it.isNotEmpty() }) { say(it) } }
            intent.getStringExtra("play")?.let { path ->
                val steps = path.split('/')
                open(browser, browser.root, steps.dropLast(1)) { items -> items.firstOrNull { it.name == steps.last() }?.let { controls.playFromMediaId(it.mediaId, null) } ?: log.i { "not there" } }
            }
            intent.getStringExtra("speak")?.let { controls.playFromSearch(it, Bundle.EMPTY) }
            when (intent.getStringExtra("press")) {
                "play" -> controls.play()
                "pause" -> controls.pause()
                "next" -> controls.skipToNext()
                "previous" -> controls.skipToPrevious()
            }
            intent.getStringExtra("custom")?.let { controls.sendCustomAction("com.skullpluggery.casaamp.$it", null) }
            if (intent.hasExtra("key")) {
                listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { MediaController(app, browser.sessionToken).dispatchMediaButtonEvent(KeyEvent(it, intent.getIntExtra("key", 0))) }
            }
            if (intent.hasExtra("player")) sayPlayer(MediaController(app, browser.sessionToken))
        }
    }

    private fun open(browser: MediaBrowser, id: String, path: List<String>, then: (List<MediaItem>) -> Unit) {
        val callback = object : MediaBrowser.SubscriptionCallback() {
            override fun onChildrenLoaded(parentId: String, children: List<MediaItem>) {
                browser.unsubscribe(parentId, this)
                val next = path.firstOrNull() ?: return then(children)
                children.firstOrNull { it.name == next }?.let { open(browser, checkNotNull(it.mediaId), path.drop(1), then) } ?: log.i { "no such place among ${children.size}" }
            }

            override fun onError(parentId: String) {
                log.i { "the list failed" }
                sayPlayer(MediaController(checkNotNull(context), browser.sessionToken))
            }
        }
        browser.unsubscribe(id)
        browser.subscribe(id, callback)
    }

    private fun say(items: List<MediaItem>) {
        log.i { "${items.size} items" }
        items.take(60).forEach { item ->
            val extras = item.description.extras
            log.i {
                "[${extras?.getString("android.media.browse.CONTENT_STYLE_GROUP_TITLE_HINT").orEmpty()}] ${item.name} / ${item.description.subtitle ?: ""} " +
                    "browsable=${item.isBrowsable} playable=${item.isPlayable} style=${extras?.getInt("android.media.browse.CONTENT_STYLE_SINGLE_ITEM_HINT")} " +
                    "art=${item.description.iconUri?.let { uri -> "${uri.scheme}:${sizeOf(uri)}" }}"
            }
        }
    }

    private fun sizeOf(uri: android.net.Uri): Int = runCatching { checkNotNull(checkNotNull(context).contentResolver.openInputStream(uri)).use { it.readBytes().size } }.getOrDefault(-1)

    private fun sayPlayer(controller: MediaController) {
        val state = controller.playbackState
        val metadata = controller.metadata
        log.i {
            "player state=${state?.state} position=${state?.position} title=${metadata?.description?.title} subtitle=${metadata?.description?.subtitle} " +
                "duration=${metadata?.getLong("android.media.metadata.DURATION")} cover=${metadata?.description?.iconBitmap?.width} " +
                "picture=${metadata?.getString("android.media.metadata.ALBUM_ART_URI")?.substringBefore("://")} custom=${state?.customActions?.map { it.name }} error=${state?.errorMessage} resolution=${state?.extras?.getString("android.media.extras.ERROR_RESOLUTION_ACTION_LABEL")}"
        }
    }

    private val MediaItem.name: String get() = description.title?.toString().orEmpty()

    companion object {
        private var context: Context? = null
        private var browser: MediaBrowser? = null

        private fun withBrowser(app: Context, use: (MediaBrowser) -> Unit) {
            context = app
            browser?.takeIf { it.isConnected }?.let { return use(it) }
            val callback = object : MediaBrowser.ConnectionCallback() {
                override fun onConnected() = use(checkNotNull(browser))
                override fun onConnectionFailed() = log.i { "refused" }
            }
            browser = MediaBrowser(app, ComponentName(app, PlaybackService::class.java), callback, null).also { it.connect() }
        }

        private fun forget() {
            browser?.disconnect()
            browser = null
        }
    }
}
