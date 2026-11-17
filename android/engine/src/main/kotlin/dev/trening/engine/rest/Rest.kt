package dev.trening.engine.rest

import dev.trening.engine.canonical.jsNumberToString
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.formula.normalize
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.TemplateId
import kotlinx.serialization.Serializable
import kotlin.math.ceil

// Pauze po tipu bloka i procentu (Sistem 5) + faktor pauze (Sistem 13.3; lakat ga daje kasnije). Port `rest.ts`.

/** Razresena pauza; mapira se na `plan_block.rest_*` (+ `meta.restMaxSec`, `meta.restExtraSec`). */
@Serializable
data class RestValue(
    val kind: RestKind,
    /** `fiksna`, `do`, `active_rest` (prozor). */
    val sec: Int? = null,
    /** Gornja granica opsega ("120-150s"). */
    val maxSec: Int? = null,
    val perRepSec: Int? = null,
    val extraSec: Int? = null,
    val text: String? = null,
)

/** Ulaz za razresavanje pauze bloka. */
@Serializable
data class RestQuery(
    val blockKind: BlockKind,
    val template: TemplateId? = null,
    /** Najveci planirani procenat u bloku (top serija). */
    val pct: Double? = null,
    val exercises: List<ExerciseCode>,
    /** Serije / krugovi. */
    val sets: Int? = null,
    /** Blok ima "x MAX" ili lestvicu do otkaza. */
    val max: Boolean = false,
)

private const val SEC_STEP = 5

private fun fixed(
    sec: Int,
    maxSec: Int? = null,
): RestSpec = RestSpec.Fiksna(sec, maxSec)

/**
 * Pravila iz Sistema 5 (tabela "Tip serije -> Pauza"). Sabloni uglavnom zadaju pauzu
 * iz podataka (Sistem 7); ovo je podrazumevano za `RestSpec.Auto`.
 */
fun defaultRest(q: RestQuery): RestSpec {
    val defs = q.exercises.map(::getExercise)
    val pct = q.pct ?: 0.0
    val hasAz = ExerciseCode.APSOLUTNI_ZGIB in q.exercises

    val byKind = restForBlockKind(q, hasAz)
    if (byKind != null) return byKind

    // Noge: 60s (glute bridge 45s).
    if (defs.isNotEmpty() && defs.all { it.pattern == Pattern.NOGE }) {
        val glute = defs.all { it.code == ExerciseCode.GLUTE_BRIDGE || it.code == ExerciseCode.GLUTE_BRIDGE_1N }
        return if (glute) fixed(45) else fixed(60)
    }

    if (q.blockKind == BlockKind.SUPERSET || q.blockKind == BlockKind.KOMPLEKS) {
        return when {
            hasAz -> fixed(150, 180)
            defs.size <= 2 -> if (pct >= 0.45) fixed(180, 240) else fixed(180)
            (q.sets ?: 0) >= 9 -> fixed(60, 120)
            else -> fixed(120, 180)
        }
    }

    // ravne / top_backoff
    if (hasAz) {
        if (q.max) return fixed(if (q.template == TemplateId.BEAST) 240 else 150)
        return if (pct >= 0.9) fixed(150, 180) else fixed(120, 150)
    }
    if (q.template == TemplateId.ZIMSKI && pct >= 0.4 && pct <= 0.75 && q.blockKind == BlockKind.RAVNE) {
        return if (q.sets == 3) fixed(180) else fixed(120)
    }
    if (q.blockKind == BlockKind.TOP_BACKOFF && q.template == TemplateId.ZIMSKI) return fixed(180)
    if (q.template == TemplateId.BEAST && pct <= 0.4 && (q.sets ?: 0) >= 8) return fixed(90)
    if (pct >= 0.6) {
        val pull = defs.any { it.family == ExerciseFamily.ZGIB }
        return if (pull && pct >= 0.9) fixed(360) else fixed(300)
    }
    // Lake pomocne ravne (Beast D8: A 5x30% 90s, incline 5x30% 60s).
    return if (defs.all { it.family == ExerciseFamily.SKLEK }) fixed(60) else fixed(90)
}

/** Pauza koja zavisi samo od vrste bloka; `null` kad vrsta ne odlucuje (ravne, top_backoff, superset, kompleks). */
private fun restForBlockKind(
    q: RestQuery,
    hasAz: Boolean,
): RestSpec? =
    when (q.blockKind) {
        BlockKind.EMOM -> RestSpec.Emom
        BlockKind.TALAS -> RestSpec.PoPonavljanju(perRepSec = 5)
        BlockKind.PIRAMIDA_SILAZNA -> RestSpec.Do(60)
        BlockKind.LESTVICA -> if (hasAz && q.max) RestSpec.Do(150) else RestSpec.Do(90)
        BlockKind.PIRAMIDA_PUNA,
        BlockKind.SILAZNE,
        BlockKind.KRUZNI,
        BlockKind.ABS,
        BlockKind.HIIT,
        -> RestSpec.Minimalna
        BlockKind.JR, BlockKind.LADDER, BlockKind.ACTIVE_REST -> RestSpec.ActiveRest()
        BlockKind.TEKST, BlockKind.TEST -> RestSpec.Nema
        BlockKind.MYO, BlockKind.TH_BH -> fixed(180)
        BlockKind.PENALTY -> fixed(120)
        BlockKind.TEMPO -> fixed(120, 180)
        BlockKind.RAVNE, BlockKind.TOP_BACKOFF, BlockKind.SUPERSET, BlockKind.KOMPLEKS -> null
    }

/** `RestSpec` -> `RestValue` (`Auto` se razresava po Sistemu 5). */
fun resolveRest(
    spec: RestSpec,
    q: RestQuery,
): RestValue {
    val resolved = if (spec is RestSpec.Auto) defaultRest(q) else spec
    return when (resolved) {
        is RestSpec.Fiksna -> RestValue(RestKind.FIKSNA, sec = resolved.sec, maxSec = resolved.maxSec)
        is RestSpec.Do -> RestValue(RestKind.DO, sec = resolved.sec, maxSec = resolved.maxSec)
        is RestSpec.PoPonavljanju ->
            RestValue(RestKind.PO_PONAVLJANJU, perRepSec = resolved.perRepSec, extraSec = resolved.extraSec)
        is RestSpec.ActiveRest -> RestValue(RestKind.ACTIVE_REST, sec = resolved.sec, text = resolved.text)
        RestSpec.Minimalna -> RestValue(RestKind.MINIMALNA)
        RestSpec.Emom -> RestValue(RestKind.EMOM)
        // `defaultRest` nikad ne vraca `Auto`; grana postoji samo zbog iscrpnosti.
        RestSpec.Nema, RestSpec.Auto -> RestValue(RestKind.NEMA)
    }
}

/** Zaokruzivanje produzene pauze nagore na 5s (npr. 30s x 1.5 = 45s, 45s x 1.25 = 60s). */
fun roundRestSec(sec: Double): Int = ceil(normalize(sec / SEC_STEP)).toInt() * SEC_STEP

/** Pauza x faktor (Sistem 13.3). Faktor 1 ne menja nista. */
fun scaleSec(
    sec: Int?,
    factor: Double,
): Int? = if (sec == null || factor == 1.0) sec else roundRestSec(sec * factor)

/** Primena faktora pauze (Sistem 13.3) na pauzu bloka. EMOM interval: `scaleSec`. */
fun applyRestFactor(
    rest: RestValue,
    factor: Double,
): RestValue {
    require(factor > 0) { "Faktor pauze mora biti > 0, dobijeno ${jsNumberToString(factor)}" }
    if (factor == 1.0) return rest
    return rest.copy(
        sec = scaleSec(rest.sec, factor),
        maxSec = scaleSec(rest.maxSec, factor),
        perRepSec = rest.perRepSec?.let { ceil(normalize(it * factor)).toInt() },
        extraSec = scaleSec(rest.extraSec, factor),
    )
}

/** Prikaz pauze (PRD F4.5): "300s", "120-150s", "Do 90s", "min", "EMOM", "5s po pon.". */
fun formatRest(
    rest: RestValue,
    emomIntervalSec: Int? = null,
): String {
    fun range(
        sec: Int?,
        max: Int?,
    ): String = if (max != null && max != sec) "$sec–${max}s" else "${sec}s"
    return when (rest.kind) {
        RestKind.FIKSNA -> range(rest.sec, rest.maxSec)
        RestKind.DO -> "Do ${range(rest.sec, rest.maxSec)}"
        RestKind.MINIMALNA -> "min"
        RestKind.EMOM -> if (emomIntervalSec != null && emomIntervalSec != 0) "EMOM ${emomIntervalSec}s" else "EMOM"
        RestKind.PO_PONAVLJANJU -> "${rest.perRepSec}s po pon."
        RestKind.ACTIVE_REST -> if (rest.sec != null && rest.sec != 0) "active rest ${rest.sec}s" else "active rest"
        RestKind.NEMA -> ""
    }
}
