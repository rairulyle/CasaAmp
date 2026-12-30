package com.skullpluggery.casaamp.core.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AddressPlaceTest {
    private fun assertPlace(place: AddressPlace, vararg addresses: String) = addresses.forEach { assertEquals(place, placeOf(it), it) }

    @Test fun privateAndLinkLocalAddressesAreOnTheLocalNetwork() = assertPlace(
        AddressPlace.LOCAL_NETWORK,
        "10.0.2.2", "172.16.0.1", "172.31.255.254", "192.168.1.10", "169.254.7.7", "fe80::1%wlan0", "febf::1", "fec0::2", "fc00::1", "fd12:3456:789a::1",
    )

    @Test fun carrierGradeAddressesAndTailscalesOwnPrefixAreAnOverlays() = assertPlace(
        AddressPlace.OVERLAY,
        "100.64.0.1", "100.100.100.100", "100.127.255.254", "fd7a:115c:a1e0::1", "fd7a:115c:a1e0:ab12::7",
    )

    @Test fun everyOtherAddressIsOnTheInternet() = assertPlace(
        AddressPlace.INTERNET,
        "192.0.2.1", "100.63.255.255", "100.128.0.1", "172.15.0.1", "172.32.0.1", "192.169.0.1", "169.253.0.1", "2001:db8::1",
    )

    @Test fun theLoopbackIsThisDevice() = assertPlace(AddressPlace.THIS_DEVICE, "127.0.0.1", "127.8.9.1", "::1", "0:0:0:0:0:0:0:1")

    @Test fun anIpv4AddressWrittenAsIpv6IsThatAddress() {
        assertPlace(AddressPlace.LOCAL_NETWORK, "::ffff:192.168.1.10")
        assertPlace(AddressPlace.OVERLAY, "::ffff:100.64.0.1")
    }

    @Test fun aNameTellsNothingOfWhereItLeads() =
        listOf("music.example.com", "box.tail1234.ts.net", "nas", "nas.local", "localhost", "10.0.0", "10.0.0.256", "fd.example.com", "").forEach { assertNull(placeOf(it), it) }
}
