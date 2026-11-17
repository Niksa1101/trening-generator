package dev.trening.app.format

import dev.trening.engine.bases.DERIVATIONS
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.EffectiveMax
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.HoldPosition
import dev.trening.engine.model.MaxSource
import dev.trening.engine.model.PeakMeta
import dev.trening.engine.model.PeakSource
import dev.trening.engine.model.PyramidKind
import dev.trening.engine.model.SetFormula
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.descending
import dev.trening.engine.model.holds
import dev.trening.engine.model.peak
import dev.trening.engine.model.setFormulas
import kotlin.math.abs

// Formula serije (PRD F4.4): `⌈60% × Z 45⌉ = 27`. Port formula-dela `notation.ts`. Brojevi su iz plana,
// ovde se samo ispisuju. Kad je baza training max (TM), tekst kaze "TM Z 45" i nikad "% stvarnog maksimuma":
// TM je radna vrednost plana, ne rekord (F4.4, F19.2).

/** Tekst baze u formuli: "Z" ili "TM Z" kad je baza training max. */
private fun baseText(
    code: TestCode,
    trainingMax: Boolean,
): String = if (trainingMax) "TM ${Labels.base(code)}" else Labels.base(code)

/** `⌈60% × Z 45⌉ = 27` (sa TM: `⌈60% × TM Z 45⌉ = 27`). */
fun formulaText(
    pct: Double,
    base: TestCode,
    baseValue: Int,
    result: String,
    trainingMax: Boolean = false,
): String = "⌈${pctLabel(pct)} × ${baseText(base, trainingMax)} $baseValue⌉ = $result"

fun formulaText(
    pct: Double,
    base: TestCode,
    baseValue: Int,
    result: Int,
    trainingMax: Boolean = false,
): String = formulaText(pct, base, baseValue, result.toString(), trainingMax)

/** Informacija o max-u baze za prikaz izvora (`test_result` / `training_max` red). */
data class MaxInfo(
    val value: Int,
    val source: MaxSource,
    val band: String? = null,
)

object Formula {
    private fun sameFormula(
        a: SetFormula,
        b: SetFormula,
    ): Boolean = a.base == b.base && a.baseValue == b.baseValue && a.pct == b.pct && a.plannedPct == b.plannedPct

    private fun seriesLabel(
        from: Int,
        to: Int,
        rounds: Boolean,
    ): String =
        if (rounds) {
            if (from == to) "Krug $from" else "Krugovi $from–$to"
        } else {
            if (from == to) "$from. serija" else "Serije $from–$to"
        }

    /** Formule po seriji (top + back-off, myo, talas) ili po krugu (EMOM), uzastopne iste spojene. */
    private fun setFormulaLines(
        formulas: List<SetFormula>,
        scheme: List<Int>,
        rounds: Boolean,
        tm: Boolean,
    ): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < formulas.size) {
            var j = i
            while (j + 1 < formulas.size && sameFormula(formulas[j + 1], formulas[i]) &&
                scheme.getOrNull(j + 1) == scheme.getOrNull(i)
            ) {
                j++
            }
            val f = formulas[i]
            val result = scheme.getOrNull(i)?.toString() ?: "?"
            out += "${seriesLabel(i + 1, j + 1, rounds)}: ${formulaText(f.pct, f.base, f.baseValue, result, tm)}"
            if (f.plannedPct != f.pct) out += "  plan ${pctLabel(f.plannedPct)}, plafon ${pctLabel(f.pct)}"
            i = j + 1
        }
        return out
    }

    private fun peakLines(
        peak: PeakMeta,
        item: GeneratedItem,
        tm: Boolean,
    ): List<String> {
        val base = item.baseCode
        val v = item.baseValue
        val pct = item.pct
        val plusValue = peak.plus
        val plus =
            when {
                plusValue == null || plusValue == 0 -> ""
                plusValue > 0 -> " + $plusValue"
                else -> " − ${abs(plusValue)}"
            }
        val target = peak.target?.let(::numLabel) ?: "?"
        return when (peak.source) {
            PeakSource.PCT ->
                if (base != null && v != null && pct != null) {
                    listOf("Vrh: ⌈${pctLabel(pct)} × ${baseText(base, tm)} $v⌉$plus = ${peak.value}")
                } else {
                    listOf("Vrh: ${peak.value}")
                }
            PeakSource.VOLUME_X -> {
                val from = if (base != null && v != null) " (od ${baseText(base, tm)} $v)" else ""
                listOf("Vrh ${peak.value}: ukupno ≈ $target ponavljanja$from")
            }
            PeakSource.SUM_PCT -> sumPctLines(peak, item, tm, target)
            PeakSource.FIXED -> listOf("Vrh ${peak.value} (fiksno)")
            PeakSource.TO_FAILURE -> listOf("Do otkaza")
        }
    }

    private fun sumPctLines(
        peak: PeakMeta,
        item: GeneratedItem,
        tm: Boolean,
        target: String,
    ): List<String> {
        val base = item.baseCode
        val v = item.baseValue
        val pct = item.pct
        if (base == null || v == null || pct == null) return listOf("Vrh: ${peak.value}")
        val sum = formulaText(pct, base, v, target, tm)
        // Piramida 1-N-N-1: zbir cele seme (gore i dole), vrh 2x.
        if (peak.shape == PyramidKind.PUNA) {
            return listOf("Zbir ≤ $sum", "Vrh ${peak.value}${if (peak.repeatPeak == true) " (2×)" else ""}")
        }
        return listOf("Zbir 1…${peak.value} ≤ $sum")
    }

    /**
     * Linije formule stavke (F4.4). Brojevi su iz plana; ovde se samo ispisuju.
     * Primer: `⌈60% × Z 45⌉ = 27`, top + back-off po seriji, vrh piramide, silazne odozdo.
     * `trainingMax` = `baseValue` je training max (tekst "TM Z 45").
     */
    fun lines(
        block: GeneratedBlock,
        item: GeneratedItem,
        trainingMax: Boolean = false,
    ): List<String> {
        val meta = block.meta
        val base = item.baseCode
        val v = item.baseValue
        val scheme = item.repsScheme
        val perSet = meta.setFormulas?.get(item.position.toString())
        if (!perSet.isNullOrEmpty() && scheme != null) {
            return setFormulaLines(perSet, scheme, Notation.isRoundScheme(block, item), trainingMax)
        }
        val out = mutableListOf<String>()
        val pct = item.pct
        val reps = item.reps
        if (scheme != null) {
            val peak = meta.peak
            val descending = meta.descending
            if (peak != null) {
                out += peakLines(peak, item, trainingMax)
            } else if (descending != null && base != null && v != null) {
                val bottom = scheme.last()
                val step = if (block.kind == BlockKind.TH_BH) "svaki deo" else "svaka serija"
                out +=
                    "Odozdo: ${formulaText(
                        descending.pBottom,
                        base,
                        v,
                        bottom,
                        trainingMax,
                    )}, $step +${descending.stepReps}"
                out += "Gore do ${pctLabel(descending.pTop)} (korak ${pctLabel(descending.stepPct)})"
                descending.capReps?.let { out += "Plafon: najviše $it po seriji" }
                val holds = if (block.kind == BlockKind.TH_BH) meta.holds else null
                if (holds != null) {
                    val pos =
                        when (holds.position) {
                            HoldPosition.GORE -> " (gore)"
                            HoldPosition.DOLE -> " (dole)"
                        }
                    out += "Između delova ${secLabel(holds.sec)} ${holds.code.code}$pos; svi delovi su jedna serija"
                }
            } else if (base != null && v != null && pct != null) {
                out += formulaText(pct, base, v, scheme[0], trainingMax)
            }
        } else if (reps != null && base != null && v != null && pct != null) {
            out +=
                if (item.note == "MAX") {
                    val cap = if (pct < 1) " (plafon ${pctLabel(pct)})" else ""
                    "MAX = ${baseText(base, trainingMax)} $v$cap"
                } else {
                    formulaText(pct, base, v, reps, trainingMax)
                }
        }
        val planned = item.plannedPct
        if (planned != null && pct != null && planned != pct && perSet == null) {
            out += "Plan ${pctLabel(planned)}, plafon ${pctLabel(pct)}"
        }
        if (Notation.isPenaltyItem(block, item)) {
            out += "Jedna kaznena serija posle svakog sečenja; cilj: što manje"
        }
        if (out.isEmpty()) {
            out += if (item.durationSec != null || item.reps != null) "Fiksno (ne računa se iz maxa)" else "Bez formule"
        }
        return out
    }

    /** Opis izvora max-a baze (F2.5: izvedeni su vidljivo oznaceni). */
    fun maxSourceText(
        code: TestCode,
        info: MaxInfo,
    ): String {
        if (info.source == MaxSource.IZVEDENO) {
            val d = DERIVATIONS.firstOrNull { it.code == code }
            return if (d != null) {
                "izveden: ⌈${pctLabel(d.factor)} × ${Labels.base(d.from)}⌉"
            } else {
                "izveden (nije testiran)"
            }
        }
        return Labels.maxSource(info.source)
    }

    fun maxSourceText(
        code: TestCode,
        max: EffectiveMax,
    ): String = maxSourceText(code, MaxInfo(max.value, max.source, max.band))

    /** Kratko objasnjenje TM-a uz formulu (F4.4, F19.2): TM je radna vrednost plana, nije rekord. */
    const val TRAINING_MAX_NOTE: String =
        "TM je radna osnova plana: konzervativna procena, ne tvoj rekord."
}
