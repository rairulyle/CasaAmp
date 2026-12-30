package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.BuildConfig
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.update.VersionChange
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.ui.common.TextLink
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import org.koin.compose.koinInject

/* Longer than a message without anything to press. */
private val updatedDuration = 8.seconds

/* Tells once, on Home, that the app was updated. It takes no focus: Up from the bar leads to it, and it stays while it has it. */
@Composable
internal fun UpdatedPill(onHome: Boolean, onOpenNotes: () -> Unit) {
    val preferences = koinInject<Preferences>()
    var told by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(onHome) { told = onHome && preferences.takeVersionChange(BuildConfig.VERSION_NAME) == VersionChange.UPDATED }
    LaunchedEffect(told, focused) {
        if (!told || focused) return@LaunchedEffect
        delay(updatedDuration)
        told = false
    }
    MessagePill(BuildConfig.VERSION_NAME.takeIf { told && onHome }) { version ->
        Text(text = stringResource(R.string.release_updated, version), style = pillText, color = CasaTheme.colors.textSecondary)
        val frame = LocalFrame.current
        val link = remember { FocusRequester() }
        DisposableEffect(frame) {
            frame.overBar = link
            onDispose { frame.overBar = null }
        }
        TextLink(
            text = stringResource(R.string.release_whats_new),
            style = pillText,
            color = CasaTheme.colors.text,
            onClick = onOpenNotes,
            modifier = Modifier
                .onFocusChanged { focused = it.hasFocus }
                .focusProperties {
                    down = frame.requesters.getValue(BarItem.Home)
                    left = FocusRequester.Cancel
                    right = FocusRequester.Cancel
                }
                .focusRequester(link),
        )
    }
}
