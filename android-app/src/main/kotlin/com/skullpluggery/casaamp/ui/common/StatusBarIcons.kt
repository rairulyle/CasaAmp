package com.skullpluggery.casaamp.ui.common

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.core.view.WindowCompat

/* `MainActivity` sets the status bar's icons to white. They are dark only while `dark` says so. */
@Composable
internal fun StatusBarIcons(dark: () -> Boolean) {
    val window = LocalActivity.current?.window ?: return
    if (LocalWindowLayout.current.television) return
    val bars = remember(window) { WindowCompat.getInsetsController(window, window.decorView) }
    val wanted by rememberUpdatedState(dark)
    LaunchedEffect(bars) { snapshotFlow { wanted() }.collect { bars.isAppearanceLightStatusBars = it } }
    DisposableEffect(bars) { onDispose { bars.isAppearanceLightStatusBars = false } }
}
