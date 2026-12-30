package com.skullpluggery.casaamp.core.diagnostics

private const val SERVER = "<server>"
private const val REMOVED = "<removed>"

private const val TLD = """[a-zA-Z]{2,}(?![\w-])"""
private const val PORT = """(?::\d{1,5})?"""

/* In this order: a later pattern would leave part of what an earlier one takes whole. */
private val patterns = listOf(
    Regex("""[a-zA-Z][a-zA-Z0-9+.-]*://\S+""") to SERVER,
    Regex("""[^\s@"'(]+@[^\s@"',)]+""") to SERVER,
    Regex("""(?i)\b[\w-]*(?:token|password|secret|authorization|api_?key|username)["']?\s*[:=]\s*(?:"[^"]*"|'[^']*'|(?:(?:bearer|basic)\s+)?\S+)""") to REMOVED,
    Regex("""(?i)\bbearer\s+\S+""") to REMOVED,
    Regex("""[\w-]{10,}\.[\w-]{10,}\.[\w-]*""") to REMOVED,
    Regex("""(?<![\w+/-])(?=[\w+/-]*\d)[\w+/-]{20,}={0,2}""") to REMOVED,
    Regex("""[\w+/-]{40,}={0,2}""") to REMOVED,
    Regex("""(?i)(?<=\bhost )"[^"]*"""") to SERVER,
    Regex("""(?:[\w.-]+/)?(?<![\d.])\d{1,3}(?:\.\d{1,3}){3}(?![\d.]*\d)$PORT""") to SERVER,
    Regex("""\[?(?<![\w:])(?:[0-9a-fA-F]{0,4}:){2,7}[0-9a-fA-F]{0,4}(?![\w:])(?:%\w+)?\]?$PORT""") to SERVER,
    Regex("""[\w-]+(?:\.[\w-]+)*\.$TLD$PORT""") to SERVER,
    Regex("""(?i)\blocalhost\b$PORT""") to SERVER,
    Regex("""\b[a-zA-Z][\w-]*:\d{2,5}\b""") to SERVER,
    Regex("""(?i)\bport[ =:]+\d{1,5}\b""") to "port $REMOVED",
)

/* What only looks like an address, such as a package name, goes too: a line can leave the device. */
internal fun redacted(text: String): String = patterns.fold(text) { line, (pattern, replacement) -> pattern.replace(line, replacement) }

private const val LEAST_NAME = 2

/**
 * Also takes out what no pattern can know: the names people gave their speakers, their accounts, their server and its host,
 * and the titles of their music. `names` tells what stands for each. The app logs none of them, so this is a second lock.
 */
internal class Redactor(names: Map<String, String>) {
    private val hidden = names.filterKeys { it.trim().length >= LEAST_NAME && it.any(Char::isLetter) }
        .entries.sortedByDescending { it.key.length }
        .map { (name, standsFor) -> Regex("""(?<![\p{L}\p{N}_])${Regex.escape(name.trim())}(?![\p{L}\p{N}_])""", RegexOption.IGNORE_CASE) to standsFor }

    fun clean(text: String): String = redacted(hidden.fold(text) { line, (name, standsFor) -> name.replace(line) { standsFor } })
}

private val codeWord = Regex("""\w{1,40}""")

/* For a word of Music Assistant's own, such as a provider's kind or a codec: anything else is no such word. */
internal fun codeOf(word: String): String = word.takeIf(codeWord::matches) ?: "other"
