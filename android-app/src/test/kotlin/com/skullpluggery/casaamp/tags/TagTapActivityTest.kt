package com.skullpluggery.casaamp.tags

import android.content.Intent
import android.nfc.NfcAdapter
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val ANDROID = "http://schemas.android.com/apk/res/android"
private const val TEXT = "casaamp://tag?item=library://album/12&speaker=kitchen"

class TagTapActivityTest {
    @Test fun aTagTheSystemReadIsTaken() = assertEquals(TEXT, tagTextOf(NfcAdapter.ACTION_NDEF_DISCOVERED, TEXT, hasTag = true))

    @Test fun theSameTextAnyOtherWayIsNot() {
        listOf(null, Intent.ACTION_VIEW, Intent.ACTION_MAIN, Intent.ACTION_SEND, NfcAdapter.ACTION_TAG_DISCOVERED, NfcAdapter.ACTION_TECH_DISCOVERED)
            .forEach { assertNull(tagTextOf(it, TEXT, hasTag = true), it) }
        assertNull(tagTextOf(NfcAdapter.ACTION_NDEF_DISCOVERED, TEXT, hasTag = false))
    }

    @Test fun tagsOfOthersAreNot() = listOf(null, "", "https://music.example.com/tag", "casaamp", "casaampx://tag?speaker=a")
        .forEach { assertNull(tagTextOf(NfcAdapter.ACTION_NDEF_DISCOVERED, it, hasTag = true), it) }

    @Test fun onlyTheSystemsNfcServiceCanBringATag() {
        val manifest = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(File("src/main/AndroidManifest.xml"))
        fun Element.all(tag: String) = getElementsByTagName(tag).let { found -> List(found.length) { found.item(it) as Element } }
        fun Element.android(name: String) = getAttributeNS(ANDROID, name)
        val root = manifest.documentElement
        val takesTheScheme = (root.all("activity") + root.all("activity-alias") + root.all("receiver") + root.all("service"))
            .filter { component -> component.all("data").any { it.android("scheme") == "casaamp" } }
        assertEquals(listOf(".tags.TagTapActivity"), takesTheScheme.map { it.android("name") })
        assertEquals("android.permission.DISPATCH_NFC_MESSAGE", takesTheScheme.single().android("permission"))
        assertEquals(listOf(NfcAdapter.ACTION_NDEF_DISCOVERED), takesTheScheme.single().all("action").map { it.android("name") })
        assertEquals("false", root.all("uses-feature").single { it.android("name") == "android.hardware.nfc" }.android("required"))
    }
}
