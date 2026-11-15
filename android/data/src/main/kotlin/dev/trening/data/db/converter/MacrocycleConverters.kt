package dev.trening.data.db.converter

import androidx.room.TypeConverter

// T031: konverteri za DB 3.2-3.4 (makrociklus, ciklus, testovi, training max); enum-i iz `:engine` (D100).
// Dodaj `@TypeConverter` metode koje koriste `enumCodec`; svaki tip se konvertuje u tačno jednom holderu.
// Room odbija holder bez ijedne metode, pa skelet nosi placeholder: obriši ga čim dodaš prvi pravi konverter.
class MacrocycleConverters {
    @TypeConverter
    fun placeholderToText(value: MacrocycleConverterPlaceholder?): String? = value?.text

    @TypeConverter
    fun textToPlaceholder(value: String?): MacrocycleConverterPlaceholder? =
        value?.let(::MacrocycleConverterPlaceholder)
}

/** Nikad se ne koristi u entitetima; postoji samo da holder prođe Room validaciju dok je skelet. */
data class MacrocycleConverterPlaceholder(
    val text: String,
)
