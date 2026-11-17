package dev.trening.engine.blocks

import dev.trening.engine.bases.BUR_FALLBACK_REPS
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.formula.normalize
import dev.trening.engine.formula.reps
import dev.trening.engine.formula.roundPct
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockMeta
import dev.trening.engine.model.BlockModifiers
import dev.trening.engine.model.DraftItem
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.Pct
import dev.trening.engine.model.PctQuery
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.SetFormula
import dev.trening.engine.model.SubstituteQuery
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.VolumeQuery
import dev.trening.engine.rest.RestQuery
import dev.trening.engine.rest.RestValue
import dev.trening.engine.rest.applyRestFactor
import dev.trening.engine.rest.resolveRest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

// Zajednicka osnova prosirenja blokova (port prvog dela `blocks.ts`, Sistem 4-5). Redosled je TECH 4.4, koraci 5-11:
//   5. % iz plana            (draft stavke)
//   6. I plafon              (modifiers.capPct)
//   7. V                     (modifiers.sets / modifiers.peak)
//   8. F                     (raspored, nije na nivou bloka: schedule/)
//   9. pauze                 (rest/ x modifiers.restFactor)
//  10. zamene 13.5 i P faza  (modifiers.substitute)
//  11. ceil                 (formula/: konkretni brojevi, silazne odozdo, piramide po vrhu/volumenu)
// Modifikatori su ovde identitet; lakat rezim ih daje kasnije (elbow/). Pomocne su `internal`: koriste ih
// `Blocks.kt` i fajlovi po vrsti bloka u `kinds/` (slozene vrste: T037).

/** Nazivi blokova kad ih sablon ne zadaje (TS `LABELS`). */
internal val BLOCK_LABELS: Map<BlockKind, String> =
    mapOf(
        BlockKind.TOP_BACKOFF to "Top serija + back-off",
        BlockKind.SILAZNE to "Silazne serije",
        BlockKind.PIRAMIDA_SILAZNA to "Silazna piramida",
        BlockKind.PIRAMIDA_PUNA to "Puna piramida",
        BlockKind.LESTVICA to "Lestvica",
        BlockKind.TALAS to "Talas",
        BlockKind.MYO to "Myo setovi",
        BlockKind.JR to "JR",
        BlockKind.LADDER to "Ladder",
        BlockKind.ACTIVE_REST to "Active rest",
        BlockKind.TH_BH to "Serije sa izdržajem",
        BlockKind.PENALTY to "Penalty serije",
    )

/**
 * Stanje jednog prosirenja bloka (TS `Env` + `meta` + pomocne `label`/`block`). `meta` je izmenljiv i pocinje
 * kao kopija `spec.meta`; `block` pravi presek, pa svaka izmena `meta` mora da prethodi pozivu `block`.
 */
internal class ExpandEnv(
    val maxes: MaxTable,
    val mods: BlockModifiers,
    val kind: BlockKind,
    val template: TemplateId?,
    val position: Int,
    private val specLabel: String?,
    specMeta: JsonObject?,
) {
    val meta: MutableMap<String, JsonElement> = LinkedHashMap(specMeta ?: emptyMap())

    /** Prazan blok: natpis sablona ima prednost nad podrazumevanim `defaultLabel`. */
    fun block(defaultLabel: String?): GeneratedBlock =
        GeneratedBlock(
            position = position,
            kind = kind,
            label = specLabel ?: defaultLabel,
            sets = null,
            restKind = RestKind.NEMA,
            restSec = null,
            restPerRepSec = null,
            emomIntervalSec = null,
            text = null,
            meta = JsonObject(LinkedHashMap(meta)),
            items = emptyList(),
        )
}

internal fun invalidSpec(message: String): EngineException = EngineException("invalid_spec", message)

internal fun invalidItem(message: String): EngineException = EngineException("invalid_item", message)

internal fun missingMax(base: TestCode): EngineException =
    EngineException("missing_max", "Nema maxa za bazu ${base.code}")

internal fun baseOf(item: ItemSpec): TestCode? = item.base ?: getExercise(item.exercise).defaultBase

private fun bandOf(
    code: TestCode?,
    maxes: MaxTable,
): String? = code?.let { maxes[it]?.band }

/** Koliko doziranja stavka ima (`pct`, `max`, `fixedReps`, `durationSec`); ispravna ima tacno jedno. */
internal fun dosingCount(item: ItemSpec): Int =
    listOf(item.pct != null, item.max == true, item.fixedReps != null, item.durationSec != null).count { it }

internal fun assertPositiveInt(
    name: String,
    v: Int,
) {
    if (v < 1) throw invalidSpec("$name mora biti ceo broj ≥ 1, dobijeno $v")
}

/** Vrednost baze; BUR bez testa daje `null` (fiksno 5, PRD F2.5), druga baza bez maxa je greska. */
internal fun baseValue(
    code: TestCode,
    maxes: MaxTable,
): Int? = maxes[code]?.value ?: if (code == TestCode.BUR) null else throw missingMax(code)

internal fun volumeQuery(
    kind: BlockKind,
    exercises: List<ExerciseCode>,
): VolumeQuery {
    val patterns = mutableListOf<Pattern>()
    for (e in exercises) {
        val p = getExercise(e).pattern
        if (p != null && p !in patterns) patterns += p
    }
    return VolumeQuery(kind, patterns, exercises.toList())
}

/** Korak 6: I plafon za jednu stavku (`normalize` skida float sum posle hook-a). */
internal fun ExpandEnv.capPct(
    exercise: ExerciseCode,
    base: TestCode?,
    pct: Pct,
): Pct = normalize(mods.capPct(PctQuery(kind, exercise, getExercise(exercise).pattern, base, pct)))

/** Koraci 5-6: % iz plana i plafon. `allowNoDose` za stavke u semama (piramide, lestvice). */
internal fun ExpandEnv.draft(
    item: ItemSpec,
    allowNoDose: Boolean = false,
): DraftItem {
    val n = dosingCount(item)
    if (n > 1 || (n == 0 && !allowNoDose)) {
        throw invalidItem(
            "Stavka ${item.exercise.code} mora imati tačno jedno doziranje (pct, max, fixedReps, durationSec)",
        )
    }
    val def = getExercise(item.exercise)
    val base = baseOf(item)
    var plannedPct: Pct? = item.pct ?: if (item.max == true) 1.0 else null
    var max = item.max == true
    // Lakat zamena (pctFactor): "x MAX" postaje procenat faktora.
    val factor = item.pctFactor
    if (factor != null && plannedPct != null) {
        plannedPct = roundPct(plannedPct * factor)
        max = false
    }
    var pct: Pct? = plannedPct?.let { capPct(item.exercise, base, it) }
    if (max && pct != null && pct < 1) max = false // plafon pretvara MAX u ceil(plafon x MAX)
    if (max) pct = 1.0
    return DraftItem(
        exercise = item.exercise,
        base = if (item.fixedReps != null || item.durationSec != null) null else base,
        plannedPct = plannedPct,
        pct = pct,
        max = max,
        fixedReps = item.fixedReps,
        durationSec = item.durationSec,
        perLeg = item.perLeg ?: def.perLeg,
        schemeFactor = item.schemeFactor ?: 1.0,
        substitutedFrom = item.substitutedFrom,
        note = item.note,
    )
}

/** Korak 10. */
internal fun ExpandEnv.substitute(d: DraftItem): DraftItem = mods.substitute(d, SubstituteQuery(kind))

/** Stavka bez doziranja; pozivalac popunjava `reps`, `repsScheme` ili `durationSec`. */
internal fun emptyItem(
    position: Int,
    d: DraftItem,
    maxes: MaxTable,
): GeneratedItem =
    GeneratedItem(
        position = position,
        exerciseCode = d.exercise,
        baseCode = null,
        baseValue = null,
        pct = null,
        plannedPct = null,
        reps = null,
        repsScheme = null,
        durationSec = null,
        perLeg = d.perLeg,
        band = bandOf(d.base ?: getExercise(d.exercise).defaultBase, maxes),
        substitutedFrom = d.substitutedFrom,
        note = d.note,
    )

/** Korak 11 za stavku sa jednim brojem po seriji. */
internal fun finalizeItem(
    position: Int,
    d: DraftItem,
    maxes: MaxTable,
): GeneratedItem {
    val out = emptyItem(position, d, maxes)
    val duration = d.durationSec
    val fixed = d.fixedReps
    if (duration != null) return out.copy(durationSec = duration)
    if (fixed != null) return out.copy(reps = fixed)
    val pct = d.pct ?: throw invalidItem("Stavka ${d.exercise.code} nema doziranje")
    val base = d.base ?: throw invalidItem("Stavka ${d.exercise.code} nema doziranje")
    val value =
        baseValue(base, maxes)
            ?: return out.copy(reps = BUR_FALLBACK_REPS, note = d.note ?: "fiksno $BUR_FALLBACK_REPS (nema BUR testa)")
    return out.copy(
        baseCode = base,
        baseValue = value,
        pct = pct,
        plannedPct = d.plannedPct,
        reps = if (d.max) value else reps(pct, value),
        note = if (d.max) d.note ?: "MAX" else d.note,
    )
}

/** Formula serije za `meta.setFormulas` (stavka sa procentom i bazom). */
internal fun toFormula(f: GeneratedItem): SetFormula {
    val base = f.baseCode
    val baseValue = f.baseValue
    val pct = f.pct
    val planned = f.plannedPct
    if (base == null || baseValue == null || pct == null || planned == null) {
        throw invalidItem("Stavka ${f.exerciseCode.code} nema formulu")
    }
    return SetFormula(base, baseValue, pct, planned)
}

/** Korak 9: pauza bloka (Sistem 5) x faktor pauze. */
internal fun ExpandEnv.rest(
    spec: RestSpec,
    exercises: List<ExerciseCode>,
    pct: Double? = null,
    sets: Int? = null,
    max: Boolean = false,
): RestValue {
    val q = volumeQuery(kind, exercises)
    val value = resolveRest(spec, RestQuery(kind, template, pct, exercises, sets, max))
    return applyRestFactor(value, mods.restFactor(q))
}

/** Upisuje razresenu pauzu u blok (`rest_*` + `meta.restMaxSec`, `meta.restExtraSec`). */
internal fun withRest(
    block: GeneratedBlock,
    r: RestValue,
): GeneratedBlock {
    val meta: BlockMeta = JsonObject(block.meta + metaRestEntries(r))
    return block.copy(
        restKind = r.kind,
        restSec = r.sec,
        restPerRepSec = r.perRepSec,
        text = block.text ?: r.text,
        meta = meta,
    )
}

private fun metaRestEntries(r: RestValue): Map<String, JsonElement> =
    buildMap {
        r.maxSec?.let { put(MetaKeys.REST_MAX_SEC, jsonInt(it)) }
        r.extraSec?.let { put(MetaKeys.REST_EXTRA_SEC, jsonInt(it)) }
    }

/** Najveci planirani procenat stavki (`x MAX` = 1); `null` kad nema stavki. */
internal fun maxPlanned(items: List<ItemSpec>): Double? =
    items.maxOfOrNull { it.pct ?: if (it.max == true) 1.0 else 0.0 }
