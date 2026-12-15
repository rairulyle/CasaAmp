package com.skullpluggery.casaamp.playback

import io.music_assistant.sendspin.api.WireVersion
import kotlin.test.Test
import kotlin.test.assertEquals

class WireVersionsTest {
    private fun assertWire(expected: WireVersion, vararg versions: String) =
        versions.forEach { assertEquals(expected, wireFor(it), it) }

    @Test
    fun spec10For2107To21013() = assertWire(WireVersion.SPEC_1_0, "2.10.7", "2.10.10", "2.10.13")

    @Test
    fun spec10For2110Beta4ToBeta11() = assertWire(WireVersion.SPEC_1_0, "2.11.0b4", "2.11.0b8", "2.11.0b11")

    @Test
    fun rc2From21014() = assertWire(WireVersion.SPEC_1_0_RC2, "2.10.14", "2.10.16", "2.10.20")

    @Test
    fun rc2From2110Beta12() = assertWire(WireVersion.SPEC_1_0_RC2, "2.11.0b12", "2.11.0b15")

    @Test
    fun rc2From2110Final() = assertWire(WireVersion.SPEC_1_0_RC2, "2.11.0", "2.11.0rc1", "2.11.3", "2.12.1", "3.0.0")

    @Test
    fun legacyForOlderServers() = assertWire(WireVersion.LEGACY_9, "2.10.6", "2.10.0", "2.9.9", "1.0.0", "2.11.0b3", "2.11.0b1")

    @Test
    fun legacyForSourceBuildsAndUnparseableVersions() = assertWire(WireVersion.LEGACY_9, "0.0.0", "garbage", "")
}
