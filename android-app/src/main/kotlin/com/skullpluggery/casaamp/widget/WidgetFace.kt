package com.skullpluggery.casaamp.widget

import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import androidx.annotation.LayoutRes
import androidx.annotation.StringRes
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.playback.Glance
import com.skullpluggery.casaamp.core.playback.GlanceCommand

/* The room each layout needs, in dp. */
enum class WidgetSize(@LayoutRes val layout: Int, val width: Float, val height: Float) {
    ROW(R.layout.widget_row, 250f, 40f),
    CARD(R.layout.widget_card, 250f, 140f),
}

fun widgetSizeFor(height: Int): WidgetSize = WidgetSize.entries.last { it == WidgetSize.ROW || height >= it.height }

enum class WidgetButton(@IdRes val view: Int, val command: GlanceCommand, @DrawableRes val icon: Int, @StringRes val label: Int) {
    PREVIOUS(R.id.widget_previous, GlanceCommand.PREVIOUS, R.drawable.ic_widget_previous, R.string.action_previous),
    PLAY(R.id.widget_play_pause, GlanceCommand.PLAY, R.drawable.ic_widget_play, R.string.action_play),
    STARTING(R.id.widget_play_pause, GlanceCommand.PLAY, R.drawable.ic_widget_starting, R.string.playback_starting),
    PAUSE(R.id.widget_play_pause, GlanceCommand.PAUSE, R.drawable.ic_widget_pause, R.string.action_pause),
    NEXT(R.id.widget_next, GlanceCommand.NEXT, R.drawable.ic_widget_next, R.string.action_next),
}

data class WidgetFace(val title: String, val subtitle: String?, val speaker: String?, val buttons: List<WidgetButton>)

fun widgetFaceOf(track: Glance.Track, size: WidgetSize): WidgetFace {
    val card = size == WidgetSize.CARD
    return WidgetFace(
        title = track.title,
        subtitle = track.subtitle.ifBlank { null },
        speaker = track.speakerName.takeIf { card },
        buttons = listOfNotNull(
            WidgetButton.PREVIOUS.takeIf { card && track.canSkip },
            when {
                track.showsStarting -> WidgetButton.STARTING
                track.isPlaying -> WidgetButton.PAUSE
                else -> WidgetButton.PLAY
            },
            WidgetButton.NEXT.takeIf { track.canSkip },
        ),
    )
}

private const val COMMAND_PREFIX = "com.skullpluggery.casaamp.widget."

fun widgetActionOf(command: GlanceCommand): String = COMMAND_PREFIX + command.name

fun widgetCommandOf(action: String?): GlanceCommand? = GlanceCommand.entries.firstOrNull { widgetActionOf(it) == action }
