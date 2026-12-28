package com.skullpluggery.casaamp.tags

import android.content.Context
import android.nfc.FormatException
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import android.nfc.tech.TagTechnology
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.skullpluggery.casaamp.ui.common.isTelevision
import java.io.IOException

private const val READER_FLAGS =
    NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V

private const val TAG_GONE_MILLIS = 1_000

enum class TagWriteResult { WRITTEN, NOT_WRITABLE, TOO_SMALL, FAILED }

internal fun offersTagWriting(television: Boolean, hasNfc: Boolean, switchedOn: Boolean): Boolean = !television && hasNfc && switchedOn

/* Null when the tag takes it. */
internal fun tagRefusal(writable: Boolean, capacity: Int, size: Int): TagWriteResult? = when {
    !writable -> TagWriteResult.NOT_WRITABLE
    size > capacity -> TagWriteResult.TOO_SMALL
    else -> null
}

/* Looked at again on every return to the app: NFC can be switched off in the meantime. */
@Composable
fun rememberOffersTagWriting(): Boolean {
    val context = LocalContext.current
    var offered by remember { mutableStateOf(false) }
    LifecycleResumeEffect(context) {
        val adapter = NfcAdapter.getDefaultAdapter(context)
        offered = offersTagWriting(isTelevision(context), hasNfc = adapter != null, switchedOn = adapter?.isEnabled == true)
        onPauseOrDispose {}
    }
    return offered
}

/* Writes `text` to every tag held to the device while this is on screen; until then the system hands tags to no one else.
   `onResult` is called on a thread of its own. */
@Composable
fun WritesTags(text: String, onResult: (TagWriteResult) -> Unit) {
    val activity = LocalActivity.current ?: return
    val latestText by rememberUpdatedState(text)
    val latestOnResult by rememberUpdatedState(onResult)
    LifecycleResumeEffect(activity) {
        val adapter = NfcAdapter.getDefaultAdapter(activity)
        adapter?.enableReaderMode(
            activity,
            { tag ->
                val result = write(tag, messageOf(activity, latestText))
                /* Still at the device when the panel closes, the tag would otherwise count as tapped and start to play. */
                adapter.ignore(tag, TAG_GONE_MILLIS, null, null)
                latestOnResult(result)
            },
            READER_FLAGS,
            null,
        )
        onPauseOrDispose { adapter?.disableReaderMode(activity) }
    }
}

private fun messageOf(context: Context, text: String) =
    NdefMessage(NdefRecord.createUri(text), NdefRecord.createApplicationRecord(context.packageName))

private fun write(tag: Tag, message: NdefMessage): TagWriteResult {
    val ndef = Ndef.get(tag)
    val blank = NdefFormatable.get(tag)
    return when {
        ndef != null -> tagRefusal(ndef.isWritable, ndef.maxSize, message.byteArrayLength) ?: ndef.writing { writeNdefMessage(message) }
        blank != null -> blank.writing { format(message) }
        else -> TagWriteResult.NOT_WRITABLE
    }
}

private fun <T : TagTechnology> T.writing(write: T.() -> Unit): TagWriteResult = try {
    use {
        connect()
        write()
    }
    TagWriteResult.WRITTEN
} catch (_: IOException) {
    TagWriteResult.FAILED
} catch (_: FormatException) {
    TagWriteResult.FAILED
} catch (_: SecurityException) {
    /* The tag left and came back in the meantime. */
    TagWriteResult.FAILED
}
