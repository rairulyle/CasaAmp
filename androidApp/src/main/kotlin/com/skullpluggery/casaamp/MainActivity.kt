package com.skullpluggery.casaamp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.tv.CasaAmpRoot
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {
    private val session: MaSession by inject()
    private val client: MaClient by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CasaAmpTheme {
                CasaAmpRoot()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (session.state.value is SessionState.Ready) lifecycleScope.launch { client.verify() }
    }
}
