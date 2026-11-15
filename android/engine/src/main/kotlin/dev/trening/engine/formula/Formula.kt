package dev.trening.engine.formula

import dev.trening.engine.model.Pct
import dev.trening.engine.model.PyramidKind
import kotlin.math.abs
import kotlin.math.sqrt

// Formule iz Sistema 1 i 4 (formula.ts). Sve je ceil (PRD D4), sa zastitom od float greske.
// Neispravni argumenti (TS `RangeError`) bacaju `IllegalArgumentException`. Argumenti koji su u TS-u
// "ceo broj" su ovde `Int`, pa necelobrojni MAX/vrh ne mogu ni da se zadaju (tip ih iskljucuje).

private fun assertPct(
    p: Double,
    name: String = "p",
) {
    require(p.isFinite() && p >= 0) { "$name mora biti broj >= 0, dobijeno ${jsNumber(p)}" }
}

private fun assertMax(max: Int) {
    require(max >= 0) { "MAX mora biti ceo broj >= 0, dobijeno $max" }
}

/** Broj kako ga JS ispisuje u porukama (ceo broj bez ".0"). */
private fun jsNumber(x: Double): String = if (x == jsRound(x) && abs(x) < 1e15) x.toLong().toString() else x.toString()

/** Da li je procenat u koraku od 5% (Sistem 0). */
fun isPctStep(p: Pct): Boolean {
    val v = normalize(p * 20)
    return v == jsRound(v)
}

/** Sistem 1.1: `reps = ceil(p x MAX)`. */
fun reps(
    p: Pct,
    max: Int,
): Int {
    assertPct(p)
    assertMax(max)
    return ceilSafe(p * max)
}

/** Broj serija za silazne od `pTop` do `pBottom` u koraku `step` (ukljucivo). */
fun descendingCount(
    pBottom: Pct,
    pTop: Pct,
    step: Pct,
): Int {
    require(step > 0) { "Korak mora biti > 0" }
    require(pTop >= pBottom) { "pTop mora biti >= pBottom" }
    return jsRoundInt(normalize((pTop - pBottom) / step)) + 1
}

/**
 * Sistem 1.3: silazne serije se grade odozdo.
 * dno = ceil(pBottom x MAX), korak = ceil(step x MAX), serije (od vrha): dno + (k-1) x korak ... dno.
 * `sets` zamenjuje broj serija dobijen iz (pTop - pBottom) / step (Sistem 4C: uvek 5 serija).
 */
fun descendingFromBottom(
    pBottom: Pct,
    pTop: Pct,
    step: Pct,
    max: Int,
    sets: Int? = null,
): List<Int> {
    val count = sets ?: descendingCount(pBottom, pTop, step)
    require(count >= 1) { "Broj serija mora biti >= 1, dobijeno $count" }
    val bottom = reps(pBottom, max)
    val stepReps = reps(step, max)
    return List(count) { i -> bottom + (count - 1 - i) * stepReps }
}

/**
 * Sema piramide/lestvice za vrh `peak` (Sistem 4D):
 * silazna `peak...step`, lestvica `step...peak`, puna `1...peak...1` (`repeatPeak`: vrh 2x).
 * Za `step` 2 vrh mora biti paran (2, 4, 6...).
 */
fun pyramidScheme(
    peak: Int,
    kind: PyramidKind,
    step: Int = 1,
    repeatPeak: Boolean = false,
): List<Int> {
    require(step == 1 || step == 2) { "Korak mora biti 1 ili 2, dobijeno $step" }
    require(peak >= 0) { "Vrh mora biti ceo broj >= 0, dobijeno $peak" }
    require(peak % step == 0) { "Vrh $peak nije deljiv korakom $step" }
    val up = (step..peak step step).toList()
    return when (kind) {
        PyramidKind.LESTVICA -> if (repeatPeak) up + peak else up
        PyramidKind.SILAZNA -> {
            val down = up.reversed()
            if (repeatPeak) listOf(peak) + down else down
        }
        PyramidKind.PUNA -> {
            val down = up.reversed()
            if (repeatPeak) up + down else up + down.drop(1)
        }
    }
}

fun schemeSum(scheme: List<Int>): Int = scheme.sum()

/** Zbir seme za vrh. */
fun pyramidSum(
    peak: Int,
    kind: PyramidKind,
    step: Int = 1,
    repeatPeak: Boolean = false,
): Int = schemeSum(pyramidScheme(peak, kind, step, repeatPeak))

/**
 * Sistem 4D: vrh cije je zbir najblizi ciljnom volumenu (npr. 3.5 x Z).
 * Silazna i lestvica: zbir n(n+1)/2 (korak 2: k(k+1), vrh 2k); puna: n^2 (vrh 2x: n(n+1)).
 * Kod jednake udaljenosti bira se manji vrh (opreznije).
 */
fun pyramidPeakByVolume(
    targetVolume: Double,
    kind: PyramidKind,
    step: Int = 1,
    repeatPeak: Boolean = false,
): Int {
    require(targetVolume.isFinite() && targetVolume >= 0) {
        "Ciljni volumen mora biti >= 0, dobijeno ${jsNumber(targetVolume)}"
    }
    val target = normalize(targetVolume)
    var best = 0
    var bestDiff = target
    var peak = step
    while (true) {
        val sum = pyramidSum(peak, kind, step, repeatPeak)
        val diff = abs(sum - target)
        if (diff < bestDiff) {
            best = peak
            bestDiff = diff
        }
        if (sum > target) return best
        peak += step
    }
}

/** n(n+1)/2 */
fun triangular(n: Int): Int = n * (n + 1) / 2

/**
 * Sistem 4G / PRD 3.2: JR/ladder vrh je najveci n za koji je n(n+1)/2 <= ceil(p x MAX).
 * Npr. P 40, 55% -> cilj 22 -> n = 6 (zbir 21).
 */
fun ladderPeakByPercent(
    p: Pct,
    max: Int,
): Int {
    val target = reps(p, max)
    var n = 0
    while (triangular(n + 1) <= target) n++
    return n
}

/**
 * Uopstenje `ladderPeakByPercent` za bilo koji oblik (D69-engine): najveci vrh ciji je zbir seme
 * <= ceil(p x MAX). Npr. MAXXING piramida 1-N-N-1 (zbir n(n+1)), 75% P 40 -> cilj 30 -> n = 5.
 */
fun peakBySumPct(
    p: Pct,
    max: Int,
    kind: PyramidKind = PyramidKind.LESTVICA,
    repeatPeak: Boolean = false,
): Int {
    val target = reps(p, max)
    var n = 0
    while (pyramidSum(n + 1, kind, 1, repeatPeak) <= target) n++
    return n
}

/** Svaki stepenik x faktor, ceil (npr. Sir. N = pola skleka: 2,4...34 -> 1,2...17). */
fun scaleScheme(
    scheme: List<Int>,
    factor: Double,
): List<Int> {
    assertPct(factor, "factor")
    return scheme.map { ceilSafe(it * factor) }
}

/** Sistem 4F: talas, grupe [5,4,3,2,1] sa vrednostima po grupi -> niz po seriji. */
fun <T> expandGroups(
    groups: List<Int>,
    values: List<T>,
): List<T> {
    require(groups.size == values.size) { "Grupe i vrednosti moraju imati istu duzinu" }
    return groups.flatMapIndexed { i, count -> List(count) { values[i] } }
}

/** Sistem 4F / 5: pauza = s po ponavljanju x ponavljanja (+ dodatak). */
fun restPerRep(
    repCount: Int,
    perRepSec: Int,
    extraSec: Int = 0,
): Int = repCount * perRepSec + extraSec

/** Sistem 4G: myo serija `a + b + c` se racuna kao jedna serija. */
fun myoTotals(
    mains: List<Int>,
    tail: List<Int>,
): List<Int> {
    val t = schemeSum(tail)
    return mains.map { it + t }
}

/** Sistem 12.1: volumen u "max jedinicama" = zbir (serije x %). */
fun volumeMaxUnits(
    sets: Int,
    p: Pct,
): Double = normalize(sets * p)

/** Volumen seme u max jedinicama (zbir / MAX). */
fun schemeMaxUnits(
    scheme: List<Int>,
    max: Int,
): Double = if (max <= 0) 0.0 else normalize(schemeSum(scheme).toDouble() / max)

/** Sistem 13.3: `max(2, round(s x V))`, ali nikad vise od plana (1 serija ostaje 1). Iz `elbow/modifiers.ts`. */
fun scaleSets(
    sets: Int,
    v: Double,
): Int = if (v >= 1) sets else minOf(sets, maxOf(2, jsRoundInt(normalize(sets * v))))

/** Sistem 13.3: vrh piramide x sqrt(V) (ceil i poravnanje radi `blocks/`). Iz `elbow/modifiers.ts`. */
fun scalePeak(
    peak: Double,
    v: Double,
): Double = if (v >= 1) peak else normalize(peak * sqrt(v))
