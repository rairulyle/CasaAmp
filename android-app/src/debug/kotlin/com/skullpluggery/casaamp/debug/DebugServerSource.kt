package com.skullpluggery.casaamp.debug

import android.os.Build
import android.util.Log
import com.russhwolf.settings.Settings
import com.skullpluggery.casaamp.core.server.DiscoveredServer
import com.skullpluggery.casaamp.core.server.ServerSource
import kotlinx.coroutines.flow.Flow

private const val KEY = "dev_servers"

internal data class BuildFacts(val hardware: String, val product: String, val fingerprint: String) {
    val isEmulator: Boolean
        get() = hardware in setOf("goldfish", "ranchu") ||
            listOf("sdk", "emulator", "emu64").any { it in product } ||
            listOf("/sdk_", "emulator", "/emu64").any { it in fingerprint }

    companion object {
        val ofThisDevice get() = BuildFacts(Build.HARDWARE, Build.PRODUCT, Build.FINGERPRINT)
    }
}

/* An emulator shares this computer's network, on which a real server may answer, so it looks there only once it was told to.
   `settings` has to write at once: the app may be stopped right after the switch was set. */
internal class DevServersSwitch(private val settings: Settings, private val onEmulator: Boolean) {
    /* Null brings back the default. */
    var chosen: Boolean?
        get() = settings.getBooleanOrNull(KEY)
        set(value) = if (value == null) settings.remove(KEY) else settings.putBoolean(KEY, value)

    val devServersOnly: Boolean get() = chosen ?: onEmulator
}

internal class DebugServerSource(
    private val switch: DevServersSwitch,
    private val devServers: ServerSource,
    private val network: () -> ServerSource,
) : ServerSource {
    override fun scan(): Flow<DiscoveredServer> {
        val devOnly = switch.devServersOnly
        Log.i("DebugServers", if (devOnly) "dev servers only" else "scanning the network")
        return (if (devOnly) devServers else network()).scan()
    }
}
