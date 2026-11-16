package dev.trening.engine.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * `LocalDate` kao ISO `YYYY-MM-DD` string (v2 modeli, `@file:UseSerializers`). `LocalDate.toString`/`parse`
 * ne zavise od locale-a ni zone. Legacy modeli (T004) i dalje imaju datume kao `String`.
 */
object LocalDateIso : KSerializer<LocalDate> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("dev.trening.LocalDate", PrimitiveKind.STRING)

    override fun serialize(
        encoder: Encoder,
        value: LocalDate,
    ) = encoder.encodeString(value.toString())

    override fun deserialize(decoder: Decoder): LocalDate {
        val text = decoder.decodeString()
        return try {
            LocalDate.parse(text)
        } catch (e: DateTimeParseException) {
            throw EngineException("invalid_date", "Neispravan datum: $text")
        }
    }
}
