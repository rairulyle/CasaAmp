package com.skullpluggery.casaamp.ui.tv.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.core.statistics.PlayBucket
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType

internal val chartHeight = 104.dp
private val barMaxWidth = 32.dp
private val barMinHeight = 3.dp
private val barCorner = 4.dp
private val barGap = 2.dp

/* One bar per bucket, the tallest as high as the chart. `label` writes a bucket's date; only the ends are named. */
@Composable
fun PlaysChart(buckets: List<PlayBucket>, label: (String) -> String, description: String, modifier: Modifier = Modifier) {
    val barColor = CasaTheme.colors.accent
    val baseline = CasaTheme.colors.outline
    Column(modifier = modifier.semantics(mergeDescendants = true) { contentDescription = description }) {
        Spacer(
            modifier = Modifier.fillMaxWidth().height(chartHeight).drawWithCache {
                val slot = size.width / buckets.size.coerceAtLeast(1)
                val width = (slot - barGap.toPx()).coerceIn(1f, barMaxWidth.toPx())
                val corner = CornerRadius(minOf(barCorner.toPx(), width / 2))
                val most = buckets.maxOfOrNull { it.plays }?.coerceAtLeast(1) ?: 1
                val bars = Path().apply {
                    buckets.forEachIndexed { index, bucket ->
                        if (bucket.plays <= 0) return@forEachIndexed
                        val left = slot * index + (slot - width) / 2
                        val height = (size.height * bucket.plays / most).coerceAtLeast(barMinHeight.toPx())
                        val bar = Rect(left, size.height - height, left + width, size.height)
                        addRoundRect(RoundRect(bar, topLeft = corner, topRight = corner))
                    }
                }
                val line = CasaSpace.hairline.toPx()
                onDrawBehind {
                    drawPath(bars, barColor)
                    drawLine(baseline, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = line)
                }
            },
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOfNotNull(buckets.firstOrNull(), buckets.lastOrNull()).distinct().forEach {
                Text(text = label(it.date), style = CasaType.caption, color = CasaTheme.colors.textSecondary)
            }
        }
    }
}
