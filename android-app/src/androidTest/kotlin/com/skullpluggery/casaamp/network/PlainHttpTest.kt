package com.skullpluggery.casaamp.network

import android.security.NetworkSecurityPolicy
import kotlin.test.Test
import kotlin.test.assertTrue

class PlainHttpTest {
    @Test
    fun aServerWithoutEncryptionCanBeReached() = assertTrue(NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted("music.example.com"))
}
