package dev.trening.data.db.converter

import androidx.room.TypeConverter
import java.time.Instant
import java.time.LocalDate

/**
 * Zajednički konverteri (DB 1.3): trenutak je epoch ms UTC, lokalni dan je `YYYY-MM-DD`.
 * Dan se nikad ne preračunava između zona; `LocalDate.toString()` je uvek ISO format.
 */
class CommonConverters {
    @TypeConverter
    fun instantToEpochMs(value: Instant?): Long? = value?.toEpochMilli()

    @TypeConverter
    fun epochMsToInstant(value: Long?): Instant? = value?.let(Instant::ofEpochMilli)

    @TypeConverter
    fun localDateToText(value: LocalDate?): String? = value?.toString()

    @TypeConverter
    fun textToLocalDate(value: String?): LocalDate? = value?.let(LocalDate::parse)
}
