package dev.trening.engine.calendar

import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ScheduleDay
import java.time.DateTimeException
import java.time.LocalDate

// Cista kalendarska aritmetika (port `calendar.ts`). Datum je `LocalDate` (bez zone i sata); granica sa
// modelom i JSON-om je ISO string `YYYY-MM-DD` (isto kao TS). Dan = broj dana od 1970-01-01 (`toEpochDay`),
// nedelja pocinje ponedeljkom. `LocalDate.now()` se ne koristi: datum procene je ulaz (TECH 4.1).

private val ISO_DATE = Regex("""^(\d{4})-(\d{2})-(\d{2})$""")

private const val YEAR_WIDTH = 4

/**
 * `YYYY-MM-DD` -> `LocalDate`. Pogresan oblik ili nepostojeci datum -> `EngineException("invalid_date")`
 * (isti kod i tekst poruke kao TS `EngineError`).
 */
fun parseIsoDate(iso: String): LocalDate {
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
fun formatIsoDate(date: LocalDate): String {
    val year = date.year.toString().padStart(YEAR_WIDTH, '0')
    val month = date.monthValue.toString().padStart(2, '0')
    val day = date.dayOfMonth.toString().padStart(2, '0')
    return "$year-$month-$day"
}

/** Broj dana od 1970-01-01. */
fun toDayNumber(date: LocalDate): Int = Math.toIntExact(date.toEpochDay())

/** `YYYY-MM-DD` -> broj dana od 1970-01-01. Neispravan datum -> `EngineException("invalid_date")`. */
fun toDayNumber(iso: String): Int = toDayNumber(parseIsoDate(iso))

/** Broj dana od 1970-01-01 -> `LocalDate`. */
fun dateOfDayNumber(n: Int): LocalDate = LocalDate.ofEpochDay(n.toLong())

/** Broj dana -> `YYYY-MM-DD`. */
fun fromDayNumber(n: Int): String = formatIsoDate(dateOfDayNumber(n))

fun addDays(
    date: LocalDate,
    days: Int,
): LocalDate = date.plusDays(days.toLong())

fun addDays(
    iso: String,
    days: Int,
): String = formatIsoDate(addDays(parseIsoDate(iso), days))

/** Razlika u danima `b - a`. */
fun diffDays(
    a: LocalDate,
    b: LocalDate,
): Int = toDayNumber(b) - toDayNumber(a)

fun diffDays(
    a: String,
    b: String,
): Int = diffDays(parseIsoDate(a), parseIsoDate(b))

/** Indeks dana u nedelji: pon = 0 ... ned = 6 (1970-01-01 je cetvrtak). */
fun weekdayIndex(date: LocalDate): Int = date.dayOfWeek.value - 1

fun weekdayIndex(iso: String): Int = weekdayIndex(parseIsoDate(iso))

/** Dan rasporeda; `ScheduleDay.entries` ima isti redosled kao TS `SCHEDULE_DAYS` (ponedeljak prvi). */
fun weekdayOf(date: LocalDate): ScheduleDay = ScheduleDay.entries[weekdayIndex(date)]

fun weekdayOf(iso: String): ScheduleDay = weekdayOf(parseIsoDate(iso))
