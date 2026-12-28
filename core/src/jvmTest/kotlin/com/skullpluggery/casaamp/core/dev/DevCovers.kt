package com.skullpluggery.casaamp.core.dev

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/* Artwork that tests how the app treats the extremes: plain white and black, and two hard-edged covers
   full of fine detail; and four that look like real artwork, with a face or type right at the top and bottom
   edges, where a crop or a shade would show: a bright poster, a dark night scene, lettering, and a wide (16:9)
   photo, as artist images often are; and a harbour at dusk, for screenshots. Every other image is a two-colour gradient from its id. */
internal enum class Cover { GRADIENT, WHITE, BLACK, RINGS, GRID, POSTER, NIGHT, LETTERING, PORTRAIT, GROUP, HARBOUR }

private val ringColours = listOf(0xF2C230, 0xE8432E, 0x1D3A8F, 0xF5F1E6, 0x0E7A5F, 0x161616).map(::Color)
private val gridColours = listOf(0x0B1E3F, 0xF26B21, 0xF4E9D8, 0x2BB3C0).map(::Color)

internal fun coverPng(id: String, cover: Cover, size: Int): ByteArray {
    val height = if (cover == Cover.PORTRAIT || cover == Cover.GROUP) size * 9 / 16 else size
    val image = BufferedImage(size, height, BufferedImage.TYPE_INT_RGB)
    val g = image.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    when (cover) {
        Cover.GRADIENT -> drawGradient(image, id)
        Cover.WHITE -> g.fill(Color.WHITE, size)
        Cover.BLACK -> g.fill(Color.BLACK, size)
        Cover.RINGS -> drawRings(g, size)
        Cover.GRID -> drawGrid(g, size)
        Cover.POSTER -> drawPoster(g, size)
        Cover.NIGHT -> drawNight(g, size)
        Cover.LETTERING -> drawLettering(g, size)
        Cover.PORTRAIT -> drawPortrait(g, size, height, name = "OSKAR VELLMOND")
        Cover.GROUP -> drawPortrait(g, size, height, name = null)
        Cover.HARBOUR -> drawHarbour(g, size)
    }
    g.dispose()
    return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
}

private fun Graphics2D.fill(colour: Color, size: Int) {
    color = colour
    fillRect(0, 0, size, size)
}

private fun drawGradient(image: BufferedImage, id: String) {
    val size = image.width
    val from = id.substring(0, 6).toInt(16)
    val to = id.substring(6, 12).toInt(16)
    val span = (2 * (size - 1)).coerceAtLeast(1).toDouble()
    val pixels = IntArray(size * size) { i -> mix(from, to, (i % size + i / size) / span) }
    image.setRGB(0, 0, size, size, pixels, 0, size)
}

private fun mix(from: Int, to: Int, t: Double): Int =
    listOf(16, 8, 0).fold(0) { rgb, shift ->
        val a = (from shr shift) and 0xff
        val b = (to shr shift) and 0xff
        rgb or ((a + (b - a) * t).toInt() shl shift)
    }

/* Bands of flat colour around an off-centre point, cut by thin dark lines. */
private fun drawRings(g: Graphics2D, size: Int) {
    g.fill(ringColours.last(), size)
    val cx = size * 0.38
    val cy = size * 0.42
    val bands = 14
    (bands downTo 1).forEach { i ->
        val r = size * 0.95 * i / bands
        g.color = ringColours[i % (ringColours.size - 1)]
        g.fillOval((cx - r).toInt(), (cy - r).toInt(), (2 * r).toInt(), (2 * r).toInt())
    }
    g.color = Color(0x161616)
    g.stroke = BasicStroke((size / 400f).coerceAtLeast(1f))
    (1..60).forEach { i ->
        val r = size * 0.95 * i / 60
        g.drawOval((cx - r).toInt(), (cy - r).toInt(), (2 * r).toInt(), (2 * r).toInt())
    }
}

/* A checkerboard with a bright disc and a mesh of fine diagonal lines over it. */
private fun drawGrid(g: Graphics2D, size: Int) {
    val cells = 8
    val cell = size / cells.toDouble()
    (0 until cells * cells).forEach { i ->
        g.color = gridColours[(i / cells + i % cells) % 2]
        g.fillRect(((i % cells) * cell).toInt(), ((i / cells) * cell).toInt(), cell.toInt() + 1, cell.toInt() + 1)
    }
    g.color = gridColours[2]
    g.fillOval((size * 0.55).toInt(), (size * 0.12).toInt(), (size * 0.32).toInt(), (size * 0.32).toInt())
    g.color = gridColours[3]
    g.stroke = BasicStroke((size / 300f).coerceAtLeast(1f))
    (-cells * 4..cells * 4).forEach { i ->
        val x = (i * size / (cells * 4.0)).toInt()
        g.drawLine(x, 0, x + size, size)
    }
}

private fun Graphics2D.text(text: String, size: Int, fraction: Float, colour: Color, x: Int, baseline: Int) {
    font = Font(Font.SANS_SERIF, Font.BOLD, (size * fraction).toInt().coerceAtLeast(1))
    color = colour
    drawString(text, x, baseline)
}

/* A pale poster: a face whose hair touches the top edge, a sun, and the title along the bottom edge. */
private fun drawPoster(g: Graphics2D, size: Int) {
    g.fill(Color(0xF6EED8), size)
    g.color = Color(0xF7C948)
    g.fillOval((size * 0.62).toInt(), (size * 0.08).toInt(), (size * 0.3).toInt(), (size * 0.3).toInt())
    g.color = Color(0x2E2A26)
    g.fillOval((size * 0.3).toInt(), (-size * 0.06).toInt(), (size * 0.4).toInt(), (size * 0.36).toInt())
    g.color = Color(0xE9B48A)
    g.fillOval((size * 0.34).toInt(), (size * 0.04).toInt(), (size * 0.32).toInt(), (size * 0.38).toInt())
    g.color = Color(0x2E2A26)
    g.fillOval((size * 0.42).toInt(), (size * 0.18).toInt(), (size * 0.04).toInt(), (size * 0.03).toInt())
    g.fillOval((size * 0.54).toInt(), (size * 0.18).toInt(), (size * 0.04).toInt(), (size * 0.03).toInt())
    g.color = Color(0xC0504D)
    g.fillRoundRect((size * 0.18).toInt(), (size * 0.44).toInt(), (size * 0.64).toInt(), (size * 0.5).toInt(), size / 6, size / 6)
    g.text("HOLLOW GARDENS", size, 0.09f, Color(0x1F1B18), (size * 0.05).toInt(), (size * 0.97).toInt())
}

/* A dark night: stars, a moon, and lettering right under the top edge and on the bottom edge. */
private fun drawNight(g: Graphics2D, size: Int) {
    g.fill(Color(0x0B1020), size)
    val stars = java.util.Random(7)
    g.color = Color(0xE8ECF7)
    repeat(70) { g.fillOval(stars.nextInt(size), stars.nextInt(size), size / 160 + 1, size / 160 + 1) }
    g.color = Color(0xDCE3F2)
    g.fillOval((size * 0.6).toInt(), (size * 0.3).toInt(), (size * 0.22).toInt(), (size * 0.22).toInt())
    g.color = Color(0x1C2A4A)
    g.fillRect(0, (size * 0.78).toInt(), size, size)
    g.text("NIGHT FERRY", size, 0.11f, Color(0xC9D3EA), (size * 0.05).toInt(), (size * 0.11).toInt())
    g.text("to Ostrel", size, 0.07f, Color(0x8FA3CC), (size * 0.05).toInt(), (size * 0.98).toInt())
}

/* Big type on a vivid red, filling the cover from its top edge to its bottom edge. */
private fun drawLettering(g: Graphics2D, size: Int) {
    g.fill(Color(0xD7263D), size)
    listOf("SLOW", "COMET", "1978").forEachIndexed { i, word ->
        g.text(word, size, 0.3f, if (i == 1) Color(0xFFF1D0) else Color(0x1B1B1E), (size * 0.03).toInt(), (size * (0.27 + i * 0.355)).toInt())
    }
}

/* A low sun between hills, its light on the water, and a sailing boat. */
private fun drawHarbour(g: Graphics2D, size: Int) {
    val s = size.toDouble()
    val horizon = 0.6
    fun band(top: Double, bottom: Double, from: Int, to: Int) {
        g.paint = GradientPaint(0f, (s * top).toFloat(), Color(from), 0f, (s * bottom).toFloat(), Color(to))
        g.fill(Rectangle2D.Double(0.0, s * top, s, s * (bottom - top) + 1))
    }
    fun shape(colour: Int, vararg points: Pair<Double, Double>) {
        val path = Path2D.Double()
        points.forEachIndexed { i, (x, y) -> if (i == 0) path.moveTo(s * x, s * y) else path.lineTo(s * x, s * y) }
        path.closePath()
        g.color = Color(colour)
        g.fill(path)
    }
    fun hills(colour: Int, height: Double, wave: Double, shift: Double) = shape(
        colour,
        *(0..100).map { it / 100.0 to horizon - height * (1 + Math.sin(it / 100.0 * wave + shift)) / 2 }.toTypedArray(),
        1.0 to horizon + 0.002,
        0.0 to horizon + 0.002,
    )
    band(0.0, 0.32, 0x2B1B5A, 0xB23A76)
    band(0.32, horizon, 0xB23A76, 0xFFB45C)
    g.color = Color(0xFFE9B0)
    g.fill(Ellipse2D.Double(s * 0.39, s * 0.3, s * 0.24, s * 0.24))
    hills(0x8C3470, height = 0.2, wave = 7.0, shift = 1.2)
    hills(0x4E2460, height = 0.12, wave = 10.0, shift = 3.4)
    band(horizon, 1.0, 0xE07A5F, 0x1C1440)
    (0 until 13).forEach { i ->
        val width = 0.25 - i * 0.014
        val x = 0.51 - width / 2 + 0.018 * Math.sin(i * 2.1)
        g.color = Color(255, 226, 160, 220 - i * 15)
        g.fill(Rectangle2D.Double(s * x, s * (horizon + 0.012 + i * 0.028), s * width, s * 0.009))
    }
    shape(0x1A1035, 0.70 to 0.68, 0.90 to 0.68, 0.86 to 0.725, 0.74 to 0.725)
    shape(0xFFF1D6, 0.79 to 0.42, 0.79 to 0.665, 0.69 to 0.665)
    shape(0xF2A65A, 0.80 to 0.46, 0.80 to 0.665, 0.88 to 0.665)
}

/* A wide group photo: three people whose heads are near the top edge, and a name at the bottom left if given. */
private fun drawPortrait(g: Graphics2D, width: Int, height: Int, name: String?) {
    val from = Color(0x1F6F78)
    val to = Color(0xE8A15A)
    (0 until width).forEach { x ->
        val t = x / width.toFloat()
        g.color = Color((from.red + (to.red - from.red) * t).toInt(), (from.green + (to.green - from.green) * t).toInt(), (from.blue + (to.blue - from.blue) * t).toInt())
        g.drawLine(x, 0, x, height)
    }
    listOf(0.22f, 0.5f, 0.78f).forEachIndexed { i, cx ->
        val x = (width * cx).toInt()
        g.color = listOf(Color(0x3B2F2F), Color(0x22313F), Color(0x5A3E2B))[i]
        g.fillRoundRect(x - width / 9, (height * 0.42).toInt(), width * 2 / 9, height, width / 12, width / 12)
        g.color = Color(0xE3B590)
        g.fillOval(x - width / 18, (height * 0.06).toInt(), width / 9, (height * 0.32).toInt())
    }
    name?.let { g.text(it, width, 0.06f, Color(0xFFFFFF), (width * 0.03).toInt(), (height * 0.95).toInt()) }
}
