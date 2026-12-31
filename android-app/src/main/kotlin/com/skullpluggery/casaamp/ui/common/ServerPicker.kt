package com.skullpluggery.casaamp.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.server.DiscoveredServer
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.server.ServerPickerState
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.frame.LocalNetworkFixer

/* One row and a glimpse of the next: on Connect the form around the list just fits the screen with that,
   however many servers answer. */
private val foundListMaxHeight = 88.dp

/* A focused row grows about 6 dp on each side and draws its 3 dp ring outside that; the list clips at its edges. */
private val rowFocusRoomX = CasaSpace.medium
private val rowFocusRoomY = CasaSpace.small

/* The address field with the servers announced on this network under it. A scan starts when the picker
   appears. Picking a row only fills the field: what is typed always wins, and nothing connects by itself. */
@Composable
fun ServerPicker(
    state: TextFieldState,
    focusRequester: FocusRequester,
    ui: ServerPickerState.Ui,
    onRefresh: () -> Unit,
    onPicked: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    noneFound: String = stringResource(R.string.server_picker_none_found),
    onImeAction: (() -> Unit)? = null,
    besideField: @Composable () -> Unit = {},
    underField: @Composable () -> Unit = {},
) {
    LaunchedEffect(Unit) { onRefresh() }
    val allowFocus = remember { FocusRequester() }
    var allowFocused by remember { mutableStateOf(false) }
    var focusedUrl by remember { mutableStateOf<String?>(null) }
    var shown by remember { mutableStateOf(ui.servers) }
    val lastSearch = lastOf(ui.takeUnless { it.localNetworkWanted }) ?: ui
    var prompts by remember { mutableStateOf(ui.localNetworkWanted) }
    val motion = LocalEffects.current.motion
    /* Focus moves to the field before a focused row or the prompt is removed: losing it would close Settings' editor and its text. */
    LaunchedEffect(ui.servers) {
        if (focusedRowLeaves(focusedUrl, ui.servers)) focusRequester.tryRequestFocus()
        shown = ui.servers
    }
    LaunchedEffect(ui.localNetworkWanted) {
        if (allowFocused && !ui.localNetworkWanted) focusRequester.tryRequestFocus()
        prompts = ui.localNetworkWanted
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
        if (label != null) Text(text = label, style = CasaType.caption, color = CasaTheme.colors.textSecondary)
        Column {
            Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium), verticalAlignment = Alignment.CenterVertically) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    CasaTextField(
                        state = state,
                        focusRequester = focusRequester,
                        placeholder = placeholder,
                        keyboardType = KeyboardType.Uri,
                        onImeAction = onImeAction,
                        /* It stands at the end of its row, where going down from the field would pass it. */
                        modifier = Modifier.weight(1f).focusProperties { if (prompts) down = allowFocus },
                    )
                    besideField()
                }
                CasaIconButton(
                    icon = AppIcons.Refresh,
                    contentDescription = stringResource(if (ui.scanning) R.string.server_picker_scanning else R.string.server_picker_refresh),
                    onClick = onRefresh,
                    size = FieldButtonSize,
                    iconSize = FieldButtonIconSize,
                    iconModifier = if (ui.scanning) Modifier.spinning() else Modifier,
                )
            }
            underField()
        }
        AnimatedContent(prompts, transitionSpec = { promptChange(motion) }, label = "localNetworkPrompt") { prompt ->
            CompositionLocalProvider(LocalLeaves provides (prompt != prompts || LocalLeaves.current)) {
                if (prompt) LocalNetworkPrompt(Modifier.focusRequester(allowFocus).onFocusChanged { allowFocused = it.isFocused })
                else Column(verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
                    val status = when {
                        lastSearch.scanning -> stringResource(R.string.server_picker_scanning)
                        lastSearch.searched && lastSearch.servers.isEmpty() -> noneFound
                        else -> null
                    }
                    ChangingText(
                        text = status.orEmpty(),
                        style = CasaType.caption,
                        color = CasaTheme.colors.textSecondary,
                        modifier = Modifier.padding(horizontal = CasaSpace.medium).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                    )
                    ComingRow(visible = shown.isNotEmpty()) {
                        FoundServers {
                            ComingRows(lastOf(shown.takeIf { it.isNotEmpty() }).orEmpty(), key = { it.baseUrl }, gap = CasaSpace.small) { server ->
                                FoundServerRow(
                                    server = server,
                                    onClick = {
                                        state.setTextAndPlaceCursorAtEnd(server.baseUrl)
                                        onPicked()
                                    },
                                    modifier = Modifier.onFocusChanged {
                                        if (it.isFocused) focusedUrl = server.baseUrl else if (focusedUrl == server.baseUrl) focusedUrl = null
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun AnimatedContentTransitionScope<Boolean>.promptChange(motion: Boolean): ContentTransform =
    if (!motion) {
        (fadeIn(CasaMotion.pageOnlyComes) togetherWith ExitTransition.None).using(null)
    } else {
        (fadeIn(CasaMotion.pageFades) togetherWith fadeOut(CasaMotion.pageFades)).using(SizeTransform { _, _ -> CasaMotion.rowMakesRoom })
    }

@Composable
private fun LocalNetworkPrompt(allowModifier: Modifier) {
    Row(
        modifier = Modifier.padding(start = CasaSpace.medium),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.server_picker_local_network),
            style = CasaType.caption,
            color = CasaTheme.colors.textSecondary,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        )
        CasaPill(text = stringResource(R.string.local_network_allow), onClick = LocalNetworkFixer.current, modifier = allowModifier)
    }
}

@Composable
private fun FoundServers(rows: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .layout { measurable, constraints ->
                val room = rowFocusRoomX.roundToPx()
                val wider = constraints.copy(minWidth = constraints.minWidth + 2 * room, maxWidth = constraints.maxWidth + 2 * room)
                val placeable = measurable.measure(wider)
                layout(constraints.maxWidth, placeable.height) { placeable.place(-room, 0) }
            }
            .heightIn(max = foundListMaxHeight)
            .verticalScroll(rememberScrollState())
            .padding(start = rowFocusRoomX, end = rowFocusRoomX, bottom = rowFocusRoomY),
    ) { rows() }
}

internal fun focusedRowLeaves(focusedUrl: String?, servers: List<DiscoveredServer>) =
    focusedUrl != null && servers.none { it.baseUrl == focusedUrl }

@Composable
private fun FoundServerRow(server: DiscoveredServer, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CasaSurface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(),
        border = CasaFocus.border(CasaTheme.shapes.card),
        scale = CasaFocus.wideScale,
    ) {
        Column(modifier = Modifier.padding(horizontal = CasaSpace.large, vertical = CasaSpace.small)) {
            /* Beside the name rather than on a line of its own: the list has no height to spare. The name gives way to it. */
            Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium), verticalAlignment = Alignment.Bottom) {
                Text(text = server.name, style = CasaType.body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (ServerAddress.parse(server.baseUrl)?.isSecure == false) {
                    Text(
                        text = stringResource(R.string.server_picker_not_encrypted),
                        style = CasaType.caption,
                        color = CasaTheme.colors.textSecondary,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            /* The name is the announcer's to choose; the address is what was really seen, so it is
               measured first and never cut, and only the version gives way. */
            Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium), verticalAlignment = Alignment.Bottom) {
                Text(text = server.baseUrl, style = CasaType.body, maxLines = 1, softWrap = false)
                server.version?.let {
                    Text(
                        text = stringResource(R.string.server_picker_version, it),
                        style = CasaType.caption,
                        color = CasaTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
    }
}

private val previewServers = listOf(
    DiscoveredServer(serverId = "a", name = "Attic Server", baseUrl = "http://192.0.2.20:8095", version = "2.10.16"),
    DiscoveredServer(serverId = "b", name = "Living Room Server", baseUrl = "http://192.0.2.21:8095", version = "2.10.16"),
)

private val previewLongName = DiscoveredServer(
    serverId = "c",
    name = "Home \u2014 http://198.51.100.7:8095 and much more text",
    baseUrl = "http://192.0.2.22:8095",
    version = "2.10.16",
)

@Composable
private fun ServerPickerPreview(ui: ServerPickerState.Ui) {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Column(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
                ServerPicker(
                    state = TextFieldState(),
                    focusRequester = remember { FocusRequester() },
                    ui = ui,
                    onRefresh = {},
                    onPicked = {},
                    label = stringResource(R.string.connect_address),
                    placeholder = stringResource(R.string.connect_address_hint),
                    modifier = Modifier.width(560.dp),
                )
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun ServerPickerScanningPreview() = ServerPickerPreview(ServerPickerState.Ui(scanning = true))

@Preview(device = "id:tv_1080p")
@Composable
private fun ServerPickerFoundPreview() = ServerPickerPreview(ServerPickerState.Ui(servers = previewServers, searched = true))

@Preview(device = "id:tv_1080p")
@Composable
private fun ServerPickerNoneFoundPreview() = ServerPickerPreview(ServerPickerState.Ui(searched = true))

@Preview(device = "id:tv_1080p")
@Composable
private fun ServerPickerLongNamePreview() =
    ServerPickerPreview(ServerPickerState.Ui(servers = listOf(previewLongName) + previewServers, searched = true))
