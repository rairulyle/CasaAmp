package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.R
import java.io.File

/* The app's English strings read from its resources, so tests assert the words the screen shows. */
object EnglishStrings : Strings {
    private val texts: Map<String, String> by lazy {
        val xml = File("src/main/res/values/strings.xml").readText()
        Regex("""<string name="([^"]+)">(.*?)</string>""", RegexOption.DOT_MATCHES_ALL).findAll(xml)
            .associate { it.groupValues[1] to it.groupValues[2].replace("\\'", "'").replace("\\\"", "\"") }
    }
    private val names: Map<Int, String> by lazy { R.string::class.java.fields.associate { it.getInt(null) to it.name } }

    override fun get(id: Int, vararg args: Any): String {
        val text = texts.getValue(names.getValue(id))
        return if (args.isEmpty()) text else String.format(text, *args)
    }
}
