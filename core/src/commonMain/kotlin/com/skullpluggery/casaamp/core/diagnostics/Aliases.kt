package com.skullpluggery.casaamp.core.diagnostics

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.updateAndGet

/** What the log calls speakers and music instead of their names, the same one each time while the app runs. */
class Aliases {
    private val speakers = MutableStateFlow(emptyMap<String, String>())
    private val items = MutableStateFlow(emptyMap<String, String>())

    fun speaker(playerId: String): String = speakers.standingFor(playerId, "speaker")

    fun item(title: String): String = items.standingFor(title, "item")

    /** The titles so far, by what stands for them. */
    val titles: Map<String, String> get() = items.value.entries.associate { (title, alias) -> alias to title }

    private fun MutableStateFlow<Map<String, String>>.standingFor(what: String, kind: String): String =
        updateAndGet { known -> if (what in known) known else known + (what to "$kind#${known.size + 1}") }.getValue(what)
}
