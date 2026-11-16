package dev.trening.data.db.constraint

/**
 * Gradivni blokovi za `Constraint.condition`: svi vraćaju SQL izraz koji je istinit kad je vrednost NEVAŽEĆA.
 * NULL vrednosti prolaze (da kolona bude obavezna, to već kaže NOT NULL u šemi), osim gde piše drugačije.
 */
object ConstraintSql {
    private const val DATE_GLOB = "[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]"

    /** Enum kolona sa vrednošću van dozvoljenih kodova (kodovi dolaze iz Kotlin enum-a, nikad ručno). */
    fun notIn(
        column: String,
        codes: Iterable<String>,
    ): String {
        val list = codes.joinToString(",") { "'${it.replace("'", "''")}'" }
        return "NEW.$column IS NOT NULL AND NEW.$column NOT IN ($list)"
    }

    /** Celobrojna kolona van zatvorenog opsega. */
    fun notBetween(
        column: String,
        min: Long,
        max: Long,
    ): String = "NEW.$column IS NOT NULL AND (NEW.$column < $min OR NEW.$column > $max)"

    /**
     * Tekstualni datum koji nije oblika `YYYY-MM-DD` ili ne postoji u kalendaru (DB 1.3).
     * Modifikator `'+0 days'` je obavezan: goli `date()` ostavlja `2026-02-31` nepromenjen, a sa modifikatorom ga
     * normalizuje u `2026-03-03`; za `2026-13-01` vraća NULL. U oba slučaja se razlikuje od ulaza.
     */
    fun badDate(column: String): String =
        "NEW.$column IS NOT NULL AND (NEW.$column NOT GLOB '$DATE_GLOB' OR date(NEW.$column, '+0 days') IS NOT NEW.$column)"

    /** Tekst koji nije ispravan JSON (`json_valid`, DB 1.5). */
    fun badJson(column: String): String = "NEW.$column IS NOT NULL AND json_valid(NEW.$column) = 0"

    /** Marker mora biti NULL ili 1 (DB 1.6). */
    fun badMarker(column: String): String = "NEW.$column IS NOT NULL AND NEW.$column <> 1"
}
