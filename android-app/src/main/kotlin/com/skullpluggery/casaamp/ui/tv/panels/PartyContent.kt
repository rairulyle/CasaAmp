package com.skullpluggery.casaamp.ui.tv.panels

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.party.PartyCode
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.ui.common.QrCode
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

private val largestCode = 320.dp

@StringRes
internal fun partyLine(code: PartyCode): Int = when (code) {
    PartyCode.Loading -> R.string.queue_loading
    PartyCode.Failed -> R.string.party_failed
    is PartyCode.Ready -> R.string.party_scan
}

/* The code guests scan, in place of the list of speakers. */
@Composable
internal fun ColumnScope.PartyContent(code: PartyCode, inFront: Boolean) {
    PanelState(code) { shown, current ->
        val focus = remember { FocusRequester() }
        LaunchedEffect(inFront, current) { if (inFront && current) focus.tryRequestFocus() }
        PanelMessage(text = stringResource(partyLine(shown)), focus = focus)
        if (shown is PartyCode.Ready) {
            PanelQrCode(url = shown.url, description = stringResource(R.string.party_code), modifier = Modifier.weight(1f, fill = false))
        }
    }
}

@Composable
internal fun PanelQrCode(url: String, description: String, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth().padding(horizontal = PanelIndent)) {
        QrCode(
            text = url,
            dark = CasaTheme.colors.background,
            light = CasaTheme.colors.text,
            modifier = Modifier
                .sizeIn(maxWidth = largestCode, maxHeight = largestCode)
                .aspectRatio(1f)
                .clip(CasaTheme.shapes.card)
                .semantics { contentDescription = description },
        )
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun PartyContentPreview() {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background)) {
            Column(modifier = Modifier.width(384.dp)) {
                PartyContent(PartyCode.Ready("https://music.example.com/?join=ABC123", "Living Room"), inFront = true)
            }
        }
    }
}
