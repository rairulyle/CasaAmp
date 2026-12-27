package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.SourceChoice
import com.skullpluggery.casaamp.core.library.SourceOption
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus

@Composable
private fun labelOf(source: SourceOption?): String = when (source) {
    null -> stringResource(R.string.source_all)
    else -> source.provider?.name ?: stringResource(R.string.source_library)
}

/* Where a list's items come from: a chip naming the current source, which drops the choices under it. */
@Composable
fun SourceControl(source: SourceChoice, onChoose: (key: String?) -> Unit, modifier: Modifier = Modifier) {
    val current = labelOf(source.current)
    MenuChip(text = current, description = stringResource(R.string.source_from, current), modifier = modifier) { close ->
        SourceMenu(source) {
            close()
            onChoose(it?.key)
        }
    }
}

/* The same choice as an icon, for a row without room for its name: a funnel until one source is chosen, then its icon. */
@Composable
fun SourceButton(source: SourceChoice, onChoose: (key: String?) -> Unit, size: Dp, iconSize: Dp, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.source_from, labelOf(source.current))
    MenuAnchor(
        menu = { close ->
            SourceMenu(source) {
                close()
                onChoose(it?.key)
            }
        },
        modifier = modifier,
    ) { open ->
        CasaSurface(
            onClick = open,
            modifier = Modifier.size(size).semantics { contentDescription = description },
            shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
            colors = CasaFocus.colors(),
            border = CasaFocus.border(CasaTheme.shapes.pill),
            scale = CasaFocus.scale,
        ) {
            val centred = Modifier.align(Alignment.Center).clearAndSetSemantics {}
            source.current?.provider?.let { SourceIcon(source = it, size = iconSize, color = LocalContentColor.current, modifier = centred) }
                ?: Icon(imageVector = if (source.current == null) Icons.Rounded.FilterAlt else Icons.Rounded.LibraryMusic, contentDescription = null, modifier = centred.size(iconSize))
        }
    }
}

@Composable
private fun SourceMenu(source: SourceChoice, onChoose: (SourceOption?) -> Unit) = ChoiceRows(
    options = listOf(null) + source.options,
    current = source.current,
    label = { labelOf(it) },
    onChoose = onChoose,
    endIcon = { option ->
        option?.provider?.let {
            SourceIcon(source = it, size = sourceIconSize(CasaType.body), color = CasaTheme.colors.textSecondary, modifier = Modifier.clearAndSetSemantics {})
        }
    },
)

internal val previewSourceOptions = listOf(SourceOption("library", provider = null)) + previewProviderNames.sourcesOf(previewSourceInstances)

@Preview(device = "id:tv_1080p")
@Composable
private fun SourceMenuPreview() = SourcePreviewFrame {
    Column(modifier = Modifier.width(IntrinsicSize.Max)) { SourceMenu(SourceChoice(previewSourceOptions, previewSourceOptions.last()), onChoose = {}) }
}
