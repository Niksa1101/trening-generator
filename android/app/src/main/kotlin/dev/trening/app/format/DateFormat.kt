package dev.trening.app.format

import java.time.DayOfWeek
import java.time.LocalDate

// Datumi za prikaz (TECH 9.6, PRD 7): srpska latinica, "pon 16. nov". ISO dan je vec dan u Europe/Belgrade
// (DB 1), pa nema zone ni sata. Nazivi su tabele (sr-Latn CLDR), a ne `DateTimeFormatter`: JDK u testovima i ICU na
// telefonu se razlikuju u skracenicama, a ovde je tekst deo ugovora (D160-ui).

/** Stil datuma: `LONG` "sreda, 11. novembar 2026.", `MEDIUM` "sreda, 11. novembar", `SHORT` "sre 11. nov". */
enum class DateStyle { LONG, MEDIUM, SHORT, DAY_MONTH, WEEKDAY }

object DateFormat {
    private val WEEKDAY_LONG =
        mapOf(
            DayOfWeek.MONDAY to "ponedeljak",
            DayOfWeek.TUESDAY to "utorak",
            DayOfWeek.WEDNESDAY to "sreda",
            DayOfWeek.THURSDAY to "četvrtak",
            DayOfWeek.FRIDAY to "petak",
            DayOfWeek.SATURDAY to "subota",
            DayOfWeek.SUNDAY to "nedelja",
        )
    private val WEEKDAY_SHORT =
        mapOf(
            DayOfWeek.MONDAY to "pon",
            DayOfWeek.TUESDAY to "uto",
            DayOfWeek.WEDNESDAY to "sre",
            DayOfWeek.THURSDAY to "čet",
            DayOfWeek.FRIDAY to "pet",
            DayOfWeek.SATURDAY to "sub",
            DayOfWeek.SUNDAY to "ned",
        )
    private val MONTH_LONG =
        listOf(
            "januar",
            "februar",
            "mart",
            "april",
            "maj",
            "jun",
            "jul",
            "avgust",
            "septembar",
            "oktobar",
            "novembar",
            "decembar",
        )
    private val MONTH_SHORT =
        listOf(
            "jan",
            "feb",
            "mar",
            "apr",
            "maj",
            "jun",
            "jul",
            "avg",
            "sep",
            "okt",
            "nov",
            "dec",
        )

    fun format(
        date: LocalDate,
        style: DateStyle = DateStyle.MEDIUM,
    ): String {
        val day = date.dayOfMonth
        val month = date.monthValue - 1
        return when (style) {
            DateStyle.LONG -> "${WEEKDAY_LONG.getValue(date.dayOfWeek)}, $day. ${MONTH_LONG[month]} ${date.year}."
            DateStyle.MEDIUM -> "${WEEKDAY_LONG.getValue(date.dayOfWeek)}, $day. ${MONTH_LONG[month]}"
            DateStyle.SHORT -> "${WEEKDAY_SHORT.getValue(date.dayOfWeek)} $day. ${MONTH_SHORT[month]}"
            DateStyle.DAY_MONTH -> "$day. ${MONTH_SHORT[month]}"
            DateStyle.WEEKDAY -> WEEKDAY_LONG.getValue(date.dayOfWeek)
        }
    }

    /** ISO `YYYY-MM-DD` (kako engine nosi datume); neispravan ulaz baca `DateTimeParseException`. */
    fun format(
        iso: String,
        style: DateStyle = DateStyle.MEDIUM,
    ): String = format(LocalDate.parse(iso), style)

    /** "16. nov – 22. nov" */
    fun range(
        from: LocalDate,
        to: LocalDate,
    ): String = "${format(from, DateStyle.DAY_MONTH)} – ${format(to, DateStyle.DAY_MONTH)}"

    fun range(
        from: String,
        to: String,
    ): String = range(LocalDate.parse(from), LocalDate.parse(to))
}
