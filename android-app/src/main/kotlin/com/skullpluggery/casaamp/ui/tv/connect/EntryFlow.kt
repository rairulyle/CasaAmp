package com.skullpluggery.casaamp.ui.tv.connect

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skullpluggery.casaamp.core.session.SignInStep
import com.skullpluggery.casaamp.signin.openInBrowser
import com.skullpluggery.casaamp.signin.rememberCertificateChooser
import com.skullpluggery.casaamp.ui.common.AccountsViewModel
import com.skullpluggery.casaamp.ui.common.ConnectViewModel
import org.koin.compose.viewmodel.koinViewModel

/** Everything before Home: who is listening, and signing in. */
@Composable
internal fun EntryFlow(accounts: AccountsViewModel, picker: @Composable () -> Unit) {
    val connect = koinViewModel<ConnectViewModel>()
    val signingIn by accounts.signingIn.collectAsStateWithLifecycle()
    val listed by accounts.ui.collectAsStateWithLifecycle()
    val path by connect.path.collectAsStateWithLifecycle()
    val hasAccounts = listed.accounts.isNotEmpty()
    if (signingIn) SigningIn(connect)
    EntryPages(
        front = if (signingIn) EntryPage.SignIn(path.step) else EntryPage.Accounts,
        behind = pageBehind(signingIn, path, hasAccounts),
        way = { from, to -> entryWay(from, to, path) },
        onBack = {
            if (!connect.back()) {
                connect.discard()
                accounts.backToAccounts()
            }
        },
    ) { page ->
        when (page) {
            EntryPage.Accounts -> picker()
            is EntryPage.SignIn -> SignInStepRoute(page.step, connect, adding = accounts.adding && hasAccounts)
        }
    }
}

@Composable
private fun SigningIn(viewModel: ConnectViewModel) {
    val activity = LocalActivity.current
    LaunchedEffect(viewModel, activity) {
        viewModel.pages.collect { page -> if (activity?.openInBrowser(page.url, keepNothing = page.bringsToken) != true) viewModel.cancelOtherWay() }
    }
    LifecycleStartEffect(viewModel) {
        viewModel.setShown(true)
        onStopOrDispose { viewModel.setShown(false) }
    }
    LaunchedEffect(viewModel) { viewModel.arrived() }
}

@Composable
private fun SignInStepRoute(step: SignInStep, viewModel: ConnectViewModel, adding: Boolean) {
    val ui = heldOnLeaving(viewModel.ui.collectAsStateWithLifecycle().value)
    val offered by viewModel.offeredWays.collectAsStateWithLifecycle()
    val chooser = rememberCertificateChooser()
    val chooseCertificate = chooser?.let { { it.choose(viewModel.baseUrl, viewModel::certificateChosen) } }
    val toServer = { viewModel.signInBy(SignInStep.SERVER) }
    fun to(way: SignInStep): (() -> Unit)? = way.takeIf { it in offered }?.let { { viewModel.signInBy(it) } }
    when (step) {
        SignInStep.SERVER -> {
            val servers by viewModel.servers.collectAsStateWithLifecycle()
            ServerSelection(
                adding = adding,
                address = viewModel.address,
                ui = ui,
                servers = servers,
                onFindServers = viewModel::findServers,
                onConnect = viewModel::connect,
                onChooseCertificate = chooseCertificate,
            )
        }
        SignInStep.OTHER_DEVICE -> {
            val state = heldOnLeaving(viewModel.otherDevice.collectAsStateWithLifecycle().value)
            OtherDeviceSignIn(address = viewModel.baseUrl, state = state, ui = ui, onNewCode = viewModel::newCode, onServer = toServer, onPassword = to(SignInStep.PASSWORD))
        }
        SignInStep.PASSWORD -> {
            val ways by viewModel.ways.collectAsStateWithLifecycle()
            val byToken by viewModel.byToken.collectAsStateWithLifecycle()
            PasswordSignIn(
                address = viewModel.baseUrl,
                username = viewModel.username,
                password = viewModel.password,
                accessToken = viewModel.accessToken,
                byToken = byToken,
                onByToken = viewModel::useToken,
                ui = ui,
                ways = ways,
                waysActions = remember(viewModel) { OtherWaysActions(viewModel::signInWith, viewModel::askForApproval, viewModel::cancelOtherWay) },
                onSignIn = viewModel::signIn,
                onServer = toServer,
                onOtherDevice = to(SignInStep.OTHER_DEVICE),
                onChooseCertificate = chooseCertificate,
            )
        }
    }
}
