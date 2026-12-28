package com.skullpluggery.casaamp.core.api

import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.minutes

private const val SAMPLES = 5
private const val ROUND_TRIPS_KEPT = 25
private val measureEvery = 5.minutes

class ServerClock(
    private val client: MaClient,
    session: MaSession,
    scope: CoroutineScope,
    private val monotonicNow: () -> Double,
) {
    @Volatile private var offset = 0.0

    @Volatile var measured = false
        private set

    private val _roundTrips = MutableStateFlow(emptyList<Double>())

    /** In seconds, newest last, over the current connection. */
    val roundTrips: StateFlow<List<Double>> = _roundTrips.asStateFlow()

    init {
        scope.launch {
            session.state.collectLatest { state ->
                _roundTrips.value = emptyList()
                if (state is SessionState.Ready) measure() else measured = false
            }
        }
    }

    fun now(): Double = monotonicNow() + offset

    /* Either clock can be set anew or drift while a connection stands for days. */
    private suspend fun measure() {
        var attempt = 0
        while (true) {
            val best = samples().minByOrNull { it.roundTrip }
            if (best != null) {
                adopt(best)
                attempt = 0
            }
            delay(if (best != null) measureEvery else reconnectDelay(attempt++))
        }
    }

    private class Sample(val offset: Double, val roundTrip: Double)

    private suspend fun samples(): List<Sample> = buildList {
        repeat(SAMPLES) {
            val sample = sample() ?: return@buildList
            if (!measured) adopt(sample)
            _roundTrips.update { (it + sample.roundTrip).takeLast(ROUND_TRIPS_KEPT) }
            add(sample)
        }
    }

    private fun adopt(sample: Sample) {
        offset = sample.offset
        measured = true
    }

    /* The reply is taken to be as long on its way as the question, so the quickest round trip is the least wrong. */
    private suspend fun sample(): Sample? {
        val sent = monotonicNow()
        val serverTime = attempt { client.call("time") as? JsonPrimitive }?.doubleOrNull ?: return null
        val received = monotonicNow()
        return Sample(serverTime - (sent + received) / 2, received - sent)
    }
}
