package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.providers.ProviderSource

/* A source a list can be narrowed to; `provider` is null for the library. `key` is how a choice is stored: a streaming
   service is one source whatever its accounts, so its key is its domain. */
data class SourceOption(val key: String, val provider: ProviderSource?, val instances: List<String> = emptyList())

internal val librarySource = SourceOption(LIBRARY, provider = null)

/* `current` is null for all sources. */
data class SourceChoice(val options: List<SourceOption> = emptyList(), val current: SourceOption? = null)

/* One source is no choice. A stored source that is not among the options stays stored and means all of them here. */
fun sourceChoiceOf(options: List<SourceOption>, storedKey: String?): SourceChoice =
    if (options.size > 1) SourceChoice(options, options.firstOrNull { it.key == storedKey }) else SourceChoice()
