package com.skullpluggery.casaamp.ui.tv.connect

import android.view.KeyEvent
import android.view.ViewGroup
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.skullpluggery.casaamp.core.server.DiscoveredServer
import com.skullpluggery.casaamp.core.server.ServerPickerState
import com.skullpluggery.casaamp.core.session.SignInPath
import com.skullpluggery.casaamp.core.session.SignInStep
import com.skullpluggery.casaamp.signin.DeviceSignIn
import com.skullpluggery.casaamp.ui.common.ConnectViewModel
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.frames
import com.skullpluggery.casaamp.ui.phone
import com.skullpluggery.casaamp.ui.press
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import com.skullpluggery.casaamp.ui.television
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val ADDRESS = "https://music.example.com"
private const val TOKEN = "made-by-the-user"

class EntryScreensTest {
    @get:Rule val rule = screenRule()

    private var path by mutableStateOf(SignInPath())
    private var byToken by mutableStateOf(false)
    private var servers by mutableStateOf(ServerPickerState.Ui())
    private var code by mutableStateOf<DeviceSignIn.State>(DeviceSignIn.State.Waiting("http://192.0.2.20:41234/ABCDEFGH", "ABCDEFGH"))
    private val address = TextFieldState()
    private val username = TextFieldState()
    private val password = TextFieldState()
    private val accessToken = TextFieldState(TOKEN)

    private fun showFlow(layout: WindowLayout = television, motion: Boolean = true) {
        rule.show(layout, motion) {
            EntryPages(EntryPage.SignIn(path.step), path.back()?.let { EntryPage.SignIn(it.step) }, way = { from, to -> entryWay(from, to, path) }, onBack = { path = path.back()!! }) { page ->
                Screen((page as EntryPage.SignIn).step)
            }
        }
        rule.settle()
    }

    @Composable
    private fun Screen(step: SignInStep) = when (step) {
        SignInStep.SERVER -> ServerSelection(adding = false, address, ConnectViewModel.UiState(), servers, onFindServers = {}, onConnect = {}, onChooseCertificate = null)
        SignInStep.OTHER_DEVICE -> OtherDeviceSignIn(ADDRESS, code, ConnectViewModel.UiState(), onNewCode = { code = DeviceSignIn.State.Off }, onServer = {}, onPassword = { path = path.to(SignInStep.PASSWORD) })
        SignInStep.PASSWORD -> PasswordSignIn(
            address = ADDRESS,
            username = username,
            password = password,
            accessToken = accessToken,
            byToken = byToken,
            onByToken = { byToken = it },
            ui = ConnectViewModel.UiState(),
            ways = ConnectViewModel.WaysUi(),
            waysActions = OtherWaysActions({}, {}, {}),
            onSignIn = {},
            onServer = {},
            onOtherDevice = { path = path.to(SignInStep.OTHER_DEVICE) },
            onChooseCertificate = null,
        )
    }

    /* A few frames in, long before a page stands still, the focus is on it. */
    private fun go(change: () -> Unit) {
        rule.runOnUiThread(change)
        rule.frames(5)
        rule.onNode(isFocused()).assertExists("nothing has the focus on the way")
        rule.settle()
    }

    private fun startAt(step: SignInStep, layout: WindowLayout = television) {
        showFlow(layout)
        go { path = path.at(listOf(step)) }
    }

    private fun focused(text: String) = rule.onNodeWithText(text).assertIsFocused()

    @Test fun aRemoteWalksTheTwoScreensAndBackWithTheFocusOnWhatComesFirst() {
        showFlow()
        focused("Type an address")
        go { path = path.at(listOf(SignInStep.OTHER_DEVICE)) }
        focused("Sign in with a password")
        go { rule.press(KeyEvent.KEYCODE_DPAD_CENTER) }
        assertEquals(SignInStep.PASSWORD, path.step)
        rule.onNode(isFocused()).assert(hasSetTextAction())
        listOf(SignInStep.OTHER_DEVICE to "Sign in with a password", SignInStep.SERVER to "Type an address").forEach { (step, first) ->
            go { rule.activity.onBackPressedDispatcher.onBackPressed() }
            assertEquals(step, path.step)
            focused(first)
        }
    }

    @Test fun aScreenThatIsTurnedBackHalfwayHasTheFocusAgain() {
        showFlow()
        rule.runOnUiThread { path = path.at(listOf(SignInStep.OTHER_DEVICE)) }
        rule.frames(8)
        go { path = path.back()!! }
        focused("Type an address")
    }

    @Test fun aTokenTakesThePlaceOfThePasswordAndIsReadOnlyOnceAsked() {
        startAt(SignInStep.PASSWORD, phone)
        rule.onNodeWithText("Use an access token").performSemanticsAction(SemanticsActions.OnClick); rule.settle()
        val field = rule.onNode(hasSetTextAction())
        field.assertIsFocused()
        fun shown() = mutableListOf<TextLayoutResult>().also { drawn -> field.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(drawn) } }.single().layoutInput.text.text
        assertEquals("•".repeat(TOKEN.length), shown())
        rule.onNodeWithText("Show").performSemanticsAction(SemanticsActions.OnClick); rule.settle()
        assertEquals(TOKEN, shown())
        rule.onNodeWithText("Use a password").performSemanticsAction(SemanticsActions.OnClick); rule.settle()
        rule.onNodeWithText("Access token").assertDoesNotExist()
        rule.onNode(isFocused()).assert(hasSetTextAction())
    }

    @Test fun aFieldShowsWholeOverATelevisionKeyboardThatTellsItsSize() {
        startAt(SignInStep.PASSWORD)
        rule.press(KeyEvent.KEYCODE_DPAD_DOWN)
        rule.settle()
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, with(rule.density) { 240.dp.roundToPx() }))
            .setVisible(WindowInsetsCompat.Type.ime(), true)
            .build()
        rule.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(rule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0), insets) }
        rule.settle()
        val field = rule.onNode(isFocused()).assert(hasSetTextAction()).fetchSemanticsNode()
        assertTrue(field.boundsInRoot.height >= field.size.height - 1, "the field is cut: ${field.boundsInRoot} of ${field.size}")
    }

    @Test fun theAddressAndTheCodeAreToldApartAndGoWithTheCode() {
        startAt(SignInStep.OTHER_DEVICE, phone)
        rule.onNodeWithText("http://192.0.2.20:41234").assertExists()
        rule.onNodeWithText("ABCD-EFGH").assertExists()
        go { code = DeviceSignIn.State.Expired }
        rule.onNodeWithText("This code has expired.").assertExists()
        rule.onNodeWithText("ABCD-EFGH").assertDoesNotExist()
    }

    @Test fun anExpiredCodeOffersANewOneUnderTheFocusAndGivesItBack() {
        startAt(SignInStep.OTHER_DEVICE)
        go { code = DeviceSignIn.State.Expired }
        focused("Show a new code")
        go { rule.press(KeyEvent.KEYCODE_DPAD_CENTER) }
        focused("Sign in with a password")
    }

    @Test fun theFocusGoesOnWhenWhatHasItGoes() {
        servers = ServerPickerState.Ui(scanning = true)
        showFlow()
        focused("Type an address")
        go { servers = ServerPickerState.Ui(searched = true) }
        rule.onNode(isFocused()).assert(hasSetTextAction())
        go { servers = found("Attic", "Barn") }
        focused("Attic")
        go { servers = found("Barn") }
        focused("Barn")
    }

    private fun found(vararg names: String) = ServerPickerState.Ui(searched = true, servers = names.map { DiscoveredServer(it, it, "https://$it.example.com", null) })

    @Test fun theFocusGoesFromAPromptThatGoesToWhatStays() {
        servers = ServerPickerState.Ui(localNetworkWanted = true)
        showFlow()
        rule.onNodeWithText("Allow access").performSemanticsAction(SemanticsActions.RequestFocus); rule.settle()
        focused("Allow access")
        go { servers = ServerPickerState.Ui(scanning = true) }
        focused("Type an address")
        go { servers = found("Attic") }
        focused("Attic")
    }

    @Test fun withReducedEffectsAScreenTravelsNoWay() {
        showFlow(motion = false)
        go { path = path.at(listOf(SignInStep.PASSWORD)) }
        rule.onNodeWithText("Type an address").assertDoesNotExist()
        rule.onNode(isFocused()).assert(hasSetTextAction())
    }
}
