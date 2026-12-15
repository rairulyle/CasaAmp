package com.skullpluggery.casaamp.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.skullpluggery.casaamp.core.prefs.Preferences
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/* adb shell am broadcast -n com.skullpluggery.casaamp/.debug.DebugPreferencesReceiver --ez vinyl true --ez reduce_effects false */
class DebugPreferencesReceiver : BroadcastReceiver(), KoinComponent {
    private val preferences: Preferences by inject()

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.hasExtra("vinyl")) preferences.setVinylMode(intent.getBooleanExtra("vinyl", false))
        if (intent.hasExtra("reduce_effects")) preferences.setReduceEffects(intent.getBooleanExtra("reduce_effects", false))
    }
}
