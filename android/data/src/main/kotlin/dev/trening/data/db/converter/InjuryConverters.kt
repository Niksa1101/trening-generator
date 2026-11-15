package dev.trening.data.db.converter

import androidx.room.TypeConverter

// T033: konverteri za DB 3.7-3.9 (povreda, prelazne faze, specijalizacija); enum-i iz `:engine` (D100).
// Dodaj `@TypeConverter` metode koje koriste `enumCodec`; svaki tip se konvertuje u tačno jednom holderu.
// Room odbija holder bez ijedne metode, pa skelet nosi placeholder: obriši ga čim dodaš prvi pravi konverter.
class InjuryConverters {
    @TypeConverter
    fun placeholderToText(value: InjuryConverterPlaceholder?): String? = value?.text

    @TypeConverter
    fun textToPlaceholder(value: String?): InjuryConverterPlaceholder? = value?.let(::InjuryConverterPlaceholder)
}

/** Nikad se ne koristi u entitetima; postoji samo da holder prođe Room validaciju dok je skelet. */
data class InjuryConverterPlaceholder(
    val text: String,
)
