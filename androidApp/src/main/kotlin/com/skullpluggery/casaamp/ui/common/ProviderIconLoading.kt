package com.skullpluggery.casaamp.ui.common

import coil3.ImageLoader
import coil3.asImage
import coil3.decode.BitmapFactoryDecoder
import coil3.decode.DataSource
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import coil3.size.pxOrElse
import com.skullpluggery.casaamp.core.providers.ProviderIconRef
import com.skullpluggery.casaamp.core.providers.ProvidersRepository
import com.skullpluggery.casaamp.core.providers.SVG_MIME
import kotlinx.coroutines.CancellationException
import okio.Buffer

class NoProviderIconException(ref: ProviderIconRef) : IllegalStateException("No ${ref.variant.wire} icon for ${ref.domain}")

/* The server sends provider icons over its authenticated WebSocket, not over HTTP; the repository asks for and
   remembers the bytes. An svg is checked and drawn here at the size shown; a png is decoded by Coil at that size.
   Coil keeps the result in memory. */
class ProviderIconFetcher(
    private val ref: ProviderIconRef,
    private val options: Options,
    private val providers: () -> ProvidersRepository,
    private val svgAcceptable: (ByteArray) -> Boolean,
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        if (ref in FailedProviderIcons.refs) throw NoProviderIconException(ref)
        val image = providers().icon(ref) ?: throw NoProviderIconException(ref)
        if (image.mimeType == SVG_MIME) {
            val px = iconRenderPx(options.size.width.pxOrElse { 0 }, options.size.height.pxOrElse { 0 })
            val bitmap = renderOnce(ref, FailedProviderIcons.refs, { svgAcceptable(image.bytes) }) { renderSvgIcon(image.bytes, px) }
            return ImageFetchResult(bitmap.asImage(), isSampled = true, dataSource = DataSource.NETWORK)
        }
        return SourceFetchResult(
            source = ImageSource(Buffer().write(image.bytes), options.fileSystem),
            mimeType = image.mimeType,
            dataSource = DataSource.NETWORK,
        )
    }

    class Factory(
        private val providers: () -> ProvidersRepository,
        private val svgAcceptable: (ByteArray) -> Boolean,
    ) : Fetcher.Factory<ProviderIconRef> {
        override fun create(data: ProviderIconRef, options: Options, imageLoader: ImageLoader): Fetcher =
            ProviderIconFetcher(data, options, providers, svgAcceptable)
    }
}

const val PROVIDER_ICON_KEY_PREFIX = "provider-icon:"

class ProviderIconKeyer : Keyer<ProviderIconRef> {
    override fun key(data: ProviderIconRef, options: Options): String =
        "$PROVIDER_ICON_KEY_PREFIX${data.serverId}:${data.domain}:${data.variant.wire}"
}

/* Set on icon requests only, for png icons: svg icons are drawn by the fetcher under a budget, and the image loader
   has no svg decoder, so artwork from any host is never parsed as svg. Whatever goes wrong while decoding, running
   out of memory included, is a failed icon, drawn as the generic one. */
class ProviderIconDecoderFactory : Decoder.Factory {
    private val bitmap = BitmapFactoryDecoder.Factory()

    override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? =
        bitmap.create(result, options, imageLoader)?.let(::GuardedDecoder)
}

class IconDecodeFailedException(cause: Throwable) : IllegalStateException("The icon could not be decoded", cause)

private class GuardedDecoder(private val decoder: Decoder) : Decoder {
    override suspend fun decode(): DecodeResult? = try {
        decoder.decode()
    } catch (e: CancellationException) {
        throw e
    } catch (e: OutOfMemoryError) {
        throw IconDecodeFailedException(e)
    } catch (e: Exception) {
        throw IconDecodeFailedException(e)
    }
}

fun forgetProviderIcons(imageLoader: ImageLoader) {
    FailedProviderIcons.refs.clear()
    val cache = imageLoader.memoryCache ?: return
    cache.keys.filter { it.key.startsWith(PROVIDER_ICON_KEY_PREFIX) }.forEach(cache::remove)
}
