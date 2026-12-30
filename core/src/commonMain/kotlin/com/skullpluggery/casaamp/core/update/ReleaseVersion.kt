package com.skullpluggery.casaamp.core.update

private val pattern = Regex("""v?(\d{1,9})\.(\d{1,9})\.(\d{1,9})(?:-([0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*))?(?:\+.*)?""")

/** A version of CasaAmp, ordered as semantic versioning says: `0.1.0-beta.4`, `0.1.0-beta.10`, `0.1.0`. */
class ReleaseVersion private constructor(private val numbers: List<Int>, private val preRelease: List<String>) : Comparable<ReleaseVersion> {
    val isPreRelease: Boolean get() = preRelease.isNotEmpty()

    override fun compareTo(other: ReleaseVersion): Int =
        numbers.zip(other.numbers, Int::compareTo).firstOrNull { it != 0 } ?: comparePreRelease(other)

    private fun comparePreRelease(other: ReleaseVersion): Int = when {
        isPreRelease != other.isPreRelease -> if (isPreRelease) -1 else 1
        else -> preRelease.zip(other.preRelease, ::comparePart).firstOrNull { it != 0 } ?: preRelease.size.compareTo(other.preRelease.size)
    }

    companion object {
        fun parse(text: String): ReleaseVersion? = pattern.matchEntire(text)?.groupValues?.let { parts ->
            ReleaseVersion(parts.subList(1, 4).map(String::toInt), parts[4].split('.').filter { it.isNotEmpty() })
        }
    }
}

/* Numbers by their value and below words, words by their letters. */
private fun comparePart(a: String, b: String): Int {
    val (first, second) = a.toLongOrNull() to b.toLongOrNull()
    return when {
        first != null && second != null -> first.compareTo(second)
        first != null -> -1
        second != null -> 1
        else -> a.compareTo(b)
    }
}
