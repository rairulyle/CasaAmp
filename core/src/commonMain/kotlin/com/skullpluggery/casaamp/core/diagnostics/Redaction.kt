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
)

/* What only looks like an address, such as a package name, goes too: a line can leave the device. */
internal fun redacted(text: String): String = patterns.fold(text) { line, (pattern, replacement) -> pattern.replace(line, replacement) }
