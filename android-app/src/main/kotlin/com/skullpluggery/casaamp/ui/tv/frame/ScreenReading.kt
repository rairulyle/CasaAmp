package com.skullpluggery.casaamp.ui.tv.frame

import android.app.Activity
import android.content.Context
import android.os.Build
import android.view.View
import android.view.WindowManager.LayoutParams
import android.view.inspector.WindowInspector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.skullpluggery.casaamp.core.diagnostics.ScreenFacts
import com.skullpluggery.casaamp.core.diagnostics.ScreenPlace
import com.skullpluggery.casaamp.core.diagnostics.WindowFact
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private val foldWait = 500.milliseconds

/** What the root alone knows, for a report: the page in front and the panels it asked for, by their kinds. */
class FrontPage(val page: String, val pagesUnder: Int, val panels: List<String>)

/* Null before sign-in, where there is no frame. */
internal suspend fun FrameState.read(activity: Activity?, layout: WindowLayout, touch: Boolean): ScreenFacts? {
    val front = front?.invoke() ?: return null
    val player = playerSheet?.layer ?: return null
    val fold = activity?.foldText()
    val density = activity?.resources?.displayMetrics?.density ?: 1f
    return ScreenFacts(
        page = front.page,
        pagesUnder = front.pagesUnder,
        player = player,
        panels = front.panels,
        sheets = sheets.map { it() },
        windows = windowsOpen(density),
        bar = bar?.takeIf { it.isAttached }?.placeIn(density),
        focus = "${if (barFocused) "the bar" else if (contentFocused) "the page" else "nothing here"}, ${if (touch) "by touch" else "by keys"}",
        width = layout.width.value.roundToInt(),
        insets = layout.insets.run { ScreenPlace(start.value.roundToInt(), top.value.roundToInt(), end.value.roundToInt(), bottom.value.roundToInt()) },
        fold = fold,
    )
}

private fun LayoutCoordinates.placeIn(density: Float) = boundsInRoot().run {
    ScreenPlace((left / density).roundToInt(), (top / density).roundToInt(), (right / density).roundToInt(), (bottom / density).roundToInt())
}

private fun windowsOpen(density: Float): List<WindowFact>? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    return WindowInspector.getGlobalWindowViews().filter(View::isShown).map { view ->
        val params = view.layoutParams as? LayoutParams
        WindowFact(windowKind(params?.type), (view.width / density).roundToInt(), (view.height / density).roundToInt(), takesTouch = (params?.flags ?: 0) and LayoutParams.FLAG_NOT_TOUCHABLE == 0)
    }
}

internal fun windowKind(type: Int?): String = when (type) {
    LayoutParams.TYPE_BASE_APPLICATION -> "page"
    LayoutParams.TYPE_APPLICATION -> "sheet or dialog"
    in LayoutParams.FIRST_SUB_WINDOW..LayoutParams.LAST_SUB_WINDOW -> "popup"
    else -> "other"
}

private suspend fun Activity.foldText(): String? = withTimeoutOrNull(foldWait) {
    val tracker = WindowInfoTracker.getOrCreate(this@foldText as Context)
    tracker.windowLayoutInfo(this@foldText).first().displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
}?.let { fold ->
    "${if (fold.state == FoldingFeature.State.FLAT) "flat" else "half open"}, ${if (fold.orientation == FoldingFeature.Orientation.VERTICAL) "upright" else "across"}"
}

/* By hand: a class's own name is another one in a release build, and a page's fields name music. */
internal fun kindOf(page: Destination?): String = when (page) {
    null -> "none"
    Destination.Home -> "Home"
    Destination.Search -> "Search"
    Destination.Library -> "Library"
    Destination.Stats -> "Stats"
    Destination.Settings -> "Settings"
    Destination.Accounts -> "accounts"
    Destination.NowPlaying -> "now playing"
    Destination.Licences, Destination.Gpl, Destination.ApacheLicence, Destination.OtherLicences -> "licenses"
    Destination.Diagnostics -> "Diagnostics"
    Destination.ReportProblem -> "Report a problem"
    is Destination.Row -> "a row of Home"
    is Destination.Folder -> "a folder"
    is Destination.Item -> "a page of kind ${page.mediaType.name.lowercase()}"
}
