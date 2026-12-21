package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import kotlin.math.floor

/* Cameras need a light margin of four modules around the code to find it. */
private const val QUIET_ZONE = 4

private class QrMatrix(val size: Int, val dark: Path)

private fun qrMatrixOf(text: String): QrMatrix {
    val matrix = Encoder.encode(text, ErrorCorrectionLevel.M).matrix
    val dark = Path()
    (0 until matrix.height).forEach { y ->
        (0 until matrix.width).filter { x -> matrix.get(x, y).toInt() == 1 }.forEach { x ->
            dark.addRect(Rect((x + QUIET_ZONE).toFloat(), (y + QUIET_ZONE).toFloat(), (x + QUIET_ZONE + 1).toFloat(), (y + QUIET_ZONE + 1).toFloat()))
        }
    }
    return QrMatrix(matrix.width + 2 * QUIET_ZONE, dark)
}

/** [text] as a QR code: built once per text into one path, so a frame draws two shapes. */
@Composable
fun QrCode(text: String, dark: Color, light: Color, modifier: Modifier = Modifier) {
    val qr = remember(text) { qrMatrixOf(text) }
    Canvas(modifier = modifier) {
        drawRect(light)
        val module = floor(minOf(size.width, size.height) / qr.size).coerceAtLeast(1f)
        val inset = (minOf(size.width, size.height) - module * qr.size) / 2
        translate(inset, inset) {
            scale(module, module, pivot = Offset.Zero) { drawPath(qr.dark, dark) }
        }
    }
}
