package com.skullpluggery.casaamp.ui.common

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import com.skullpluggery.casaamp.core.audio.FormatParts
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.providers.ProviderIconRef
import com.skullpluggery.casaamp.core.providers.ProviderIconVariant
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.providers.ProviderSource
import com.skullpluggery.casaamp.core.theme.ThemeSpec
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.tv.frame.HeroText

private const val PREVIEW_ICON_PX = 64

/* The three things a server can have for a provider: a flat shape to tint, colours only, nothing. */
internal val previewSources = listOf(
    ProviderSource("Shelf Files", ProviderIconRef("", "preview_files", ProviderIconVariant.MONOCHROME)),
    ProviderSource("Lantern Stream", ProviderIconRef("", "preview_stream", ProviderIconVariant.DEFAULT)),
    ProviderSource("Static Radio", null),
)

internal val previewProviderNames = ProviderNames(
    byInstance = mapOf("preview_files--1" to "Shelf Files", "preview_stream--1" to "Lantern Stream", "preview_radio--1" to "Static Radio"),
    byDomain = emptyMap(),
    domains = mapOf("preview_files--1" to "preview_files", "preview_stream--1" to "preview_stream", "preview_radio--1" to "preview_radio"),
    iconVariants = mapOf("preview_files" to setOf(ProviderIconVariant.MONOCHROME), "preview_stream" to setOf(ProviderIconVariant.DEFAULT)),
)

internal val previewSourceInstances = listOf("preview_files--1", "preview_stream--1", "preview_radio--1")

private fun previewIcon(ref: ProviderIconRef): Bitmap {
    val bitmap = Bitmap.createBitmap(PREVIEW_ICON_PX, PREVIEW_ICON_PX, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val unit = PREVIEW_ICON_PX / 24f
    if (ref.tinted) {
        paint.color = android.graphics.Color.BLACK
        val folder = Path().apply {
            moveTo(3 * unit, 5 * unit); lineTo(10 * unit, 5 * unit); lineTo(12 * unit, 7 * unit)
            lineTo(21 * unit, 7 * unit); lineTo(21 * unit, 19 * unit); lineTo(3 * unit, 19 * unit); close()
        }
        canvas.drawPath(folder, paint)
    } else {
        paint.color = android.graphics.Color.rgb(0xE8, 0x7A, 0x2C)
        canvas.drawCircle(12 * unit, 12 * unit, 11 * unit, paint)
        paint.color = android.graphics.Color.rgb(0x1E, 0x3A, 0x8A)
        canvas.drawRect(8 * unit, 8 * unit, 16 * unit, 16 * unit, paint)
    }
    return bitmap
}

@OptIn(ExperimentalCoilApi::class)
@Composable
internal fun PreviewProviderIcons(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalAsyncImagePreviewHandler provides AsyncImagePreviewHandler { request ->
            ((request.data as? ProviderIconRef)?.let(::previewIcon) ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)).asImage()
        },
        LocalProviderNames provides previewProviderNames,
        content = content,
    )
}

@Composable
internal fun SourcePreviewFrame(spec: ThemeSpec, content: @Composable () -> Unit) {
    CasaThemePreview(spec) {
        CasaAmpTheme {
            PreviewProviderIcons {
                Box(modifier = Modifier.background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) { content() }
            }
        }
    }
}

private val previewFormat = FormatParts("FLAC", lossless = true, bitDepth = 24, sampleRate = 96000)

private fun previewLine(source: ProviderSource) = QualityLine(QualityTier.HI_RES, previewFormat, source)

@Composable
private fun SourceIconsPreview(spec: ThemeSpec) {
    SourcePreviewFrame(spec) {
        Column(verticalArrangement = Arrangement.spacedBy(CasaSpace.large)) {
            previewSources.forEach { source ->
                val line = previewLine(source)
                Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.large), verticalAlignment = Alignment.Top) {
                    MediaCard(
                        item = MediaItem(itemId = "r", name = "Lantern Weather", mediaType = MediaType.ALBUM),
                        artUrl = null,
                        onClick = {},
                        modifier = Modifier.width(MediaCardWidth),
                        secondLine = "2025",
                        source = source,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
                        Box(modifier = Modifier.width(720.dp).background(CasaTheme.colors.fillFocused, CasaTheme.shapes.card).padding(CasaSpace.control)) {
                            RowText(
                                line = line,
                                focused = true,
                                title = { Text("Paper Boats", style = CasaType.body, color = CasaTheme.colors.text) },
                                details = { Text("The Example Band", style = CasaType.caption, color = CasaTheme.colors.textSecondary) },
                            )
                        }
                        FittedQualityMark(line, style = CasaType.body)
                    }
                    HeroText(
                        hero = Hero(
                            name = "Quiet Hours",
                            details = HeroDetails(MediaType.ALBUM, listOf("The Example Band", "1984")),
                            largeArt = "preview",
                            smallArt = "preview",
                            quality = line,
                        ),
                        height = 160.dp,
                    )
                }
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SourceIconsDynamicPreview() = SourceIconsPreview(Themes.dynamic)

@Preview(device = "id:tv_1080p")
@Composable
private fun SourceIconsVinylPreview() = SourceIconsPreview(Themes.vinyl)
