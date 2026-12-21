package com.skullpluggery.casaamp.ui.common

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import com.skullpluggery.casaamp.core.providers.ProviderIconRef
import com.skullpluggery.casaamp.core.providers.ProvidersRepository
import okio.Buffer

class NoProviderIconException(ref: ProviderIconRef) : IllegalStateException("No ${ref.variant.wire} icon for ${ref.domain}")

/* The server sends provider icons over its authenticated WebSocket, not over HTTP; the repository asks for and
   remembers the bytes, and Coil decodes them (svg or png) at the size drawn and keeps the result in memory. */
class ProviderIconFetcher(
    private val ref: ProviderIconRef,
    private val options: Options,
    private val providers: () -> ProvidersRepository,
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val image = providers().icon(ref) ?: throw NoProviderIconException(ref)
        return SourceFetchResult(
            source = ImageSource(Buffer().write(image.bytes), options.fileSystem),
            mimeType = image.mimeType,
            dataSource = DataSource.NETWORK,
        )
    }

    class Factory(private val providers: () -> ProvidersRepository) : Fetcher.Factory<ProviderIconRef> {
        override fun create(data: ProviderIconRef, options: Options, imageLoader: ImageLoader): Fetcher =
            ProviderIconFetcher(data, options, providers)
    }
}

class ProviderIconKeyer : Keyer<ProviderIconRef> {
    override fun key(data: ProviderIconRef, options: Options): String = "provider-icon:${data.domain}:${data.variant.wire}"
}
