package com.skullpluggery.casaamp.core.diagnostics

import kotlin.math.roundToInt

private const val MEDIUM_FROM = 600
private const val EXPANDED_FROM = 840

/** A place on the screen, in dp. */
data class ScreenPlace(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    override fun toString() = "$left, $top to $right, $bottom"
}

/** Now playing as a layer over the pages: `down` is how far it is from where it fills the window, from 0 to 1. */
data class PlayerLayerFacts(val open: Boolean, val down: Float, val held: Boolean, val moves: Boolean) {
    val closed: Boolean get() = !open && !held && down >= 1f
    val atRestOpen: Boolean get() = open && !held && down <= 0f
}

data class SheetFacts(val place: String, val moves: Boolean)

/** `kind` is a word of the app's own. */
data class WindowFact(val kind: String, val width: Int, val height: Int, val takesTouch: Boolean)

/** What lies over what on the screen: in kinds and numbers only, never what it says. Everything is in dp. */
data class ScreenFacts(
    val page: String,
    val pagesUnder: Int,
    val player: PlayerLayerFacts,
    val panels: List<String>,
    val sheets: List<SheetFacts>,
    /** Null where the system does not tell. */
    val windows: List<WindowFact>?,
    val bar: ScreenPlace?,
    val focus: String,
    val width: Int,
    val insets: ScreenPlace,
    val fold: String?,
)

internal fun screenSection(screen: ScreenFacts) = ReportSection(
    "Screen",
    listOf(
        ReportRow("Page", "${screen.page}, ${screen.pagesUnder} under it"),
        ReportRow("Now playing", textOf(screen.player)),
        ReportRow("Panels asked for", screen.panels.joinToString(", ").ifEmpty { "none" }),
        ReportRow("Sheets there", screen.sheets.joinToString(", ") { "${it.place}, ${if (it.moves) "moves" else "at rest"}" }.ifEmpty { "none" }),
        ReportRow("Windows", screen.windows?.let { all -> "${all.size}: ${all.joinToString(", ", transform = ::textOf)}" } ?: "not told by this version"),
        ReportRow("Bar", screen.bar?.let { "at $it${if (screen.player.closed) "" else ", now playing is over it"}" } ?: "not shown"),
        ReportRow("Focus", screen.focus),
        ReportRow("Window class", if (screen.width < MEDIUM_FROM) "compact" else if (screen.width < EXPANDED_FROM) "medium" else "expanded"),
        ReportRow("Insets", screen.insets.run { "start $left, top $top, end $right, bottom $bottom" }),
        ReportRow("Fold", screen.fold ?: "none"),
    ),
)

fun textOf(player: PlayerLayerFacts): String = when {
    player.closed -> "closed"
    player.atRestOpen -> "open"
    else -> listOf(
        "on its way, ${(player.down * 100).roundToInt()}% down",
        if (player.held) "a finger has it" else if (player.moves) "moves" else "stands still",
        "asked to be ${if (player.open) "open" else "closed"}",
    ).joinToString(", ")
}

private fun textOf(window: WindowFact) = "${window.kind} ${window.width} x ${window.height}${if (window.takesTouch) "" else " that takes no touch"}"
