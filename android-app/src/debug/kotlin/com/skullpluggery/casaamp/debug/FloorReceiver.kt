package com.skullpluggery.casaamp.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

// adb shell am broadcast -n com.skullpluggery.casaamp.dev/com.skullpluggery.casaamp.debug.FloorReceiver --es mode backdrop --ei seconds 10 (docs/dev-server.md)
class FloorReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.startActivity(
            Intent(context, FloorActivity::class.java)
                .putExtra(FloorActivity.MODE, intent.getStringExtra("mode") ?: FloorActivity.COLOR)
                .putExtra(FloorActivity.SECONDS, intent.getIntExtra("seconds", FloorActivity.DEFAULT_SECONDS))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
