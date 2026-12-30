package com.skullpluggery.casaamp.debug

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.server.ServerSource
import kotlinx.coroutines.flow.emptyFlow
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DebugServerSourceTest {
    private val emulators = listOf(
        BuildFacts("ranchu", "sdk_gphone64_x86_64", "google/sdk_gphone64_x86_64/emu64xa:17/AB1A.1/1:user/release-keys"),
        BuildFacts("ranchu", "sdk_google_atv_x86", "google/sdk_google_atv_x86/generic_x86:16/BT2A.1/1:userdebug/dev-keys"),
        BuildFacts("other", "sdk_gphone16k_x86_64", "unknown"),
        BuildFacts("other", "unknown", "google/sdk_gphone64_arm64/emu64a:17/AB1A.1/1:user/release-keys"),
    )
    private val devices = listOf(
        BuildFacts("felix", "felix", "google/felix/felix:16/BP2A.1/1:user/release-keys"),
        BuildFacts("qcom", "q7qxxx", "samsung/q7qxxx/q7q:16/BP2A.1/1:user/release-keys"),
        BuildFacts("amlogic", "sabrina", "google/sabrina/sabrina:14/UTT.1/1:user/release-keys"),
    )

    private fun looksAt(switch: DevServersSwitch): String {
        val looked = mutableListOf<String>()
        fun source(name: String) = ServerSource {
            looked += name
            emptyFlow()
        }
        DebugServerSource(switch, source("dev")) { source("network") }.scan()
        return looked.single()
    }

    @Test fun anEmulatorIsTold() {
        emulators.forEach { assertTrue(it.isEmulator, "$it") }
        devices.forEach { assertFalse(it.isEmulator, "$it") }
    }

    @Test fun anEmulatorLooksAtTheNetworkOnlyWhenToldTo() {
        val switch = DevServersSwitch(MapSettings(), onEmulator = true)
        assertEquals("dev", looksAt(switch))
        switch.chosen = false
        assertEquals("network", looksAt(switch))
        switch.chosen = true
        assertEquals("dev", looksAt(switch))
    }

    @Test fun aRealDeviceLooksAtTheNetwork() = assertEquals("network", looksAt(DevServersSwitch(MapSettings(), onEmulator = false)))

    @Test fun theChoiceOutlivesTheProcess() {
        val saved = MapSettings()
        listOf(true, false).forEach { choice ->
            DevServersSwitch(saved, onEmulator = false).chosen = choice
            listOf(true, false).forEach { assertEquals(choice, DevServersSwitch(saved, onEmulator = it).devServersOnly) }
        }
        DevServersSwitch(saved, onEmulator = true).chosen = null
        assertTrue(DevServersSwitch(saved, onEmulator = true).devServersOnly)
    }

    @Test fun aReleaseHasNoneOfThis() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue("android:name=\".CasaAmpApp\"" in manifest)
        assertFalse(".debug." in manifest)
        val shipped = File("src/main/kotlin").walk().filter { it.isFile }.filter { "casaamp.debug" in it.readText() || "dev_servers" in it.readText() }
        assertEquals(emptyList(), shipped.toList())
    }
}
