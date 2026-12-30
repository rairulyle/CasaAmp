package com.skullpluggery.casaamp.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import coil3.SingletonImageLoader
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.skullpluggery.casaamp.car.CarArtProvider
import com.skullpluggery.casaamp.core.image.ArtSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/* The media session's own loader opens connections of its own, which present no client certificate: its artwork comes
   through the app's image loader, like every other image. */
@UnstableApi
class SessionArtwork(private val context: Context, private val scope: CoroutineScope) : BitmapLoader {
    override fun supportsMimeType(mimeType: String): Boolean = Util.isBitmapFactorySupportedMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
        bitmap { BitmapFactory.decodeByteArray(data, 0, data.size) ?: error("not an image") }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = bitmap {
        val request = ImageRequest.Builder(context).data(CarArtProvider.addressOf(uri) ?: uri.toString()).size(ArtSize.S512.px).allowHardware(false).build()
        when (val result = SingletonImageLoader.get(context).execute(request)) {
            is SuccessResult -> result.image.toBitmap()
            is ErrorResult -> throw result.throwable
        }
    }

    private fun bitmap(load: suspend () -> Bitmap): ListenableFuture<Bitmap> {
        val future = SettableFuture.create<Bitmap>()
        val job = scope.launch { runCatching { load() }.onSuccess(future::set).onFailure(future::setException) }
        future.addListener({ if (future.isCancelled) job.cancel() }, Runnable::run)
        return future
    }
}
