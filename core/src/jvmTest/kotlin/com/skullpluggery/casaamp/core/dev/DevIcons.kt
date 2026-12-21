package com.skullpluggery.casaamp.core.dev

import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.Base64
import javax.imageio.ImageIO

/* Invented shapes standing in for provider icons, one of each kind the server can have: a flat shape to tint
   (with a coloured one beside it, as real providers ship both), colours only (png), colours for a dark ground
   (svg), and none. None of them is any service's logo. */
internal class DevIcon(val mimeType: String, val bytes: ByteArray) {
    val dataUri: String get() = "data:$mimeType;base64,${Base64.getEncoder().encodeToString(bytes)}"
}

private fun svg(body: String) = DevIcon(
    "image/svg+xml",
    """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24">$body</svg>""".encodeToByteArray(),
)

private const val ICON_PNG_SIZE = 96

private fun colouredPng(): DevIcon {
    val image = BufferedImage(ICON_PNG_SIZE, ICON_PNG_SIZE, BufferedImage.TYPE_INT_ARGB)
    val g = image.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    g.color = Color(0xE8, 0x7A, 0x2C)
    g.fillOval(4, 4, 88, 88)
    g.color = Color(0x1E, 0x3A, 0x8A)
    g.fillRect(32, 32, 32, 32)
    g.dispose()
    return DevIcon("image/png", ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray())
}

private val filesMonochrome = svg("""<path fill="#000" d="M3 5h7l2 2h9v12H3z"/>""")
private val filesDefault = svg("""<path fill="#3C8D5A" d="M3 5h7l2 2h9v12H3z"/><circle fill="#F2D06B" cx="15" cy="13" r="3"/>""")
private val soundcloudDark = svg("""<path fill="#9AD0F5" d="M12 3l9 18H3z"/><path fill="#F5E6A8" d="M12 11l4 8H8z"/>""")

internal val devIcons: Map<String, Map<String, DevIcon>> = mapOf(
    "filesystem_local" to mapOf("monochrome" to filesMonochrome, "default" to filesDefault),
    "spotify" to mapOf("default" to colouredPng()),
    "soundcloud" to mapOf("dark" to soundcloudDark),
)
