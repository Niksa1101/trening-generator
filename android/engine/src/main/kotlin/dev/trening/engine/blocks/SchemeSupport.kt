package dev.trening.engine.blocks

import dev.trening.engine.formula.descendingFromBottom
import dev.trening.engine.formula.normalize
import dev.trening.engine.formula.peakBySumPct
import dev.trening.engine.formula.pyramidPeakByVolume
import dev.trening.engine.formula.reps
import dev.trening.engine.formula.roundPct
import dev.trening.engine.formula.scaleScheme
import dev.trening.engine.model.DescendingMeta
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.FixedPeak
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.Pct
import dev.trening.engine.model.PctPeak
import dev.trening.engine.model.PeakMeta
import dev.trening.engine.model.PeakSource
import dev.trening.engine.model.PeakSpec
import dev.trening.engine.model.PyramidKind
import dev.trening.engine.model.SumPctPeak
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.VolumePeak
import kotlin.math.ceil
import kotlin.math.max

// Semetake stavke: vrh piramide/lestvice (Sistem 4D, 4G; PRD 3.2) i silazne odozdo (Sistem 1.3).
// Dele ih piramide, lestvice, JR/ladder (ovaj ticket) i th_bh/penalty (T037).

/** Vrh piramide/lestvice posle koraka 6-7 i 11, sa podacima koje stavke semetake nasledjuju. */
internal data class ResolvedPeak(
    val value: Int,
    val base: TestCode?,
    val baseValue: Int?,
    val pct: Pct?,
    val plannedPct: Pct?,
    val meta: PeakMeta,
)

/** Baza vrha (`peak.base`, inace baza prve stavke) i njena vrednost; bez nje nema vrha. */
private fun ExpandEnv.peakBase(
    peakBase: TestCode?,
    firstItem: ItemSpec,
): Pair<TestCode, Int> {
    val b = peakBase ?: baseOf(firstItem) ?: throw invalidSpec("Vrh bloka ${kind.code} nema bazu")
    return b to (baseValue(b, maxes) ?: throw missingMax(b))
}

/** Vrh piramide/lestvice (Sistem 4D, 4G; PRD 3.2), koraci 6-7 i 11. */
internal fun ExpandEnv.resolvePeak(
    peak: PeakSpec,
    shape: PyramidKind,
    step: Int,
    firstItem: ItemSpec,
    exercises: List<ExerciseCode>,
): ResolvedPeak {
    val repeatPeak = peak.repeatPeak ?: false
    val plus = peak.plus ?: 0
    var base: TestCode? = null
    var bv: Int? = null
    var pct: Pct? = null
    var plannedPct: Pct? = null
    var target: Double? = null
    val raw: Int
    val source: PeakSource

    when (peak) {
        is FixedPeak -> {
            raw = peak.fixed
            source = PeakSource.FIXED
        }
        is PctPeak -> {
            val (b, v) = peakBase(peak.base, firstItem)
            base = b
            bv = v
            plannedPct = peak.pct
            val capped = capPct(firstItem.exercise, b, peak.pct)
            pct = capped
            raw = reps(capped, v)
            source = PeakSource.PCT
        }
        is SumPctPeak -> {
            val (b, v) = peakBase(peak.base, firstItem)
            base = b
            bv = v
            plannedPct = peak.sumPct
            val capped = capPct(firstItem.exercise, b, peak.sumPct)
            pct = capped
            target = reps(capped, v).toDouble()
            raw = peakBySumPct(capped, v, shape, repeatPeak)
            source = PeakSource.SUM_PCT
        }
        is VolumePeak -> {
            val (b, v) = peakBase(peak.base, firstItem)
            base = b
            bv = v
            val t = normalize(peak.volumeX * v)
            target = t
            raw = pyramidPeakByVolume(t, shape, step, repeatPeak)
            source = PeakSource.VOLUME_X
        }
    }
    // +1 na vrhu (u stepenicima), pa V (x sqrt(V)), pa poravnanje na korak (ceil).
    val withPlus = raw.toDouble() + plus * step
    val scaled = mods.peak(withPlus, volumeQuery(kind, exercises))
    val value = ceil(normalize(scaled / step)).toInt() * step
    return ResolvedPeak(
        value = value,
        base = base,
        baseValue = bv,
        pct = pct,
        plannedPct = plannedPct,
        meta =
            PeakMeta(
                value = value,
                source = source,
                target = target,
                plus = plus.takeIf { it != 0 },
                step = step.takeIf { it != 1 },
                repeatPeak = repeatPeak.takeIf { it },
            ),
    )
}

/** Stavke koje dele semu (piramide, lestvice, JR/ladder): koraci 10-11. */
internal fun ExpandEnv.schemeItems(
    items: List<ItemSpec>,
    scheme: List<Int>,
    peak: ResolvedPeak,
): List<GeneratedItem> =
    items.mapIndexed { i, spec ->
        val d = substitute(draft(spec.copy(pct = null, max = null), allowNoDose = true))
        emptyItem(i, d, maxes).copy(
            baseCode = peak.base,
            baseValue = peak.baseValue,
            pct = peak.pct,
            plannedPct = peak.plannedPct,
            repsScheme = if (d.schemeFactor == 1.0) scheme.toList() else scaleScheme(scheme, d.schemeFactor),
        )
    }

/** Silazne serije jedne stavke: stavka sa semom i parametri za `meta.descending`. */
internal data class DescendingResult(
    val item: GeneratedItem,
    val scheme: List<Int>,
    val descending: DescendingMeta,
)

/** Gradi odozdo (Sistem 1.3): dno = ceil(to x MAX), korak = ceil(step x MAX); `count` delova/serija. */
internal fun ExpandEnv.descendingItem(
    spec: ItemSpec,
    from: Pct,
    to: Pct,
    stepPct: Pct,
    count: Int,
): DescendingResult {
    val d0 = draft(spec.copy(pct = to, max = null)) // dno
    val factor = spec.pctFactor
    val fromPct = if (factor != null) roundPct(from * factor) else from
    val capTop = capPct(spec.exercise, d0.base, fromPct)
    val d = substitute(d0)
    val dPct = d.pct
    val dBase = d.base
    if (dPct == null || dBase == null) throw invalidItem("Silazne serije traže procenat i bazu")
    val bv = baseValue(dBase, maxes) ?: throw missingMax(dBase)
    val pTop = max(capTop, dPct)
    // Plafon (korak 6) vazi za svaku seriju: kad spusti gornji procenat, gornje serije se seku
    // na ceil(plafon x MAX) (npr. lakat L4 i penalty serije iznad maxa, D69-engine).
    val capReps = if (capTop < fromPct) reps(pTop, bv) else null
    val scheme =
        descendingFromBottom(dPct, pTop, stepPct, bv, count).map { if (capReps == null) it else minOf(it, capReps) }
    return DescendingResult(
        item =
            emptyItem(0, d, maxes).copy(
                baseCode = dBase,
                baseValue = bv,
                pct = dPct,
                plannedPct = d.plannedPct,
                repsScheme = scheme,
            ),
        scheme = scheme,
        descending =
            DescendingMeta(
                pTop = pTop,
                pBottom = dPct,
                stepPct = stepPct,
                stepReps = reps(stepPct, bv),
                capReps = capReps,
            ),
    )
}
