package dev.trening.data.db.constraint

/** Događaj na koji se trigger vezuje; sufiks imena trigera je `_i`, `_u` ili `_d`. */
enum class ConstraintEvent(
    val sqlKeyword: String,
    val suffix: String,
) {
    INSERT("INSERT", "i"),
    UPDATE("UPDATE", "u"),
    DELETE("DELETE", "d"),
}

/**
 * Jedna provera u bazi (DB 1.5), realizovana kao `BEFORE` trigger sa `RAISE(ABORT, <name>)`.
 *
 * @property table tabela na kojoj trigger živi.
 * @property name ime provere, `chk_<tabela>_<šta>` (vrednosti, opsezi, markeri) ili `imm_<tabela>_<šta>`
 *   (nepromenljivost). Trigger dobija sufiks događaja (`chk_session_status_i`), a poruka greške je samo [name].
 * @property condition SQL izraz koji je istinit kad je red **nevažeći** (WHEN klauzula); u njemu se koriste
 *   `NEW.<kolona>` (INSERT, UPDATE) i `OLD.<kolona>` (UPDATE, DELETE).
 * @property columns za UPDATE: trigger se aktivira samo kad se promeni neka od ovih kolona (`UPDATE OF ...`);
 *   prazno znači bilo koja izmena.
 * @property events događaji na kojima važi; podrazumevano INSERT i UPDATE (`chk_*`), a `imm_*` obično
 *   UPDATE i/ili DELETE.
 */
data class Constraint(
    val table: String,
    val name: String,
    val condition: String,
    val columns: List<String> = emptyList(),
    val events: Set<ConstraintEvent> = setOf(ConstraintEvent.INSERT, ConstraintEvent.UPDATE),
) {
    init {
        require(NAME_PATTERN.matches(name)) { "Ime provere mora biti chk_* ili imm_* (mala slova, cifre, _): $name" }
        require(IDENTIFIER_PATTERN.matches(table)) { "Neispravno ime tabele: $table" }
        require(columns.all(IDENTIFIER_PATTERN::matches)) { "Neispravno ime kolone u $name: $columns" }
        require(condition.isNotBlank()) { "Prazan uslov u $name" }
        require(events.isNotEmpty()) { "Provera $name nema nijedan događaj" }
    }

    /**
     * Uslov zove SQLite JSON funkciju (`json_valid`...). Robolectric nativni SQLite (3.32) nema JSON, pa takve
     * provere izostaju iz Robolectric baza (`DbConstraints.withoutJson`); na uređaju ih daje SQLCipher.
     */
    val usesJsonFunctions: Boolean get() = JSON_CALL.containsMatchIn(condition)

    /** Imena triggera koje ova provera pravi, po događaju. */
    fun triggerNames(): List<String> = events.sortedBy(ConstraintEvent::ordinal).map { "${name}_${it.suffix}" }

    /** `CREATE TRIGGER` naredbe, jedna po događaju. */
    fun createSql(): List<String> =
        events.sortedBy(ConstraintEvent::ordinal).map { event ->
            val updateOf = columns.takeIf { event == ConstraintEvent.UPDATE && it.isNotEmpty() }
            val of = updateOf?.joinToString(prefix = " OF ").orEmpty()
            "CREATE TRIGGER ${name}_${event.suffix} BEFORE ${event.sqlKeyword}$of ON $table " +
                "WHEN $condition BEGIN SELECT RAISE(ABORT, '$name'); END"
        }

    companion object {
        private val NAME_PATTERN = Regex("(chk|imm)_[a-z0-9_]+")
        private val JSON_CALL = Regex("""\bjson\w*\s*\(""", RegexOption.IGNORE_CASE)
        private val IDENTIFIER_PATTERN = Regex("[a-z][a-z0-9_]*")
    }
}
