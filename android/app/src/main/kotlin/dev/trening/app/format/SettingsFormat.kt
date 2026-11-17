package dev.trening.app.format

// Podesavanja (PRD F11, F7.4): cista pomocna logika forme tolerisanog volumena. Port `settings.ts`.

/** Rezultat parsiranja opcionog celog broja iz polja forme. */
sealed interface ParsedInt {
    data object Empty : ParsedInt

    data class Value(
        val value: Int,
    ) : ParsedInt

    /** Nije ceo broj >= 0: forma prijavljuje gresku. */
    data object Invalid : ParsedInt
}

object SettingsFormat {
    private val DIGITS = Regex("^[0-9]+$")

    /** "" -> prazno, ceo broj >= 0 -> broj, ostalo -> neispravno. */
    fun parseOptionalInt(v: String): ParsedInt {
        val t = v.trim()
        if (t.isEmpty()) return ParsedInt.Empty
        if (!DIGITS.matches(t)) return ParsedInt.Invalid
        return t.toIntOrNull()?.let { ParsedInt.Value(it) } ?: ParsedInt.Invalid
    }

    /** "5 po seriji · 170 ukupno po treningu" (F7.4). */
    fun toleratedSummary(
        repsPerSet: Int?,
        totalPerSession: Int?,
    ): String {
        val parts = mutableListOf<String>()
        if (repsPerSet != null) parts += "$repsPerSet po seriji"
        if (totalPerSession != null) parts += "$totalPerSession ukupno po treningu"
        return parts.joinToString(" · ").ifEmpty { "—" }
    }
}
