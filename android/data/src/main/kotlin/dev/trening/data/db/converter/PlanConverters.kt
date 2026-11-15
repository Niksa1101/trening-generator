package dev.trening.data.db.converter

import androidx.room.TypeConverter

// T032: konverteri za DB 3.5-3.6 (plan, sesija); enum-i iz `:engine` (D100).
// Dodaj `@TypeConverter` metode koje koriste `enumCodec`; svaki tip se konvertuje u tačno jednom holderu.
// Room odbija holder bez ijedne metode, pa skelet nosi placeholder: obriši ga čim dodaš prvi pravi konverter.
class PlanConverters {
    @TypeConverter
    fun placeholderToText(value: PlanConverterPlaceholder?): String? = value?.text

    @TypeConverter
    fun textToPlaceholder(value: String?): PlanConverterPlaceholder? = value?.let(::PlanConverterPlaceholder)
}

/** Nikad se ne koristi u entitetima; postoji samo da holder prođe Room validaciju dok je skelet. */
data class PlanConverterPlaceholder(
    val text: String,
)
