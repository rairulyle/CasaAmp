package com.skullpluggery.casaamp.core.dev

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/* Artwork that tests how the app treats the extremes: plain white and black, and two hard-edged covers
   full of fine detail. Every other image is a two-colour gradient from its id. */
internal enum class Cover { GRADIENT, WHITE, BLACK, RINGS, GRID }

private val ringColours = listOf(0xF2C230, 0xE8432E, 0x1D3A8F, 0xF5F1E6, 0x0E7A5F, 0x161616).map(::Color)
private val gridColours = listOf(0x0B1E3F, 0xF26B21, 0xF4E9D8, 0x2BB3C0).map(::Color)

internal fun coverPng(id: String, cover: Cover, size: Int): ByteArray {
    val image = BufferedImage(size, size, BufferedImage.TYPE_INT_RGB)
    val g = image.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    when (cover) {
        Cover.GRADIENT -> drawGradient(image, id)
        Cover.WHITE -> g.fill(Color.WHITE, size)
        Cover.BLACK -> g.fill(Color.BLACK, size)
        Cover.RINGS -> drawRings(g, size)
        Cover.GRID -> drawGrid(g, size)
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
