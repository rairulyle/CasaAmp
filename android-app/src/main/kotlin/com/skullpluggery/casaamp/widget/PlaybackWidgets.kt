package com.skullpluggery.casaamp.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Paint
import android.os.Build
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.IdRes
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.transformations
import coil3.size.Scale
import coil3.toBitmap
import coil3.transform.RoundedCornersTransformation
import com.skullpluggery.casaamp.MainActivity
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.image.Placeholder
import com.skullpluggery.casaamp.core.playback.Glance
import com.skullpluggery.casaamp.theme.PLACEHOLDER_ICON
import com.skullpluggery.casaamp.ui.common.drawable
import com.skullpluggery.casaamp.ui.tv.nav.ACTION_OPEN_NOW_PLAYING
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

private const val COVER_PX = 384
private const val COVER_CORNER_PX = 48f
private val coverWait = 3.seconds

/* A new widget, or all of them after the device starts: the app may have to connect first. */
private val firstWait = 5.seconds

private val buttonViews = WidgetButton.entries.map { it.view }.distinct()

/* Televisions have no home screen to put a widget on, and no widget service to ask. */
fun hasHomeScreenWidgets(context: Context): Boolean = context.packageManager.hasSystemFeature(PackageManager.FEATURE_APP_WIDGETS)

/* Draws the widgets on the home screen, each time what they show changes. */
class PlaybackWidgets(private val context: Context, private val glance: StateFlow<Glance?>, private val scope: CoroutineScope) {
    private val manager by lazy { AppWidgetManager.getInstance(context) }
    private val provider = ComponentName(context, PlaybackWidget::class.java)

    /* Each drawing takes what is known once it is its turn, so an older one never ends up over a newer one. */
    private val drawing = Mutex()

    fun start() {
        scope.launch { glance.filterNotNull().collectLatest { draw(it) } }
    }

    suspend fun refresh() {
        withTimeoutOrNull(firstWait) { glance.filterNotNull().first() }
        draw(Glance.NothingPlaying)
    }

    /* From Android 12 on the home screen has both layouts and picks one itself. */
    suspend fun resized() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) glance.value?.let { draw(it) }
    }

    private suspend fun draw(unlessKnown: Glance) = drawing.withLock {
        val ids = manager.getAppWidgetIds(provider)
        if (ids.isEmpty()) return@withLock
        when (val now = glance.value ?: unlessKnown) {
            Glance.NothingPlaying -> manager.updateAppWidget(ids, idleViews())
            is Glance.Track -> {
                val cover = now.artUrl?.let { url -> withTimeoutOrNull(coverWait) { coverOf(url) } } ?: missingCover(now.placeholder)
                val views = WidgetSize.entries.associateWith { trackViews(now, it, cover) }
                ids.forEach { manager.updateAppWidget(it, sized(it, views)) }
            }
        }
    }

    private fun sized(id: Int, views: Map<WidgetSize, RemoteViews>): RemoteViews {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return RemoteViews(views.mapKeys { (size, _) -> SizeF(size.width, size.height) })
        val options = manager.getAppWidgetOptions(id)
        val viewsFor = { height: String -> views.getValue(widgetSizeFor(options.getInt(height))) }
        return RemoteViews(viewsFor(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT), viewsFor(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT))
    }

    private fun idleViews() = RemoteViews(context.packageName, R.layout.widget_idle).apply {
        val launch = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        setOnClickPendingIntent(android.R.id.background, opening(launch))
    }

    private fun trackViews(track: Glance.Track, size: WidgetSize, cover: Bitmap) = RemoteViews(context.packageName, size.layout).apply {
        val face = widgetFaceOf(track, size)
        setImageViewBitmap(R.id.widget_cover, cover)
        showText(R.id.widget_title, face.title)
        showText(R.id.widget_subtitle, face.subtitle)
        showText(R.id.widget_speaker, face.speaker)
        buttonViews.forEach { view -> setViewVisibility(view, if (face.buttons.any { it.view == view }) View.VISIBLE else View.GONE) }
        face.buttons.forEach { button ->
            setImageViewResource(button.view, button.icon)
            setContentDescription(button.view, context.getString(button.label))
            setOnClickPendingIntent(button.view, sending(button))
        }
        setOnClickPendingIntent(android.R.id.background, opening(Intent(ACTION_OPEN_NOW_PLAYING)))
    }

    private fun RemoteViews.showText(@IdRes view: Int, text: String?) {
        setTextViewText(view, text)
        setViewVisibility(view, if (text == null) View.GONE else View.VISIBLE)
    }

    private fun opening(intent: Intent) = PendingIntent.getActivity(
        context, 0, intent.setClass(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun sending(button: WidgetButton) = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, PlaybackWidget::class.java).setAction(widgetActionOf(button.command)).addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun missingCover(missing: Placeholder): Bitmap = createBitmap(COVER_PX, COVER_PX).applyCanvas {
        val ground = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.widget_raised) }
        drawRoundRect(0f, 0f, COVER_PX.toFloat(), COVER_PX.toFloat(), COVER_CORNER_PX, COVER_CORNER_PX, ground)
        val edge = (COVER_PX * (1 - PLACEHOLDER_ICON) / 2).roundToInt()
        context.getDrawable(missing.drawable)?.mutate()?.apply {
            setTint(context.getColor(R.color.widget_text_secondary))
            setBounds(edge, edge, COVER_PX - edge, COVER_PX - edge)
            draw(this@applyCanvas)
        }
    }

    private suspend fun coverOf(url: String): Bitmap? {
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(COVER_PX)
            .scale(Scale.FILL)
            .allowHardware(false)
            .transformations(RoundedCornersTransformation(COVER_CORNER_PX))
            .build()
        return (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
    }
}
