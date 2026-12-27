package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.LetterStart
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

private const val LETTERS_PER_ROW = 7
private val letterSize = 36.dp

/* Music Assistant's letters: "#" is any name that starts with something else. */
private val letterRows = (('A'..'Z').map(Char::toString) + "#").chunked(LETTERS_PER_ROW)

/* `from` is where the list was opened, whose letter has focus first. */
@Composable
fun JumpControl(letters: List<LetterStart>, from: Int, onJump: (String) -> Unit, modifier: Modifier = Modifier) {
    MenuChip(text = stringResource(R.string.library_jump), modifier = modifier) { close ->
        LetterGrid(letters = letters.map { it.letter }.toSet(), start = letters.lastOrNull { it.offset <= from }?.letter) {
            close()
            onJump(it)
        }
    }
}

@Composable
private fun LetterGrid(letters: Set<String>, start: String?, onPick: (String) -> Unit) {
    val startFocus = remember { FocusRequester() }
    InitialFocusEffect { startFocus.tryRequestFocus() }
    letterRows.forEach { row ->
        Row {
            row.forEach { letter ->
                if (letter in letters) {
                    Letter(letter, onClick = { onPick(letter) }, modifier = if (letter == start) Modifier.focusRequester(startFocus) else Modifier)
                } else {
                    /* A disabled surface would still take focus. */
                    Box(modifier = Modifier.size(letterSize), contentAlignment = Alignment.Center) {
                        Text(text = letter, style = CasaType.body, color = CasaTheme.colors.textTertiary)
                    }
                }
            }
        }
    }
}

@Composable
private fun Letter(letter: String, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(letterSize),
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(container = Color.Transparent),
        border = CasaFocus.border(CasaTheme.shapes.card),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Text(text = letter, style = CasaType.body, modifier = Modifier.align(Alignment.Center))
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun LetterGridPreview() {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
            Column { LetterGrid(letters = ('A'..'Z').map(Char::toString).toSet() - setOf("Q", "X"), start = "R", onPick = {}) }
        }
    }
}
