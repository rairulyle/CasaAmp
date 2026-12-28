package com.skullpluggery.casaamp.tags

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.nfc.NfcAdapter
import android.os.Bundle
import com.skullpluggery.casaamp.MainActivity
import com.skullpluggery.casaamp.core.tags.TAG_SCHEME
import com.skullpluggery.casaamp.core.tags.TagTaps
import org.koin.android.ext.android.inject

/* The text of a tag that the system read; null for anything else that starts the app. */
internal fun tagTextOf(action: String?, data: String?, hasTag: Boolean): String? =
    data?.takeIf { action == NfcAdapter.ACTION_NDEF_DISCOVERED && hasTag && it.startsWith("$TAG_SCHEME://") }

/* Where the system brings a tapped tag. The manifest lets only the system's NFC service start it, which no action or
   extra could prove: an app can put any of them in an intent. It is apart from MainActivity because that one is open to
   every launcher. */
class TagTapActivity : Activity() {
    private val taps: TagTaps by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tagTextOf(intent.action, intent.dataString, intent.hasExtra(NfcAdapter.EXTRA_TAG))?.let(taps::tap)
        startActivity(Intent.makeMainActivity(ComponentName(this, MainActivity::class.java)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}
