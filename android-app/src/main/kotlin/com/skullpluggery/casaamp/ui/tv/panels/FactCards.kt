package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.ChangingText
import com.skullpluggery.casaamp.ui.common.ComingRow
import com.skullpluggery.casaamp.ui.common.ComingRows
import com.skullpluggery.casaamp.ui.common.Fact
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.lastOf
import com.skullpluggery.casaamp.ui.tv.settings.SettingRowGroup

private const val CELL_EMS = 7f
private const val MOST_COLUMNS = 4

/* As many as fit with room for a value of ordinary length, so a large font gets fewer. */
internal fun factColumns(width: Dp, cell: Dp, gap: Dp): Int = ((width + gap) / (cell + gap)).toInt().coerceIn(1, MOST_COLUMNS)

/* The surface of Settings' groups, under a title. `end` stands beside the title. */
@Composable
internal fun TitledCard(title: String, modifier: Modifier = Modifier, end: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    SettingRowGroup(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(vertical = CasaSpace.medium)) {
            Row(
                modifier = Modifier.padding(horizontal = CasaSpace.medium),
                horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = title, style = CasaType.rowTitle, color = CasaTheme.colors.text, modifier = Modifier.weight(1f).semantics { heading() })
                end()
            }
            content()
        }
    }
}

@Composable
internal fun FactGrid(facts: List<Fact>, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val columns = factColumns(maxWidth, LocalWindowLayout.current.emsOf(CasaType.body, CELL_EMS), CasaSpace.medium)
        Column {
            ComingRows(facts.chunked(columns).withIndex().toList(), key = { it.index }, gap = CasaSpace.control) { (_, row) ->
                Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
                    row.forEach { FactCell(it, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun FactCell(fact: Fact, modifier: Modifier) {
    Column(modifier = modifier.semantics(mergeDescendants = true) {}) {
        Text(text = fact.label.uppercase(), style = CasaType.badge, color = CasaTheme.colors.textTertiary)
        ChangingText(text = fact.value, style = CasaType.body, color = CasaTheme.colors.text)
        val note = lastOf(fact.note)
        ComingRow(visible = fact.note != null) { Text(text = note.orEmpty(), style = CasaType.caption, color = CasaTheme.colors.textSecondary) }
    }
}
