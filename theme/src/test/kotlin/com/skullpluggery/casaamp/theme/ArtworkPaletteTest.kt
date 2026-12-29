package com.skullpluggery.casaamp.theme

import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.scheme.SchemeTonalSpot
import com.skullpluggery.casaamp.core.theme.ThemeColors
import com.skullpluggery.casaamp.core.theme.Themes
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArtworkPaletteTest {
    private val size = ART_PX * ART_PX
    private val fallback = 0xFF6750A4.toInt()

    private fun look(palette: ThemeColors) = ArtworkLook(textLuminance = 0.5f, centredTextLuminance = 0.5f, palette = palette)

    @Test
    fun seedOfASolidImageIsThatHue() {
        listOf(0xFFD32F2F, 0xFF2E7D32, 0xFF1565C0, 0xFFF9A825, 0xFF6A1B9A).map { it.toInt() }.forEach { color ->
            val seed = seedOf(IntArray(size) { color })
            assertTrue(hueDistance(Hct.fromInt(color).hue, Hct.fromInt(seed).hue) < 2.0, "${hex(color)} gave ${hex(seed)}")
        }
    }

    @Test
    fun aRedAndBlackCoverWithPaleFiguresIsRed() {
        val pixels = SeedFixtures.redAndBlack()
        assertTrue(paleFiguresCountAsColour(pixels), "the pale blue-grey figures must be in the running")
        assertSeedHue(pixels, near = 25.0, within = 20.0)
    }

    @Test
    fun aVeryPalePastelCoverKeepsItsTint() {
        assertSeedHue(SeedFixtures.veryPalePastel(), near = 300.0, within = 15.0)
    }

    @Test
    fun anOffWhiteCoverIsNeutral() {
        val seed = seedOf(SeedFixtures.offWhite())
        assertTrue(Hct.fromInt(seed).chroma < 5.0, "seed ${hex(seed)}")
    }

    @Test
    fun anOrangeAndNavyChequerWithThinTealLinesIsOrangeOrNavyNotTeal() {
        val hue = Hct.fromInt(seedOf(SeedFixtures.orangeNavyChequer())).hue
        val orange = Hct.fromInt(0xFFE8731C.toInt()).hue
        val navy = Hct.fromInt(0xFF1B2A4A.toInt()).hue
        assertTrue(hueDistance(hue, orange) < 20.0 || hueDistance(hue, navy) < 20.0, "seed hue $hue")
    }

    @Test
    fun aMostlyBlueCoverWithASmallRedLogoIsBlue() {
        assertSeedHue(SeedFixtures.mostlyBlueWithRedLogo(), near = Hct.fromInt(0xFF1E4DB7.toInt()).hue, within = 20.0)
    }

    @Test
    fun aPastelPinkCoverIsPink() {
        val pixels = SeedFixtures.pastelPink()
        assertSeedHue(pixels, near = Hct.fromInt(0xFFF8C8DC.toInt()).hue, within = 20.0)
        val tone = Hct.fromInt(seedOf(pixels)).tone
        assertTrue(tone > 70.0, "the seed is the mauve lettering (tone $tone), not the pink")
    }

    @Test
    fun aGreyCoverWithASmallVividAccentTakesTheAccent() {
        assertSeedHue(SeedFixtures.greyWithOrangeAccent(), near = Hct.fromInt(0xFFFF6D00.toInt()).hue, within = 10.0)
    }

    @Test
    fun shadesOfOneHueCountTogether() {
        assertSeedHue(SeedFixtures.shadesOfRedAndGreen(), near = 25.0, within = 20.0)
    }

    @Test
    fun anEmptyOrFullyTransparentCoverIsNeutral() {
        listOf(IntArray(0), IntArray(size)).forEach { pixels ->
            assertTrue(Hct.fromInt(seedOf(pixels)).chroma < 5.0)
        }
    }

    @Test
    fun theChoiceIsDeterministic() {
        val random = Random(42)
        val noise = IntArray(size) { 0xFF000000.toInt() or random.nextInt(0x1000000) }
        (SeedFixtures.all().map { it.second } + listOf(noise)).forEach { pixels ->
            assertEquals(seedOf(pixels), seedOf(pixels.copyOf()))
            assertEquals(seedOf(pixels), seedOf(pixels.toList().shuffled(Random(7)).toIntArray()))
        }
    }

    @Test
    fun greyscaleBlackAndWhiteCoversStayNeutral() {
        listOf(
            IntArray(size) { i -> grey(i % 256) },
            IntArray(size) { grey(0) },
            IntArray(size) { grey(255) },
            SeedFixtures.blackWithABlueCast(),
        ).forEach { pixels ->
            val seed = seedOf(pixels)
            assertTrue(Hct.fromInt(seed).chroma < 5.0, "seed ${hex(seed)}")
            val palette = artworkPalette(seed)
            listOf(palette.background, palette.surface, palette.surfaceFocused, palette.text, palette.accent).forEach {
                assertTrue(Hct.fromInt(it).chroma < 5.0, "${hex(it)} is not neutral")
            }
        }
    }

    /* Text sits on the background, panels, buttons, focused rows and the top of the backdrop. */
    @Test
    fun everyTextRoleHasAtLeast4Point5ToOneOnEveryFillTextCanSitOn() {
        seeds().forEach { seed ->
            val colors = casaColors(artworkPalette(seed))
            val fills = listOf(colors.background, colors.surface, colors.surfaceFocused, colors.fill, colors.fillFocused, colors.tonalTop)
            listOf(colors.text, colors.textSecondary, colors.textTertiary).forEach { role ->
                fills.forEach { under ->
                    val ratio = contrast(role.argb(), under.argb())
                    assertTrue(ratio >= 4.5, "seed ${hex(seed)}: ${hex(role.argb())} on ${hex(under.argb())} is $ratio")
                }
            }
            listOf(colors.background, colors.surface).forEach { under ->
                assertTrue(contrast(colors.error.argb(), under.argb()) >= 4.5, "seed ${hex(seed)}: error on ${hex(under.argb())}")
            }
        }
    }

    @Test
    fun accentAndFocusStandOutAndFocusedFillsAreAStepUp() {
        seeds().forEach { seed ->
            val colors = casaColors(artworkPalette(seed))
            listOf(colors.background, colors.surface, colors.fill, colors.tonalTop).forEach { under ->
                assertTrue(contrast(colors.accent.argb(), under.argb()) >= 3.0, "seed ${hex(seed)}: accent on ${hex(under.argb())}")
                assertTrue(contrast(colors.focus.argb(), under.argb()) >= 3.0, "seed ${hex(seed)}: focus on ${hex(under.argb())}")
            }
            val step = contrast(colors.fillFocused.argb(), colors.fill.argb())
            assertTrue(step >= 1.15, "seed ${hex(seed)}: the focused fill is only $step brighter")
            assertTrue(contrast(colors.textSecondary.argb(), colors.textTertiary.argb()) >= 1.3, "seed ${hex(seed)}: tertiary text is not quieter")
        }
    }

    @Test
    fun theBackdropCarriesTheMusicsHue() {
        val seed = Hct.from(150.0, 60.0, 50.0).toInt()
        val colors = casaColors(artworkPalette(seed))
        val top = Hct.fromInt(colors.tonalTop.argb())
        assertTrue(top.chroma >= 12.0, "top chroma ${top.chroma}")
        assertTrue(top.tone <= 18.0, "top tone ${top.tone}")
        assertTrue(hueDistance(top.hue, Hct.fromInt(colors.accent.argb()).hue) < 15.0)
    }

    @Test
    fun rolesFollowTheDarkTonalScheme() {
        val seed = Hct.from(250.0, 48.0, 50.0).toInt()
        val scheme = SchemeTonalSpot(Hct.fromInt(seed), isDark = true, contrastLevel = 0.0, specVersion = ColorSpec.SpecVersion.SPEC_2021)
        val palette = artworkPalette(seed)
        assertEquals(
            ThemeColors(
                background = scheme.surface,
                surface = palette.surface,
                surfaceFocused = palette.surfaceFocused,
                text = scheme.onSurface,
                textSecondary = scheme.onSurfaceVariant,
                textTertiary = scheme.neutralVariantPalette.tone(70),
                accent = palette.accent,
                focus = palette.accent,
                outline = scheme.outlineVariant,
                track = scheme.onSurface and 0xFFFFFF or (0x40 shl 24),
                error = scheme.error,
                scrim = scheme.scrim and 0xFFFFFF or (0x8C shl 24),
            ),
            palette,
        )
    }

    /* Exact values, so that an update of the color library cannot shift the app's colors unseen. */
    @Test
    fun palettesKeepTheirExactColors() {
        val seeds = listOf(0xFFD32F2F, 0xFF2E7D32, 0xFF1565C0, 0xFFF9A825, 0xFF6A1B9A, 0xFFF8C8DC, 0xFF112233, 0xFF808080).map { it.toInt() }
        assertEquals(
            """
            0xffd32f2f: ff1a1110 ff2d1b19 ff3d2321 fff1dedc ffd8c2bf ffbba6a4 ffffb3ac ffffb3ac ff534342 40f1dedc ffffb4ab 8c000000
            0xff2e7d32: ff10140f ff182216 ff1f2e1d ffe0e4db ffc2c9bd ffa7ada2 ffa1d39a ffa1d39a ff424940 40e0e4db ffffb4ab 8c000000
            0xff1565c0: ff111318 ff1a202b ff212a3a ffe2e2e9 ffc4c6cf ffa8abb4 ffa9c7ff ffa9c7ff ff44474e 40e2e2e9 ffffb4ab 8c000000
            0xfff9a825: ff18120b ff291d0e ff372711 ffede0d4 ffd3c4b4 ffb7a99a fff6bc70 fff6bc70 ff4f4539 40ede0d4 ffffb4ab 8c000000
            0xff6a1b9a: ff161217 ff251d29 ff312638 ffe9e0e7 ffcdc3ce ffb2a8b2 ffe0b8f6 ffe0b8f6 ff4b454d 40e9e0e7 ffffb4ab 8c000000
            0xfff8c8dc: ff191114 ff2b1b22 ff3a232e ffeedfe3 ffd4c2c8 ffb8a7ad fffdb0d4 fffdb0d4 ff504348 40eedfe3 ffffb4ab 8c000000
            0xff112233: ff101418 ff18202a ff1e2b39 ffe0e2e8 ffc2c7cf ffa7abb3 ff9ecafc ff9ecafc ff42474e 40e0e2e8 ffffb4ab 8c000000
            0xff808080: ff131313 ff1f1f1f ff2a2a2a ffe2e2e2 ffc6c6c6 ffababab ffffffff ffffffff ff474747 40e2e2e2 ffffb4ab 8c000000
            """.trimIndent(),
            seeds.joinToString("\n") { "${hex(it)}: ${roles(artworkPalette(it))}" },
        )
    }

    @Test
    fun coversKeepTheirExactSeeds() {
        assertEquals(
            """
            redAndBlack: 0xff8b1a1a
            orangeNavyChequer: 0xffea6f1d
            mostlyBlueWithRedLogo: 0xff295bc7
            pastelPink: 0xfff4bbd3
            shadesOfRedAndGreen: 0xff6d0b0b
            greyWithOrangeAccent: 0xffff6d00
            blackWithABlueCast: 0xff060606
            veryPalePastel: 0xffdad0e3
            offWhite: 0xffe8e8e8
            """.trimIndent(),
            SeedFixtures.all().joinToString("\n") { (name, pixels) -> "$name: ${hex(seedOf(pixels))}" },
        )
    }

    /* At Material's own chroma a fill looks grey, or tinted the opposite way, on the tinted backdrop. */
    @Test
    fun surfacesAndTheAccentCarryTheSeedsHue() {
        (0 until 24).map { it * 15.0 }.forEach { hue ->
            val palette = artworkPalette(Hct.from(hue, 48.0, 50.0).toInt())
            listOf(palette.surface to 10.0, palette.surfaceFocused to 13.0, palette.accent to 28.0).forEach { (role, chroma) ->
                val colour = Hct.fromInt(role)
                assertTrue(colour.chroma >= chroma, "hue $hue: ${hex(role)} has chroma ${colour.chroma}")
                assertTrue(hueDistance(colour.hue, hue) < 12.0, "hue $hue: ${hex(role)} has hue ${colour.hue}")
            }
        }
    }

    @Test
    fun aFaintColourGivesAFaintAccent() {
        val chroma = { seed: Double -> Hct.fromInt(artworkPalette(Hct.from(300.0, seed, 85.0).toInt()).accent).chroma }
        assertTrue(chroma(9.0) < 20.0, "a pale tint became chroma ${chroma(9.0)}")
        assertTrue(chroma(20.0) > 30.0, "a clear colour was dulled to ${chroma(20.0)}")
    }

    @Test
    fun aBackdropWithoutAHueIsDarker() {
        val tone = { seed: Long -> Hct.fromInt(casaColors(artworkPalette(seed.toInt())).tonalTop.argb()).tone }
        listOf(0xFF000000, 0xFFFFFFFF, 0xFF808080).forEach { assertEquals(11.0, tone(it), 0.6) }
        assertEquals(16.0, tone(0xFF1565C0), 0.6)
    }

    @Test
    fun fallbackSeedIsUsedWithoutArtwork() {
        assertNull(artworkColors(ArtworkStatus.None))
        assertNull(artworkColors(ArtworkStatus.Loading(previous = null)))
        assertEquals(casaColors(artworkPalette(fallback)).accent, themeColors(Themes.dynamic.copy(fallbackSeed = fallback), fromArtwork = null).accent)
    }

    @Test
    fun thePaletteReadWithTheArtworkIsUsedAndKeptWhileTheNextLoads() {
        val first = artworkPalette(0xFF112233.toInt())
        val second = artworkPalette(0xFF445566.toInt())
        assertEquals(first, artworkColors(ArtworkStatus.Loading(previous = look(first))))
        assertEquals(second, artworkColors(ArtworkStatus.Loaded(look(second))))
        assertEquals(casaColors(second).accent, themeColors(Themes.dynamic, fromArtwork = second).accent)
    }

    /* The scheme is built where the artwork is read, off the main thread; composition only picks it up. */
    @Test
    fun aLookCarriesThePaletteOfItsPixels() {
        val pixels = IntArray(size) { 0xFF1565C0.toInt() }
        assertEquals(artworkPalette(seedOf(pixels)), artworkLookPalette(pixels))
    }

    private fun seeds(): List<Int> =
        (0 until 24).map { Hct.from(it * 15.0, 48.0, 50.0).toInt() } + listOf(0xFF000000, 0xFFFFFFFF, 0xFF808080, fallback.toLong()).map { it.toInt() }

    private fun grey(level: Int) = SeedFixtures.grey(level)

    private fun paleFiguresCountAsColour(pixels: IntArray) = QuantizerCelebi.quantize(pixels, 128).keys
        .map { Hct.fromInt(it) }
        .any { it.tone in 60.0..85.0 && it.chroma in 12.0..16.0 && hueDistance(it.hue, 260.0) < 20.0 && isColourful(it) }

    private fun assertSeedHue(pixels: IntArray, near: Double, within: Double) {
        val seed = Hct.fromInt(seedOf(pixels))
        assertTrue(seed.chroma >= 5.0 && hueDistance(seed.hue, near) < within, "seed ${hex(seed.toInt())} hue ${seed.hue}, wanted $near")
    }

    private fun hueDistance(a: Double, b: Double) = abs(a - b).let { min(it, 360 - it) }

    private fun roles(colors: ThemeColors) = with(colors) {
        listOf(background, surface, surfaceFocused, text, textSecondary, textTertiary, accent, focus, outline, track, error, scrim)
    }.joinToString(" ") { it.toUInt().toString(16) }

    private fun hex(argb: Int) = "0x" + argb.toUInt().toString(16)

    private fun androidx.compose.ui.graphics.Color.argb(): Int =
        (0xFF shl 24) or ((red * 255 + 0.5f).toInt() shl 16) or ((green * 255 + 0.5f).toInt() shl 8) or (blue * 255 + 0.5f).toInt()

    private fun contrast(a: Int, b: Int): Double {
        assertEquals(0xFF, a ushr 24, "${hex(a)} must be opaque")
        assertEquals(0xFF, b ushr 24, "${hex(b)} must be opaque")
        val (light, dark) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (light + 0.05) / (dark + 0.05)
    }

    private fun luminance(argb: Int): Double {
        val linear = { channel: Int -> (channel / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) } }
        return 0.2126 * linear(argb shr 16 and 0xFF) + 0.7152 * linear(argb shr 8 and 0xFF) + 0.0722 * linear(argb and 0xFF)
    }
}
