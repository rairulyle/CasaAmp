package com.skullpluggery.casaamp.core.api

import kotlinx.coroutines.flow.Flow

interface MaSocket {
    val incoming: Flow<String>
    suspend fun send(text: String)
    suspend fun close()
}

fun interface MaSocketFactory {
    suspend fun open(url: String): MaSocket
}
