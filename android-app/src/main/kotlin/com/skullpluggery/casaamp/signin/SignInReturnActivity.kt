package com.skullpluggery.casaamp.signin

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import com.skullpluggery.casaamp.MainActivity
import com.skullpluggery.casaamp.core.session.AppReturnLink
import org.koin.android.ext.android.inject

/* Any app or page can start this, so it takes nothing from the link: the right one only brings CasaAmp back over the browser. */
class SignInReturnActivity : Activity() {
    private val links: AppReturnLink by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (links.accepts(intent.dataString)) {
            val app = Intent.makeMainActivity(ComponentName(this, MainActivity::class.java))
            startActivity(app.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
        finish()
    }
}
