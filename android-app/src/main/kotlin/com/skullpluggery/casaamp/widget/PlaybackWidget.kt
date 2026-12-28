package com.skullpluggery.casaamp.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.skullpluggery.casaamp.core.playback.Glances
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class PlaybackWidget : AppWidgetProvider(), KoinComponent {
    private val glances: Glances by inject()
    private val widgets: PlaybackWidgets by inject()
    private val appScope: CoroutineScope by inject()

    override fun onReceive(context: Context, intent: Intent) {
        val command = widgetCommandOf(intent.action) ?: return super.onReceive(context, intent)
        whileReceiving { glances.press(command) }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = whileReceiving { widgets.refresh() }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        whileReceiving { widgets.resized() }

    /* The system may stop the app as soon as a broadcast is done with. */
    private fun whileReceiving(work: suspend () -> Unit) {
        val receiving = goAsync()
        appScope.launch {
            try {
                work()
            } finally {
                receiving.finish()
            }
        }
    }
}
