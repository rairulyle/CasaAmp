package com.skullpluggery.casaamp.car

import android.content.Context
import androidx.car.app.connection.CarConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/* Whether this device drives the screen of a car. Android Auto also holds the media session without one. */
class CarConnected(context: Context, scope: CoroutineScope) {
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    init {
        scope.launch(Dispatchers.Main) {
            CarConnection(context).type.observeForever { _connected.value = it == CarConnection.CONNECTION_TYPE_PROJECTION }
        }
    }

    /* For the debug builds, where no car is needed to see what one changes. */
    fun pretend(connected: Boolean) {
        _connected.value = connected
    }
}
