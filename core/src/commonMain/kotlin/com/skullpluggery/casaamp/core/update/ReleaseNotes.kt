package com.skullpluggery.casaamp.core.update

/** Release notes as plain text with a little structure, for a screen that shows no markdown. */
sealed interface NoteBlock {
    data class Heading(val text: String) : NoteBlock
    data class Bullet(val parts: List<NotePart>) : NoteBlock
    data class Paragraph(val parts: List<NotePart>) : NoteBlock
}

data class NotePart(val text: String, val bold: Boolean = false)

private val heading = Regex("""#{1,6}\s+(.*?)\s*#*""")
private val bullet = Regex("""(?:[-*+]|\d+[.)])\s+(.*)""")
private val rule = Regex("""([-*_])(?:\s*\1){2,}""")
private val comment = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
private val inline = Regex("""!?\[([^\]]*)]\(\S*?(?:\s+"[^"]*")?\)|(https?://[^\s<>)]*[^\s<>).,;:!?'"])|\*\*(.+?)\*\*|__(.+?)__|`([^`]*)`""")

fun noteBlocks(markdown: String): List<NoteBlock> =
    comment.replace(markdown, "").lines().map { it.trim() }.filterNot { it.isEmpty() || rule.matches(it) }.map { line ->
        heading.matchEntire(line)?.let { NoteBlock.Heading(noteParts(it.groupValues[1]).joinToString("") { part -> part.text }) }
            ?: bullet.matchEntire(line)?.let { NoteBlock.Bullet(noteParts(it.groupValues[1])) }
            ?: NoteBlock.Paragraph(noteParts(line))
    }

private fun noteParts(text: String, bold: Boolean = false): List<NotePart> {
    val found = inline.findAll(text).toList()
    val ends = listOf(0) + found.map { it.range.last + 1 }
    val starts = found.map { it.range.first } + text.length
    val between = ends.zip(starts) { from, to -> text.substring(from, to) }
    return between.flatMapIndexed { index, plain ->
        listOf(NotePart(plain, bold)) + found.getOrNull(index)?.let { partsOf(it, bold) }.orEmpty()
    }.filter { it.text.isNotEmpty() }
}

private fun partsOf(match: MatchResult, bold: Boolean): List<NotePart> {
    val (label, address, starred, underlined, code) = match.destructured
    return when {
        address.isNotEmpty() -> listOf(NotePart(address, bold))
        starred.isNotEmpty() || underlined.isNotEmpty() -> noteParts(starred + underlined, bold = true)
        code.isNotEmpty() -> listOf(NotePart(code, bold))
        else -> listOf(NotePart(label, bold))
    }
}
