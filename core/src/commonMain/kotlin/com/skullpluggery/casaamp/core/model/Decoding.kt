package com.skullpluggery.casaamp.core.model

import com.skullpluggery.casaamp.core.api.maJson
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.serializer
import kotlin.concurrent.Volatile

/** Told the type and number of elements a list lost because they could not be read, never their content. */
@Volatile var onUnreadable: ((type: String, count: Int) -> Unit)? = null

inline fun <reified T> decodeList(element: JsonElement?): List<T> = decodeList(element, maJson.serializersModule.serializer<T>())

/* One element a newer server or a provider shapes differently must not cost the others. */
fun <T> decodeList(element: JsonElement?, serializer: KSerializer<T>): List<T> {
    val elements = (element as? JsonArray).orEmpty()
    val read = elements.map { runCatching { maJson.decodeFromJsonElement(serializer, it) } }.filter { it.isSuccess }.map { it.getOrThrow() }
    if (read.size < elements.size) onUnreadable?.invoke(serializer.descriptor.serialName.substringAfterLast('.'), elements.size - read.size)
    return read
}

internal class LenientList<T>(private val element: KSerializer<T>) : KSerializer<List<T>> {
    private val strict = ListSerializer(element)
    override val descriptor: SerialDescriptor = strict.descriptor

    override fun deserialize(decoder: Decoder): List<T> = decodeList((decoder as JsonDecoder).decodeJsonElement(), element)

    override fun serialize(encoder: Encoder, value: List<T>) = encoder.encodeSerializableValue(strict, value)
}
