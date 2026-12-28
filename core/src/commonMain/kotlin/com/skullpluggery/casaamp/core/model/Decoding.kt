package com.skullpluggery.casaamp.core.model

import com.skullpluggery.casaamp.core.api.maJson
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.serializer
import kotlin.concurrent.Volatile

/** Told the type and number of elements a list lost because they could not be read, never their content. */
@Volatile var onUnreadable: ((type: String, count: Int) -> Unit)? = null

inline fun <reified T> decodeList(element: JsonElement?): List<T> = decodeList(element, maJson.serializersModule.serializer<T>())

/* One element a newer server or a provider shapes differently must not cost the others. */
fun <T> decodeList(element: JsonElement?, serializer: KSerializer<T>): List<T> = readEach(element, serializer).mapNotNull { it.getOrNull() }

/* Anything but a list counts as one unreadable element; null is an empty list. */
private fun <T> readEach(element: JsonElement?, serializer: KSerializer<T>): List<Result<T>> {
    val elements = element as? JsonArray ?: listOfNotNull(element.takeUnless { it is JsonNull })
    val read = if (element is JsonArray) {
        elements.map { runCatching { maJson.decodeFromJsonElement(serializer, it) } }
    } else {
        elements.map { Result.failure(SerializationException("not a list")) }
    }
    val unreadable = read.count { it.isFailure }
    if (unreadable > 0) onUnreadable?.invoke(serializer.descriptor.serialName.substringAfterLast('.'), unreadable)
    return read
}

internal class LenientList<T>(private val element: KSerializer<T>) : KSerializer<List<T>> {
    private val strict = ListSerializer(element)
    override val descriptor: SerialDescriptor = strict.descriptor

    override fun deserialize(decoder: Decoder): List<T> = decodeList((decoder as JsonDecoder).decodeJsonElement(), element)

    override fun serialize(encoder: Encoder, value: List<T>) = encoder.encodeSerializableValue(strict, value)
}

/* An artist that cannot be read keeps its place, without a name or a page: the next one must not pass for the main artist. */
internal object CreditedArtists : KSerializer<List<MediaItem>> {
    private val strict by lazy { ListSerializer(MediaItem.serializer()) }
    override val descriptor: SerialDescriptor get() = strict.descriptor

    override fun deserialize(decoder: Decoder): List<MediaItem> =
        readEach((decoder as JsonDecoder).decodeJsonElement(), MediaItem.serializer()).map { it.getOrDefault(MediaItem(itemId = "")) }

    override fun serialize(encoder: Encoder, value: List<MediaItem>) = encoder.encodeSerializableValue(strict, value)
}

/* The authors and narrators of a book, each an artist of the library or only a name. */
internal object CreditedNames : KSerializer<List<String>> {
    private val strict = ListSerializer(String.serializer())
    override val descriptor: SerialDescriptor = strict.descriptor

    override fun deserialize(decoder: Decoder): List<String> =
        ((decoder as JsonDecoder).decodeJsonElement() as? JsonArray).orEmpty()
            .mapNotNull { ((it as? JsonObject)?.get("name") ?: it) as? JsonPrimitive }
            .mapNotNull { it.contentOrNull?.takeIf(String::isNotBlank) }

    override fun serialize(encoder: Encoder, value: List<String>) = encoder.encodeSerializableValue(strict, value)
}
