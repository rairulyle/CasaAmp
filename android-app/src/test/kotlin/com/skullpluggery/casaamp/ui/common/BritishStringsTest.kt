package com.skullpluggery.casaamp.ui.common

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.w3c.dom.Element

private fun stringsIn(folder: String): Map<String, String> {
    val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$folder/strings.xml")).documentElement.childNodes
    return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }.associate { it.getAttribute("name") to it.textContent }
}

class BritishStringsTest {
    private val default = stringsIn("values")
    private val british = stringsIn("values-en-rGB")

    @Test fun everyBritishStringExistsInTheDefaultFile() {
        assertTrue(british.isNotEmpty())
        assertEquals(emptySet(), british.keys - default.keys)
    }

    @Test fun onlyStringsThatDifferAreListed() {
        assertEquals(emptyMap(), british.filter { (name, text) -> default[name] == text })
    }
}
