package dev.trening.data.db.converter

import androidx.room.TypeConverter

// T030: konverteri za DB 3.1 i 3.10 (enum-i iz `:engine`, D100).
// Dodaj `@TypeConverter` metode koje koriste `enumCodec`; svaki tip se konvertuje u tačno jednom holderu.
// Room odbija holder bez ijedne metode, pa skelet nosi placeholder: obriši ga čim dodaš prvi pravi konverter.
class ProfileConverters {
    @TypeConverter
    fun placeholderToText(value: ProfileConverterPlaceholder?): String? = value?.text

    @TypeConverter
    fun textToPlaceholder(value: String?): ProfileConverterPlaceholder? = value?.let(::ProfileConverterPlaceholder)
}

/** Nikad se ne koristi u entitetima; postoji samo da holder prođe Room validaciju dok je skelet. */
data class ProfileConverterPlaceholder(
    val text: String,
)
