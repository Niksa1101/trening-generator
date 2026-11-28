package dev.trening.engine.elbow

import dev.trening.engine.abshiit.fullBurpiAllowed
import dev.trening.engine.canonical.jsNumberToString
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.catalog.isDipsFamily
import dev.trening.engine.formula.descendingCount
import dev.trening.engine.formula.normalize
import dev.trening.engine.formula.roundPct
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.FixedPeak
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.LadderTarget
import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.PctPeak
import dev.trening.engine.model.PeakSpec
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.SumPctPeak
import dev.trening.engine.model.TemplateDay
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ToFailure
import dev.trening.engine.model.VolumePeak
import dev.trening.engine.model.blockKind
import dev.trening.engine.model.with
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.Locale

// Zamene vezbi u lakat rezimu (Sistem 13.5, 13.6; PRD F7.5, F7.6, F8.4; D37-engine). Port `elbow/substitutions.ts`.
// Rade nad sablonskim danom (pre prosirenja), da bi i vrh piramide/lestvice i silazne serije racunali od baze zamene
// (P0 bez maxa P: od S x 0.8). Stavka nosi `substitutedFrom` i `note`.

/** Kontekst zamene: faze, nedelja u P fazi i efektivni maxevi (bez njih se pretpostavlja da baze postoje). */
data class SubstitutionContext(
    val elbow: ElbowPhase,
    val dips: DipsPhase,
    /** Nedelja u P fazi (doziranje zadrzaja/negativa, P4 "stabilan 2 nedelje"). */
    val dipsWeek: Int,
    val maxes: MaxTable? = null,
)

/** Sistem 13.5: zgib bez pomoci sa max < 8 -> zgib sa gumom. */
const val BAND_PULL_BELOW: Int = 8

/** 13.5 (L0-L2): podhvat i siroki hvat -> neutralni / australijski nathvat. */
val GRIP_SUBSTITUTIONS: Map<ExerciseCode, ExerciseCode> =
    linkedMapOf(
        ExerciseCode.CHIN_UP to ExerciseCode.NEUTRALNI_ZGIB,
        ExerciseCode.SIROKI_NEUTRALNI_ZGIB to ExerciseCode.NEUTRALNI_ZGIB,
        ExerciseCode.AUSTRALIJSKI_CHIN_UP to ExerciseCode.AUSTRALIJSKI_ZGIB,
    )

private val BURPI_FULL: Set<ExerciseCode> =
    setOf(ExerciseCode.BURPI, ExerciseCode.BURPI_SA_SKLEKOM, ExerciseCode.POLU_BURPI)

private const val DEFAULT_STEP_PCT = 0.05

/** Genitiv za napomenu "umesto ...". */
private val GENITIVE: Map<ExerciseCode, String> =
    mapOf(
        ExerciseCode.PROPADANJE to "propadanja",
        ExerciseCode.PROPADANJE_NA_SIPCI to "propadanja na šipci",
        ExerciseCode.BENCH_DIPS to "bench dipsa",
        ExerciseCode.SKULLCRUSHER to "skullcrushera",
        ExerciseCode.CHIN_UP to "chin-upa",
        ExerciseCode.SIROKI_NEUTRALNI_ZGIB to "širokog neutralnog zgiba",
        ExerciseCode.AUSTRALIJSKI_CHIN_UP to "australijskog chin-upa",
        ExerciseCode.BURPI to "burpija",
        ExerciseCode.BURPI_SA_SKLEKOM to "burpija sa sklekom",
        ExerciseCode.POLU_BURPI to "polu-burpija",
    )

private fun lower(e: ExerciseCode): String = getExercise(e).name.lowercase(Locale.ROOT)

/** "umesto propadanja: P1 zadrzaj na pola puta (propadanje)" (PRD F4.4). */
fun substitutionNote(
    from: ExerciseCode,
    phase: String?,
    to: ExerciseCode,
    extra: String? = null,
): String {
    val of = GENITIVE[from] ?: lower(from)
    val tail = if (extra.isNullOrEmpty()) "" else " ($extra)"
    val phaseLabel = phase?.let { "$it " }.orEmpty()
    return "umesto $of: $phaseLabel${lower(to)}$tail"
}

private fun joinNote(
    a: String,
    b: String?,
): String = if (b.isNullOrEmpty()) a else "$a; $b"

private fun hasMax(
    ctx: SubstitutionContext,
    code: TestCode,
): Boolean = ctx.maxes == null || ctx.maxes.containsKey(code)

private fun baseOf(item: ItemSpec): TestCode? = item.base ?: getExercise(item.exercise).defaultBase

private fun formulaItem(
    item: ItemSpec,
    r: FormulaReplacement,
    phase: String?,
    extra: String?,
): ItemSpec {
    val hint = extra ?: if (r.pctFactor != 1.0) "% od ${r.base.code} × ${jsNumberToString(r.pctFactor)}" else null
    val out =
        item.copy(
            exercise = r.exercise,
            base = r.base,
            substitutedFrom = item.substitutedFrom ?: item.exercise,
            note = joinNote(substitutionNote(item.exercise, phase, r.exercise, hint), item.note),
        )
    return if (r.pctFactor != 1.0) out.copy(pctFactor = normalize((item.pctFactor ?: 1.0) * r.pctFactor)) else out
}

/** P faza za stavku iz porodice propadanja (13.6); `null` = vezba ostaje. */
private fun dipsReplacement(
    item: ItemSpec,
    ctx: SubstitutionContext,
): ItemSpec? {
    val e = item.exercise
    val p = dipsParams(ctx.dips)
    if (e == ExerciseCode.SKULLCRUSHER && elbowParams(ctx.elbow).substitutions) {
        // 13.5 (L0-L2): skullcrusher -> incline sklek (od S x 0.8, kao zamene propadanja).
        val incline = FormulaReplacement(ExerciseCode.INCLINE_SKLEK, TestCode.S, 0.8)
        return formulaItem(item, incline, "lakat ${ctx.elbow.code}", "% od S × 0.8")
    }
    if (ctx.dips == DipsPhase.P4) {
        // Skullcrusher se vraca u P4; bench dips i na sipci tek kad je P4 stabilan 2 nedelje.
        val keep =
            e == ExerciseCode.PROPADANJE || e == ExerciseCode.SKULLCRUSHER || fullDipsAllowed(ctx.dips, ctx.dipsWeek)
        if (keep) {
            val base = baseOf(item)
            if (base != null &&
                !hasMax(ctx, base)
            ) {
                return formulaItem(item, NARROW_PUSHUP, "P4", "nema maxa ${base.code}")
            }
            return null
        }
        val pBase = if (item.base == TestCode.Ps) TestCode.Ps else TestCode.P
        if (!hasMax(ctx, pBase)) return formulaItem(item, NARROW_PUSHUP, "P4", "nema maxa ${pBase.code}")
        return formulaItem(
            item,
            FormulaReplacement(ExerciseCode.PROPADANJE, pBase, 1.0),
            "P4",
            "P4 još nije stabilan 2 nedelje",
        )
    }
    if (ctx.dips == DipsPhase.P3 && !hasMax(ctx, TestCode.P_GUMA)) {
        return formulaItem(item, NARROW_PUSHUP, "P3", "nema maxa P_guma")
    }
    return formulaItem(item, p.combined, ctx.dips.code, if (ctx.dips == DipsPhase.P3) "tempo 30X0, do 90°" else null)
}

/** Zamena jedne stavke (13.5, 13.6, F8.4). Vraca istu stavku ako se nista ne menja. */
fun substituteItem(
    item: ItemSpec,
    ctx: SubstitutionContext,
): ItemSpec {
    val l = elbowParams(ctx.elbow)
    val gripTo = GRIP_SUBSTITUTIONS[item.exercise]
    var out = item
    if (isDipsFamily(item.exercise)) {
        out = dipsReplacement(item, ctx) ?: item
    } else if (l.substitutions && gripTo != null) {
        out =
            item.copy(
                exercise = gripTo,
                substitutedFrom = item.exercise,
                note = joinNote(substitutionNote(item.exercise, "lakat ${ctx.elbow.code}", gripTo), item.note),
            )
    } else if (item.exercise in BURPI_FULL && !fullBurpiAllowed(ctx.elbow)) {
        val to = ExerciseCode.POLU_BURPI_BEZ_SKLEKA
        out =
            item.copy(
                exercise = to,
                substitutedFrom = item.exercise,
                note = joinNote(substitutionNote(item.exercise, "lakat ${ctx.elbow.code}", to), item.note),
            )
    }
    // 13.5: zgib bez pomoci sa max < 8 -> sa gumom (sema ostaje).
    val z = ctx.maxes?.get(TestCode.Z)
    if (l.substitutions && getExercise(out.exercise).family == ExerciseFamily.ZGIB &&
        z != null && z.value < BAND_PULL_BELOW && z.band.isNullOrEmpty()
    ) {
        out = out.copy(note = joinNote("sa gumom (max Z ${z.value} < $BAND_PULL_BELOW)", out.note))
    }
    return out
}

// ---------------------------------------------------------------------------
// Blokovi
// ---------------------------------------------------------------------------

/** Broj serija samostalnog bloka (struktura ostaje, Sistem 13.6). */
private fun standaloneSets(spec: BlockSpec): Int =
    when (spec) {
        is BlockSpec.Ravne -> spec.sets
        is BlockSpec.Tempo -> spec.sets
        is BlockSpec.TopBackoff -> 1 + spec.backoff.size
        is BlockSpec.Silazne -> spec.sets ?: descendingCount(spec.to, spec.from, spec.stepPct ?: DEFAULT_STEP_PCT)
        is BlockSpec.Myo -> spec.pcts.size
        else -> 1
    }

/** Jedina stavka samostalnog bloka (ravne, tempo, top + back-off, silazne, myo); inace `null`. */
private fun singleItem(spec: BlockSpec): ItemSpec? =
    when (spec) {
        is BlockSpec.Ravne -> spec.item
        is BlockSpec.Tempo -> spec.item
        is BlockSpec.Silazne -> spec.item
        is BlockSpec.Myo -> spec.item
        is BlockSpec.TopBackoff -> spec.top
        else -> null
    }

private fun standaloneRest(spec: BlockSpec): RestSpec? =
    when (spec) {
        is BlockSpec.Ravne -> spec.rest
        is BlockSpec.Tempo -> spec.rest
        is BlockSpec.TopBackoff -> spec.rest
        is BlockSpec.Silazne -> spec.rest
        is BlockSpec.Myo -> spec.rest
        else -> null
    }

/**
 * P0-P2: samostalne serije propadanja (ravne, tempo, top + back-off, silazne, myo) postaju ravne serije pred-vezbe
 * faze (zadrzaj u vremenu / negativi), isti broj serija, pauza iz tabele 13.6.
 */
private fun standaloneDips(
    spec: BlockSpec,
    ctx: SubstitutionContext,
): BlockSpec? {
    val item = singleItem(spec) ?: return null
    if (!isDipsFamily(item.exercise)) return null
    if (item.exercise == ExerciseCode.SKULLCRUSHER && elbowParams(ctx.elbow).substitutions) return null
    val p = dipsParams(ctx.dips)
    val dose = p.standalone.dose
    val (durationSec, fixedReps) =
        when (dose) {
            is StandaloneDose.Formula -> return null
            is StandaloneDose.Sec -> byWeek(dose.values, ctx.dipsWeek) to null
            is StandaloneDose.Reps -> null to byWeek(dose.values, ctx.dipsWeek)
        }
    val exercise = p.standalone.exercise
    val out =
        ItemSpec(
            exercise = exercise,
            durationSec = durationSec,
            fixedReps = fixedReps,
            substitutedFrom = item.exercise,
            note =
                listOfNotNull(substitutionNote(item.exercise, ctx.dips.code, exercise), p.standalone.note)
                    .filter { it.isNotEmpty() }
                    .joinToString("; "),
        )
    val rest: RestSpec = p.standalone.rest ?: standaloneRest(spec) ?: RestSpec.Auto
    val meta =
        (spec.meta ?: JsonObject(emptyMap()))
            .with("dipsPhase", JsonPrimitive(ctx.dips.code))
            .with("substitutedBlock", JsonPrimitive(spec.blockKind.code))
    return BlockSpec.Ravne(
        sets = standaloneSets(spec),
        item = out,
        rest = rest,
        label = "${getExercise(exercise).name} (${ctx.dips.code})",
        meta = meta,
    )
}

private fun scalePeak(
    peak: PeakSpec,
    base: TestCode,
    factor: Double,
): PeakSpec =
    when (peak) {
        is FixedPeak -> peak
        is PctPeak -> peak.copy(base = base, pct = roundPct(peak.pct * factor))
        is SumPctPeak -> peak.copy(base = base, sumPct = roundPct(peak.sumPct * factor))
        is VolumePeak -> peak.copy(base = base, volumeX = normalize(peak.volumeX * factor))
    }

private val PeakSpec.peakBase: TestCode?
    get() =
        when (this) {
            is FixedPeak -> null
            is PctPeak -> base
            is SumPctPeak -> base
            is VolumePeak -> base
        }

/** Vrh racunat od prve stavke prati njenu zamenu (nova baza, % x faktor). */
private fun followPeak(
    peak: PeakSpec,
    before: ItemSpec?,
    after: ItemSpec?,
): PeakSpec {
    if (peak is FixedPeak || before === after || before == null || after == null) return peak
    val oldBase = baseOf(before)
    val newBase = baseOf(after) ?: return peak
    val peakBase = peak.peakBase
    if (peakBase != null && peakBase != oldBase) return peak
    val factor = (after.pctFactor ?: 1.0) / (before.pctFactor ?: 1.0)
    if (newBase == (peakBase ?: oldBase) && factor == 1.0) return peak
    return scalePeak(peak, newBase, factor)
}

private fun followTarget(
    target: LadderTarget,
    before: ItemSpec?,
    after: ItemSpec?,
): LadderTarget = if (target is PeakSpec) followPeak(target, before, after) else target

/** Zamene u jednom bloku (struktura ostaje). */
fun substituteBlock(
    spec: BlockSpec,
    ctx: SubstitutionContext,
): BlockSpec {
    standaloneDips(spec, ctx)?.let { return it }
    return substituteBlockItems(spec) { substituteItem(it, ctx) }
}

private fun substituteBlockItems(
    spec: BlockSpec,
    sub: (ItemSpec) -> ItemSpec,
): BlockSpec =
    when (spec) {
        is BlockSpec.Ravne -> spec.copy(item = sub(spec.item))
        is BlockSpec.Tempo -> spec.copy(item = sub(spec.item))
        is BlockSpec.Silazne -> spec.copy(item = sub(spec.item))
        is BlockSpec.Myo -> spec.copy(item = sub(spec.item))
        is BlockSpec.ThBh -> spec.copy(item = sub(spec.item))
        is BlockSpec.Penalty -> spec.copy(item = sub(spec.item), penalty = sub(spec.penalty))
        is BlockSpec.TopBackoff -> {
            val top = sub(spec.top)
            if (top === spec.top) {
                spec
            } else {
                val oldBase = spec.backoffBase ?: baseOf(spec.top)
                val newBase = baseOf(top)
                spec.copy(
                    top = top,
                    backoffBase =
                        if (newBase != null &&
                            newBase != oldBase
                        ) {
                            newBase
                        } else {
                            spec.backoffBase
                        },
                )
            }
        }
        is BlockSpec.Jr -> {
            val item = sub(spec.item)
            spec.copy(item = item, peak = followPeak(spec.peak, spec.item, item))
        }
        is BlockSpec.Ladder -> {
            val item = sub(spec.item)
            spec.copy(item = item, peak = followPeak(spec.peak, spec.item, item))
        }
        is BlockSpec.PiramidaSilazna -> {
            val items = spec.items.map(sub)
            spec.copy(items = items, peak = followPeak(spec.peak, spec.items.firstOrNull(), items.firstOrNull()))
        }
        is BlockSpec.PiramidaPuna -> {
            val items = spec.items.map(sub)
            spec.copy(items = items, peak = followPeak(spec.peak, spec.items.firstOrNull(), items.firstOrNull()))
        }
        is BlockSpec.Lestvica -> {
            val items = spec.items.map(sub)
            if (spec.target is ToFailure) {
                spec.copy(items = items)
            } else {
                spec.copy(
                    items = items,
                    target = followTarget(spec.target, spec.items.firstOrNull(), items.firstOrNull()),
                )
            }
        }
        is BlockSpec.Superset -> spec.copy(items = spec.items.map(sub))
        is BlockSpec.Kompleks -> spec.copy(items = spec.items.map(sub))
        is BlockSpec.Emom -> spec.copy(items = spec.items.map(sub))
        is BlockSpec.Talas -> spec.copy(items = spec.items.map(sub))
        is BlockSpec.Kruzni -> spec.copy(items = spec.items.map(sub))
        is BlockSpec.ActiveRest -> {
            val exercise = spec.exercise
            val to = exercise?.let { sub(ItemSpec(exercise = it)).exercise }
            if (to != null && to != exercise) spec.copy(exercise = to) else spec
        }
        is BlockSpec.Abs, is BlockSpec.Hiit, is BlockSpec.Tekst, is BlockSpec.Test -> spec
    }

fun substituteDay(
    day: TemplateDay,
    ctx: SubstitutionContext,
): TemplateDay = day.copy(blocks = day.blocks.map { substituteBlock(it, ctx) })

internal fun substituteUnmeasuredDips(
    day: TemplateDay,
    maxes: MaxTable,
): TemplateDay =
    day.copy(
        blocks =
            day.blocks.map { block ->
                substituteBlockItems(block) { item ->
                    val base = baseOf(item)
                    if (isDipsFamily(item.exercise) && base != null && base !in maxes) {
                        formulaItem(item, NARROW_PUSHUP, phase = null, extra = "nema maxa ${base.code}")
                    } else {
                        item
                    }
                }
            },
    )
