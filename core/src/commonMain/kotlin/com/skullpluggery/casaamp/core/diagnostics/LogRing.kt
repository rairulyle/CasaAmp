package com.skullpluggery.casaamp.core.diagnostics

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

private const val CAPACITY = 300

data class LogLine(val id: Long, val timeMillis: Long, val tag: String, val message: String)

/** The last lines the app logged, newest last. They can leave the device in a report, so [add] redacts each one. */
class LogRing(private val capacity: Int = CAPACITY, private val now: () -> Long) {
    private val _lines = MutableStateFlow(emptyList<LogLine>())
    val lines: StateFlow<List<LogLine>> = _lines.asStateFlow()

    fun add(tag: String, message: String) {
        val time = now()
        val safe = redacted(message)
        _lines.update { kept -> (kept + LogLine((kept.lastOrNull()?.id ?: 0) + 1, time, tag, safe)).takeLast(capacity) }
    }

    /** The lines as text, each with how long before `now` it was logged. */
    fun linesBefore(now: Long): List<String> = lines.value.map { "${before(it.timeMillis, now)} ${it.tag}: ${it.message}" }
}
