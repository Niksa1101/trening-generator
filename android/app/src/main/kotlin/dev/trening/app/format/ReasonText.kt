package dev.trening.app.format

import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.Modification
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.fromCode
import dev.trening.engine.periodization.HorizonWarning

// Srpski tekst razloga (TECH 4.7, F21.1, F22.2): engine vraca `ReasonCode` + argumente, a ovde nastaje recenica
// (npr. "Danas 2 serije manje zbog umora"). Tabela tekstova je iscrpan `when` nad `ReasonCode` u `ReasonTexts.kt`:
// nov kod bez teksta se ne kompajlira (README 5: novi kodovi dobijaju tekst tamo, na kraju grupe). Tekst radi i kad
// nekog argumenta nema (stariji zapisi) i nikad ne ispisuje "null".

/** Argumenti razloga (`Modification.args`): citanje sa fallback-om, bez izuzetaka. */
class ReasonArgs(
    private val map: Map<String, String>,
) {
    fun raw(key: String): String? = map[key]?.trim()?.takeIf { it.isNotEmpty() }

    /** Oznaka baze ("Z", "beep S") iz koda testa; nepoznat kod se ispisuje kakav jeste. */
    fun test(key: String = "test"): String? = raw(key)?.let { c -> fromCode<TestCode>(c)?.let(Labels::base) ?: c }

    fun int(key: String): Int? = raw(key)?.toIntOrNull()

    fun pct(key: String): String? = raw(key)?.toDoubleOrNull()?.let(::pctLabel)

    fun blockKind(key: String): String? = raw(key)?.let { c -> fromCode<BlockKind>(c)?.let(Labels::blockKind) ?: c }

    fun weekday(key: String): String? =
        raw(key)?.let { c -> fromCode<ScheduleDay>(c)?.let { Labels.scheduleDay(it).lowercase() } ?: c }

    fun region(key: String = "region"): String? =
        raw(key)?.let { c -> fromCode<BodyRegion>(c)?.let(Labels::region) ?: c }
}

/** Tekst jednog koda: `args` su kljucevi koje tekst cita (za proveru potpunosti), `render` gradi recenicu. */
class ReasonSpec(
    val args: Set<String>,
    val render: (ReasonArgs) -> String,
)

object ReasonText {
    /** Tekst razloga za kod i argumente. */
    fun of(
        code: ReasonCode,
        args: Map<String, String> = emptyMap(),
    ): String = reasonSpec(code).render(ReasonArgs(args))

    /** Tekst razloga izmene (F21.1: "zasto je doza ovakva"). */
    fun of(modification: Modification): String = of(modification.reason, modification.args)

    /** Upozorenje horizonta makrociklusa (`macrocycle_extend` / `macrocycle_fewer_cycles`, AT27). */
    fun of(warning: HorizonWarning): String =
        of(
            warning.suggestion,
            mapOf(
                "requiredWeeks" to warning.requiredWeeks.toString(),
                "horizonWeeks" to warning.horizonWeeks.toString(),
                "extensionWeeks" to warning.extensionWeeks.toString(),
                "fittingCycles" to warning.fittingCycles.toString(),
            ),
        )

    /** Tekst i argumenti koje cita, za proveru potpunosti (test). */
    fun specOf(code: ReasonCode): ReasonSpec = reasonSpec(code)
}
