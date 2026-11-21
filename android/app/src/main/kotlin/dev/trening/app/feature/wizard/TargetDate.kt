package dev.trening.app.feature.wizard

import java.time.DateTimeException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

/** Ishod provere datuma cilja (opciono polje koraka `goals`). */
sealed interface TargetDate {
    /** Polje je prazno: nema datuma. */
    data object None : TargetDate

    data class Valid(
        val date: LocalDate,
    ) : TargetDate

    /** Tekst nije datum u obliku `d.M.gggg`. */
    data object Malformed : TargetDate

    /** Datum je danas ili ranije. */
    data object NotInFuture : TargetDate

    companion object {
        private val FORMAT = DateTimeFormatter.ofPattern("d.M.uuuu").withResolverStyle(ResolverStyle.STRICT)

        /** [today] je ulaz (sat aplikacije), nikad sistemsko vreme. */
        fun parse(
            text: String,
            today: LocalDate,
        ): TargetDate {
            val cleaned = text.trim().trimEnd('.').trim()
            if (cleaned.isEmpty()) return None
            val date =
                try {
                    LocalDate.parse(cleaned.replace(" ", ""), FORMAT)
                } catch (_: DateTimeException) {
                    return Malformed
                }
            return if (date.isAfter(today)) Valid(date) else NotInFuture
        }
    }
}
