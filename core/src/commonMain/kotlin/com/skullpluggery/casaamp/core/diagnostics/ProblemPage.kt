package com.skullpluggery.casaamp.core.diagnostics

private const val NEW_ISSUE = "https://github.com/rairulyle/CasaAmp/issues/new"
private const val FORM = "bug-report.yml"
private const val TITLE = "[Bug] "

/* GitHub answers a longer address with an error, and browsers and QR codes have limits of their own. */
internal const val LONGEST_URL = 6_000
private const val LONGEST_FACT = 120

private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
private const val HEX = "0123456789ABCDEF"

internal fun percentEncoded(text: String): String = text.encodeToByteArray().joinToString("") { byte ->
    val value = byte.toInt() and 0xFF
    if (value.toChar() in UNRESERVED) value.toChar().toString() else "%${HEX[value shr 4]}${HEX[value and 0xF]}"
}

/** What the form on GitHub asks for and the app knows. */
data class ProblemFacts(val version: String, val device: String, val server: String)

/** `holdsReport` is false where the report was too long for the address and has to be pasted. */
data class ProblemPage(val url: String, val holdsReport: Boolean) {
    companion object {
        /** Where to read or type it by hand. */
        const val ADDRESS = "github.com/rairulyle/CasaAmp/issues"
    }
}

/** The page on GitHub to report a problem, filled in by the ids of the fields of `.github/ISSUE_TEMPLATE/bug-report.yml`. Without
 *  a `report` it has only the facts. */
fun problemPageOf(facts: ProblemFacts, report: String?): ProblemPage {
    val short = url("version" to facts.version, "device" to facts.device, "server" to facts.server)
    val full = report?.let { "$short&diagnostics=${percentEncoded(it)}" }?.takeIf { it.length <= LONGEST_URL }
    return ProblemPage(full ?: short, holdsReport = full != null)
}

private fun url(vararg fields: Pair<String, String>): String =
    (listOf("template" to FORM, "title" to TITLE) + fields.map { (id, value) -> id to value.take(LONGEST_FACT) }.filter { it.second.isNotBlank() })
        .joinToString("&", prefix = "$NEW_ISSUE?") { (key, value) -> "$key=${percentEncoded(value)}" }
