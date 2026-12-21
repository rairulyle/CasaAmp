package com.skullpluggery.casaamp.core.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.roundToInt

/*
 * Every whole number the app reads from the server. The server types them as int but passes on what a provider
 * gave it (a duration of 215.4, a Qobuz sample rate of 44100.0), so any JSON number is taken, rounded. Anything
 * that is not a number fails as a serialization error, like any other malformed value.
 */
internal object WholeNumber : KSerializer<Int> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("WholeNumber", PrimitiveKind.INT)

    override fun deserialize(decoder: Decoder): Int {
        val element = (decoder as? JsonDecoder)?.decodeJsonElement() ?: return decoder.decodeInt()
        val number = (element as? JsonPrimitive)?.doubleOrNull?.takeUnless { it.isNaN() }
            ?: throw SerializationException("Expected a number, got $element")
        return number.roundToInt()
    }

    override fun serialize(encoder: Encoder, value: Int) = encoder.encodeInt(value)
}
