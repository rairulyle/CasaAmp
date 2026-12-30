/*
 * Contains sizes adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 079c5e5d62fab52bf21e2bcc5acfa12a40e1fb75, file app/src/main/kotlin/com/mochyy/mochymusic/car/CarImages.kt (the size of a
 * cover and of its corners), licensed under the GNU General Public License, version 3. The rest is CasaAmp's own.
 */
package com.skullpluggery.casaamp.car

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.transformations
import coil3.size.Scale
import coil3.toBitmap
import coil3.transform.RoundedCornersTransformation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.io.FileNotFoundException
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

private const val COVER_PX = 320
private const val CORNER_PX = 36f
private const val ROUNDED = "rounded"
private const val PLAIN = "plain"
private const val KNOWN_COVERS = 4_000
private val loadWait = 10.seconds

private fun mimeOf(rounded: Boolean) = if (rounded) "image/png" else "image/jpeg"

/* A car loads pictures itself, but only from an app on this device, and could not present a client certificate either. The
   provider is open to any app, so it knows a cover only by a made-up name: it opens no address it is given, and tells none. */
class CarArtProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val rounded = uri.pathSegments.firstOrNull() == ROUNDED
        val cover = uri.lastPathSegment?.let(covers::get)?.takeIf { mode == "r" }?.let { load(it, rounded) } ?: throw FileNotFoundException()
        return openPipeHelper(uri, mimeOf(rounded), null, cover) { output, _, _, _, bitmap ->
            runCatching {
                ParcelFileDescriptor.AutoCloseOutputStream(output).use { bitmap?.compress(if (rounded) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 90, it) }
            }
        }
    }

    private fun load(url: String, rounded: Boolean): Bitmap? = runBlocking {
        val context = context ?: return@runBlocking null
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(COVER_PX)
            .scale(Scale.FILL)
            .allowHardware(false)
            .apply { if (rounded) transformations(RoundedCornersTransformation(CORNER_PX)) }
            .build()
        withTimeoutOrNull(loadWait) { (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap() }
    }

    override fun getType(uri: Uri): String = mimeOf(uri.pathSegments.firstOrNull() == ROUNDED)

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int = 0

    companion object {
        private val covers = LruCache<String, String>(KNOWN_COVERS)

        /* New with each start of the app, so nobody can work out a name to ask whether a cover was shown. */
        private val salt = UUID.randomUUID().toString()

        /** `rounded` where the car draws the picture as it is; else it gives it corners of its own. */
        fun uriOf(context: Context, url: String, rounded: Boolean = false): Uri {
            val name = UUID.nameUUIDFromBytes("$salt$url".toByteArray()).toString()
            covers.put(name, url)
            return Uri.Builder().scheme("content").authority("${context.packageName}.covers").appendPath(if (rounded) ROUNDED else PLAIN).appendPath(name).build()
        }
    }
}
