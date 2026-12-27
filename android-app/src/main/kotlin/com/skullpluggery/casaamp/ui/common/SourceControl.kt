package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.SourceChoice
import com.skullpluggery.casaamp.core.library.SourceOption
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType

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

private val previewOptions = listOf(SourceOption("library", provider = null)) + previewProviderNames.sourcesOf(previewSourceInstances)

@Preview(device = "id:tv_1080p")
@Composable
private fun SourceMenuPreview() = SourcePreviewFrame {
    Column(modifier = Modifier.width(IntrinsicSize.Max)) { SourceMenu(SourceChoice(previewOptions, previewOptions.last()), onChoose = {}) }
}
