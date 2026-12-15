package com.skullpluggery.casaamp.theme

import com.materialkolor.hct.Hct
import kotlin.random.Random

internal object SeedFixtures {
    private const val SIZE = ART_PX * ART_PX

    fun rgb(value: Long) = value.toInt() or 0xFF000000.toInt()

    private fun jitter(color: Int, random: Random, amount: Int): Int {
        val channel = { shift: Int -> ((color shr shift and 0xFF) + random.nextInt(-amount, amount + 1)).coerceIn(0, 255) }
        return 0xFF000000.toInt() or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    /* Bands sized by share, in a shuffled order, with a little noise, as a JPEG cover would have. */
    fun mix(seed: Int, vararg parts: Pair<Double, List<Int>>): IntArray {
        val random = Random(seed)
        val pixels = parts.flatMap { (share, colors) ->
            val count = (share * SIZE).toInt()
            (0 until count).map { jitter(colors[it % colors.size], random, 2) }
        }.toMutableList()
        while (pixels.size < SIZE) pixels += pixels.last()
        return pixels.shuffled(random).toIntArray()
    }

    fun redAndBlack() = mix(
        1,
        0.55 to listOf(rgb(0x03050B), rgb(0x0A121D), rgb(0x050B13), rgb(0x0B131B), rgb(0x060814)),
        0.25 to listOf(rgb(0x7A0E12), rgb(0x9B1B1F), rgb(0xB3261E), rgb(0x8C1A1A), rgb(0xC0302A)),
        0.15 to listOf(rgb(0xB4BCCC), rgb(0xC4CADA), rgb(0xA4ACC0)),
        0.05 to listOf(rgb(0xF4F4F2)),
    )

    fun orangeNavyChequer(): IntArray {
        val random = Random(2)
        return IntArray(SIZE) { i ->
            val x = i % ART_PX
            val y = i / ART_PX
            val color = when {
                x % 16 == 0 || y % 16 == 0 -> rgb(0x00B3A6)
                (x / 16 + y / 16) % 2 == 0 -> rgb(0xE8731C)
                else -> rgb(0x1B2A4A)
            }
            jitter(color, random, 6)
        }
    }

    fun mostlyBlueWithRedLogo() = mix(
        3,
        0.88 to listOf(rgb(0x1E4DB7), rgb(0x2A5CC8), rgb(0x173E96)),
        0.06 to listOf(rgb(0xF2F2F2)),
        0.06 to listOf(rgb(0xE5212B)),
    )

    fun pastelPink() = mix(
        4,
        0.70 to listOf(rgb(0xF8C8DC), rgb(0xF4BBD3), rgb(0xFAD4E4)),
        0.20 to listOf(rgb(0xFFFFFF), rgb(0xF7F3F5)),
        0.10 to listOf(rgb(0x8A4A63)),
    )

    fun shadesOfRedAndGreen() = mix(
        5,
        0.16 to listOf(rgb(0x6E0B0B)),
        0.16 to listOf(rgb(0x9E1A1A)),
        0.16 to listOf(rgb(0xC62828)),
        0.16 to listOf(rgb(0xE04B3A)),
        0.16 to listOf(rgb(0xB0303F)),
        0.20 to listOf(rgb(0x2E9E3A)),
    )

    fun veryPalePastel() = mix(
        7,
        0.80 to listOf(Hct.from(300.0, 11.0, 85.0), Hct.from(300.0, 13.0, 84.0), Hct.from(305.0, 12.0, 86.0)).map { it.toInt() },
        0.20 to listOf(rgb(0xFFFFFF), rgb(0xF7F7F7)),
    )

    fun offWhite() = mix(
        8,
        0.90 to listOf(Hct.from(80.0, 4.0, 93.0), Hct.from(85.0, 5.0, 91.0)).map { it.toInt() },
        0.10 to listOf(rgb(0x2B2B2B)),
    )

    fun blackWithABlueCast() = mix(6, 1.0 to listOf(rgb(0x03050B), rgb(0x0A121D), rgb(0x050B13), rgb(0x11181C), rgb(0x020304)))

    fun greyWithOrangeAccent() = IntArray(SIZE) { i -> if (i % 20 == 0) rgb(0xFF6D00) else grey(40 + i % 120) }

    fun grey(level: Int) = 0xFF000000.toInt() or (level shl 16) or (level shl 8) or level

    fun all() = listOf(
        "redAndBlack" to redAndBlack(),
        "orangeNavyChequer" to orangeNavyChequer(),
        "mostlyBlueWithRedLogo" to mostlyBlueWithRedLogo(),
        "pastelPink" to pastelPink(),
        "shadesOfRedAndGreen" to shadesOfRedAndGreen(),
        "greyWithOrangeAccent" to greyWithOrangeAccent(),
        "blackWithABlueCast" to blackWithABlueCast(),
        "veryPalePastel" to veryPalePastel(),
        "offWhite" to offWhite(),
    )
}
