/*
 * Adapted from Music Assistant's mobile app (https://github.com/music-assistant/mobile-app), commit
 * 21a09006ead556b2f3d912fcafdc563cb08cffc4, file
 * composeApp/src/commonMain/kotlin/io/music_assistant/client/data/model/server/EncryptedSendspinSupport.kt
 * (sendspinWireFor), licensed under the Apache License 2.0. Changed for CasaAmp, 2026: the wire follows from the
 * server's version alone.
 */
package com.skullpluggery.casaamp.playback

import io.music_assistant.sendspin.api.WireVersion

private const val SPEC_1_0_FIRST_2_10_PATCH = 7
private const val RC2_FIRST_2_10_PATCH = 14
private const val SPEC_1_0_FIRST_2_11_BETA = 4
private const val RC2_FIRST_2_11_BETA = 12

private val versionPattern = Regex("""^(\d+)\.(\d+)\.(\d+)(?:b(\d+))?""")

/* Server 2.10.7 to 2.10.13 and 2.11.0b4 to b11 ship aiosendspin 10.x (spec 1.0.0-rc1); 2.10.14,
   2.11.0b12 and every later server ship 11.x or newer (spec 1.0.0-rc2). Older servers, earlier 2.11
   betas and source builds ("0.0.0") speak the 9.x wire. */
fun wireFor(serverVersion: String): WireVersion {
    val parts = versionPattern.find(serverVersion)?.groupValues ?: return WireVersion.LEGACY_9
    val (major, minor, patch) = parts.subList(1, 4).map { it.toIntOrNull() ?: return WireVersion.LEGACY_9 }
    val beta = parts[4].toIntOrNull()
    return when {
        major == 2 && minor == 10 -> stepFor(patch, SPEC_1_0_FIRST_2_10_PATCH, RC2_FIRST_2_10_PATCH)
        major == 2 && minor == 11 && patch == 0 && beta != null -> stepFor(beta, SPEC_1_0_FIRST_2_11_BETA, RC2_FIRST_2_11_BETA)
        major > 2 || major == 2 && minor >= 11 -> WireVersion.SPEC_1_0_RC2
        else -> WireVersion.LEGACY_9
    }
}

private fun stepFor(number: Int, spec10From: Int, rc2From: Int): WireVersion = when {
    number >= rc2From -> WireVersion.SPEC_1_0_RC2
    number >= spec10From -> WireVersion.SPEC_1_0
    else -> WireVersion.LEGACY_9
}
