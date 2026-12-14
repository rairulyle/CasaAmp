package com.skullpluggery.casaamp.ui.tv

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Surface
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.ui.common.ConnectViewModel
import com.skullpluggery.casaamp.ui.tv.connect.ConnectScreen
import com.skullpluggery.casaamp.ui.tv.shell.ShellScreen
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun CasaAmpRoot() {
    val session = koinInject<MaSession>()
    val state by session.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    Surface(modifier = Modifier.fillMaxSize()) {
        when (state) {
            is SessionState.SignedOut -> ConnectRoute()
            else -> ShellScreen(state = state, onSignOut = { scope.launch { session.signOut() } })
        }
    }
}

@Composable
private fun ConnectRoute() {
    val viewModel = koinViewModel<ConnectViewModel>()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    ConnectScreen(
        ui = ui,
        onAddressChange = viewModel::onAddressChange,
        onUsernameChange = viewModel::onUsernameChange,
        onPasswordChange = viewModel::onPasswordChange,
        onSignIn = viewModel::signIn,
    )
}
