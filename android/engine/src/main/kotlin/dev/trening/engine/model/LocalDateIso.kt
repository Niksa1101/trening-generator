package dev.trening.engine.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.DateTimeException
import java.time.LocalDate

private val ISO_DATE = Regex("""^(\d{4})-(\d{2})-(\d{2})$""")

private const val YEAR_WIDTH = 4

/**
 * Jedini ISO kodek datuma `YYYY-MM-DD` u engine-u (JSON, `calendar/`, pecat). Strog je kao TS: tacno 4 cifre
 * godine, 2 cifre meseca i dana, bez znaka i prosirene godine (`LocalDate.parse` bi prihvatio `+10000-01-01`
 * i `-0001-01-01`). Ne zavisi od locale-a ni zone. Legacy modeli (T004) i dalje imaju datume kao `String`.
 */
object LocalDateIso : KSerializer<LocalDate> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("dev.trening.LocalDate", PrimitiveKind.STRING)

    /**
     * `YYYY-MM-DD` -> `LocalDate`. Pogresan oblik ili nepostojeci datum -> `EngineException("invalid_date")`
     * (isti kod i tekst poruke kao TS `EngineError`).
     */
    fun parse(iso: String): LocalDate {
        val match = ISO_DATE.matchEntire(iso)
        if (match == null) throw EngineException("invalid_date", "Datum mora biti YYYY-MM-DD: $iso")
        val (year, month, day) = match.destructured
        return try {
            LocalDate.of(year.toInt(), month.toInt(), day.toInt())
        } catch (_: DateTimeException) {
            throw EngineException("invalid_date", "Nepostojeći datum: $iso")
        }
    }

    /** `LocalDate` -> `YYYY-MM-DD` (godina dopunjena nulama na 4 cifre, kao TS `fromDayNumber`). */
    fun format(date: LocalDate): String {
        val year = date.year.toString().padStart(YEAR_WIDTH, '0')
        val month = date.monthValue.toString().padStart(2, '0')
        val day = date.dayOfMonth.toString().padStart(2, '0')
        return "$year-$month-$day"
    }

    override fun serialize(
        encoder: Encoder,
        value: LocalDate,
    ) = encoder.encodeString(format(value))

    override fun deserialize(decoder: Decoder): LocalDate = parse(decoder.decodeString())
}
