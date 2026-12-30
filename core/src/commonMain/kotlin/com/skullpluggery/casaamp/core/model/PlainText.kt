package com.skullpluggery.casaamp.core.model

private val hidden = Regex("(?is)<!--.*?-->|<(script|style)\\b[^>]*>.*?</\\1\\s*>")
private val lineEnd = Regex("(?i)<br\\s*/?>|</(p|div|li|h[1-6])>")
private val tag = Regex("</?[a-zA-Z][^>]*>")
private val numbered = Regex("&#(x[0-9a-fA-F]+|[0-9]+);")
private val blankLines = Regex("\\s*\\n\\s*")
private val spaces = Regex("[ \\t\\u00A0]+")
private val named = mapOf("&nbsp;" to " ", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&apos;" to "'", "&amp;" to "&")

/* Podcast feeds and book shops write their descriptions in HTML, and the server passes it on. */
fun plainTextOf(description: String): String {
    val untagged = description.replace(hidden, "").replace(lineEnd, "\n").replace(tag, "").replace(numbered) { match ->
        val digits = match.groupValues[1]
        val code = if (digits.startsWith("x")) digits.drop(1).toIntOrNull(16) else digits.toIntOrNull()
        code?.takeIf { it in 1..0xFFFF && it !in 0xD800..0xDFFF }?.toChar()?.toString() ?: match.value
    }
    return named.entries.fold(untagged) { text, (entity, character) -> text.replace(entity, character) }
        .replace(blankLines, "\n").replace(spaces, " ").trim()
}
