package de.tiktak.grocman.core.network

import java.time.Instant
import java.time.format.DateTimeParseException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.modules.SerializersModule

/**
 * JSON as the server's contract defines it (API-C): every value has its JSON type (no lenient parsing, no coercion),
 * required properties must be present, instants are ISO-8601 strings. Absent optional properties are not sent, which
 * is what `PATCH /me` needs (absent = unchanged). Unknown properties in answers are ignored so that an older app keeps
 * working with a newer server; unknown enum values become `unknown_default_open_api` (generator option).
 */
object ApiJson {
    val json: Json = Json {
        isLenient = false
        coerceInputValues = false
        explicitNulls = false
        encodeDefaults = false
        ignoreUnknownKeys = true
        serializersModule = SerializersModule { contextual(Instant::class, InstantSerializer) }
    }
}

/** `java.time.Instant` as ISO-8601 string, e.g. `2026-12-18T10:15:30.123456Z`. */
object InstantSerializer : KSerializer<Instant> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("java.time.Instant", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(value.toString())

    override fun deserialize(decoder: Decoder): Instant {
        val text = decoder.decodeString()
        return try {
            Instant.parse(text)
        } catch (invalid: DateTimeParseException) {
            throw SerializationException("Not an ISO-8601 instant: $text", invalid)
        }
    }
}
