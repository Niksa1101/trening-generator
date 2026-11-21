package dev.trening.engine.elbow

import dev.trening.engine.catalog.getExercise
import dev.trening.engine.catalog.isDipsFamily
import dev.trening.engine.formula.normalize
import dev.trening.engine.formula.reps
import dev.trening.engine.formula.scalePeak
import dev.trening.engine.formula.scaleSets
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.PartialModifiers
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.Pct
import dev.trening.engine.model.PctQuery
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.model.VolumeQuery
import dev.trening.engine.model.blockKind
import dev.trening.engine.model.penalty
import dev.trening.engine.templates.blockItems
import kotlin.math.floor

// Primena L/P faza na formulu (Sistem 13.3, PRD F7.3-F7.4; D38-engine). Port `elbow/modifiers.ts`.
//  - serije: max(2, round(serije x V)), nikad vise od plana; piramide/lestvice: vrh x sqrt(V) (`formula/`: `scaleSets`,
//    `scalePeak`); EMOM: runde x V, interval x faktor pauze; procenat: min(%, plafon),
//  - V bloka = najmanji V obrazaca njegovih stavki (vuca, sklek varijante, noge); porodica propadanja i njene zamene
//    idu tokom P (struktura ostaje, V = 1),
//  - donja granica tolerisanog: po seriji kroz plafon (granica pobedjuje plafon, ali ne prelazi plan), ukupno po
//    treningu kroz V (najvise do punog plana),
//  - rast <= 15% nedeljno po vezbi (vuca i sklek varijante) u odnosu na isti slot prethodne trening nedelje;
//    tolerisano pobedjuje i ovo ogranicenje.

/** PRD F7.4: najveci nedeljni rast po vezbi. */
const val MAX_WEEKLY_GROWTH: Double = 0.15

/** Najmanji faktor volumena bloka kojim ogranicenje rasta sme da spusti blok. */
const val MIN_VOLUME_FACTOR: Double = 0.25

/** Okruzenje modifikatora: faze, nedelje u fazama, efektivni maxevi i tolerisana doza. */
data class ElbowModifierEnv(
    val elbow: ElbowPhase,
    val elbowWeek: Int,
    val dips: DipsPhase,
    val dipsWeek: Int,
    val maxes: MaxTable? = null,
    val tolerated: List<ToleratedVolume>? = null,
)

// ---------------------------------------------------------------------------
// V (serije, vrh)
// ---------------------------------------------------------------------------

/** Da li stavka ide tokom P (porodica propadanja, pred-vezbe i njihove zamene). */
fun isDipsFlow(
    exercise: ExerciseCode,
    substitutedFrom: ExerciseCode? = null,
): Boolean {
    val family = getExercise(exercise).family
    return family == ExerciseFamily.PROPADANJE ||
        family == ExerciseFamily.P_PREVEZBA ||
        (substitutedFrom != null && isDipsFamily(substitutedFrom))
}

/** V faktor jedne vezbe po obrascu; `null` = ne utice (P tok, core, tekst). */
fun exerciseVolume(
    elbow: ElbowPhase,
    exercise: ExerciseCode,
    substitutedFrom: ExerciseCode? = null,
): Double? {
    if (isDipsFlow(exercise, substitutedFrom)) return null
    val v = elbowParams(elbow).volume
    return when (getExercise(exercise).pattern) {
        Pattern.VUCA -> v.vuca
        Pattern.POTISAK -> v.potisak
        Pattern.NOGE -> v.noge
        else -> null
    }
}

private fun minVolume(
    elbow: ElbowPhase,
    items: List<Pair<ExerciseCode, ExerciseCode?>>,
): Double {
    var v = 1.0
    for ((exercise, from) in items) {
        val x = exerciseVolume(elbow, exercise, from)
        if (x != null) v = minOf(v, x)
    }
    return v
}

/** Blokovi na koje V ne deluje (nemaju serije ni vrh iz sablona). */
private val FIXED_VOLUME_KINDS: Set<BlockKind> =
    setOf(BlockKind.ACTIVE_REST, BlockKind.TEKST, BlockKind.TEST, BlockKind.ABS, BlockKind.HIIT)

fun volumeAdjustable(spec: BlockSpec): Boolean = spec.blockKind !in FIXED_VOLUME_KINDS

/** V bloka iz specifikacije (posle zamena): najmanji V njegovih stavki. */
fun blockVolumeFactor(
    elbow: ElbowPhase,
    spec: BlockSpec,
): Double =
    if (volumeAdjustable(spec)) {
        minVolume(elbow, blockItems(spec).map { it.exercise to it.substitutedFrom })
    } else {
        1.0
    }

/** V iz upita bloka (bez podatka o zameni; za `modifiers(ctx)` bez `expandDay`). */
fun queryVolumeFactor(
    elbow: ElbowPhase,
    q: VolumeQuery,
): Double = minVolume(elbow, q.exercises.map { it to null })

// ---------------------------------------------------------------------------
// I plafon i donja granica tolerisanog
// ---------------------------------------------------------------------------

/** I plafon za vezbu (13.2, 13.6); `null` = bez plafona. */
fun capFor(
    env: ElbowModifierEnv,
    exercise: ExerciseCode,
): Pct? {
    val def = getExercise(exercise)
    val l = elbowParams(env.elbow)
    return when {
        // Propadanje (P4 i vracene vezbe): 60 -> 70 -> 80%, pa plafon skleka po L pravilima.
        def.family == ExerciseFamily.PROPADANJE -> {
            val cap = dipsParams(env.dips).cap
            if (cap != null && env.dipsWeek < cap.size) minOf(byWeek(cap, env.dipsWeek), l.pushCap) else l.pushCap
        }
        def.family == ExerciseFamily.P_PREVEZBA -> dipsParams(env.dips).cap?.let { byWeek(it, env.dipsWeek) }
        def.pattern == Pattern.VUCA -> pullCapFor(env.elbow, env.elbowWeek)
        def.pattern == Pattern.POTISAK -> l.pushCap
        else -> null
    }
}

/** Najmanji procenat (2 decimale) za koji je ceil(p x max) >= `target`. */
fun floorPct(
    target: Int,
    max: Int,
): Pct = (floor(normalize(100.0 * (target - 1) / max)) + 1) / 100

private val FLOOR_KINDS: Set<BlockKind> =
    setOf(
        BlockKind.RAVNE,
        BlockKind.TEMPO,
        BlockKind.SUPERSET,
        BlockKind.KOMPLEKS,
        BlockKind.EMOM,
        BlockKind.TOP_BACKOFF,
        BlockKind.TALAS,
        BlockKind.KRUZNI,
    )

fun toleratedFor(
    env: ElbowModifierEnv,
    exercise: ExerciseCode,
): ToleratedVolume? = env.tolerated?.firstOrNull { it.exercise == exercise }

/**
 * Korak 6: `min(%, plafon)`, pa donja granica tolerisanog po seriji (F7.4): ako plafon spusti seriju ispod
 * `min(tolerisano, plan)` ponavljanja, procenat se vraca na najmanji koji to daje.
 */
fun elbowCapPct(
    env: ElbowModifierEnv,
    q: PctQuery,
): Pct {
    val cap = capFor(env, q.exercise)
    val capped = if (cap == null) q.pct else minOf(q.pct, cap)
    val tol = toleratedFor(env, q.exercise)?.repsPerSet
    val base = q.base
    if (tol == null || tol == 0 || capped >= q.pct || base == null || q.blockKind !in FLOOR_KINDS) return capped
    val max = env.maxes?.get(base)?.value
    if (max == null || max == 0) return capped
    val target = minOf(tol, reps(q.pct, max))
    return maxOf(capped, minOf(q.pct, floorPct(target, max)))
}

// ---------------------------------------------------------------------------
// Pauze
// ---------------------------------------------------------------------------

/**
 * Korak 9: faktor pauze L faze za blokove sa vucom ili potiskom; samostalni P blokovi (samo pred-vezbe / propadanje)
 * imaju faktor P faze (P3 x1.25), noge i core 1.
 */
fun elbowRestFactor(
    env: ElbowModifierEnv,
    q: VolumeQuery,
): Double =
    when {
        q.exercises.isNotEmpty() && q.exercises.all { isDipsFlow(it) } -> dipsParams(env.dips).restFactor
        Pattern.VUCA in q.patterns || Pattern.POTISAK in q.patterns -> elbowParams(env.elbow).restFactor
        else -> 1.0
    }

/** Modifikatori bloka; `factor` = V bloka (`null` -> iz upita). */
fun elbowBlockModifiers(
    env: ElbowModifierEnv,
    factor: Double?,
): PartialModifiers {
    fun v(q: VolumeQuery): Double = factor ?: queryVolumeFactor(env.elbow, q)
    return PartialModifiers(
        capPct = { q -> elbowCapPct(env, q) },
        sets = { n, q -> scaleSets(n, v(q)) },
        peak = { p, q -> scalePeak(p, v(q)) },
        restFactor = { q -> elbowRestFactor(env, q) },
    )
}

// ---------------------------------------------------------------------------
// Volumen (rast <= 15%, tolerisano ukupno)
// ---------------------------------------------------------------------------

/** Blokovi cija je sema jedna serija (stepenici / delovi), x broj serija. */
private val PER_SET_SCHEME_KINDS: Set<BlockKind> = setOf(BlockKind.JR, BlockKind.LADDER, BlockKind.TH_BH)

/** Ukupno ponavljanja stavke u bloku (vremenske stavke 0; penalty serija nije planirana, 0). */
fun itemVolume(
    block: GeneratedBlock,
    item: GeneratedItem,
): Int {
    val sets = block.sets ?: 1
    if (block.meta.penalty?.position == item.position) return 0
    val scheme = item.repsScheme
    if (scheme != null) {
        val sum = scheme.sum()
        return if (block.kind in PER_SET_SCHEME_KINDS) sum * sets else sum
    }
    val reps = item.reps
    return if (reps != null) reps * sets else 0
}

/** Vezbe na koje se odnosi ogranicenje rasta: vuca i sklek varijante van P toka. */
fun isGrowthTracked(item: GeneratedItem): Boolean {
    val def = getExercise(item.exerciseCode)
    if (isDipsFlow(item.exerciseCode, item.substitutedFrom)) return false
    return def.pattern == Pattern.VUCA || def.family == ExerciseFamily.SKLEK
}

/** Ukupan volumen po vezbi (redosled prvog pojavljivanja). */
typealias VolumeMap = Map<ExerciseCode, Int>

fun dayVolumes(
    blocks: List<GeneratedBlock>,
    filter: (GeneratedItem) -> Boolean = { true },
): VolumeMap {
    val out = linkedMapOf<ExerciseCode, Int>()
    for (b in blocks) {
        for (it in b.items) {
            if (!filter(it)) continue
            out[it.exerciseCode] = (out[it.exerciseCode] ?: 0) + itemVolume(b, it)
        }
    }
    return out
}

private fun blocksWith(
    blocks: List<GeneratedBlock>,
    exercise: ExerciseCode,
    adjustable: List<Boolean>?,
): List<Int> =
    blocks
        .filter { b -> b.items.any { it.exerciseCode == exercise } && adjustable?.getOrNull(b.position) != false }
        .map { it.position }

/** Ulaz [controlVolume]. */
class VolumeControl(
    /** Nominalni V po bloku (pozicija). */
    val nominal: List<Double>,
    /** Prosiri dan sa V po bloku. */
    val expand: (List<Double>) -> List<GeneratedBlock>,
    /** Najvise ukupno po vezbi (rast <= 15%). */
    val limits: Map<ExerciseCode, Double>,
    /** Tolerisano ukupno po treningu (pre poredjenja sa punim planom). */
    val floors: Map<ExerciseCode, Double>,
    /** Blokovi na koje V deluje (podrazumevano svi). */
    val adjustable: List<Boolean>? = null,
)

/** Sta je ogranicilo V bloka: rast ili tolerisana doza. */
enum class VolumeLimit(
    val code: String,
) {
    RAST("rast"),
    TOLERISANO("tolerisano"),
}

class VolumeResult(
    val blocks: List<GeneratedBlock>,
    val factors: List<Double>,
    val limitedBy: List<VolumeLimit?>,
)

private const val MAX_ITER = 30
private const val EPS = 1e-9
private const val SHRINK_STEP = 0.02
private const val GROW_STEP = 0.05
private const val NO_VOLUME_RATIO = 2.0

/**
 * Faktori V po bloku: nominalni -> spusteni dok vezba ne predje granicu rasta (najvise do [MIN_VOLUME_FACTOR]) ->
 * podignuti dok ukupno ne dostigne `min(tolerisano, pun plan)` (najvise V = 1).
 */
fun controlVolume(c: VolumeControl): VolumeResult {
    val f = c.nominal.toMutableList()
    val limitedBy = MutableList<VolumeLimit?>(f.size) { null }
    var blocks = c.expand(f)

    if (c.limits.isNotEmpty()) {
        for (iter in 0 until MAX_ITER) {
            val vol = dayVolumes(blocks, ::isGrowthTracked)
            var changed = false
            for ((e, limit) in c.limits) {
                val v = (vol[e] ?: 0).toDouble()
                if (v <= limit + EPS) continue
                val ratio = limit / v
                for (pos in blocksWith(blocks, e, c.adjustable)) {
                    val next = maxOf(MIN_VOLUME_FACTOR, minOf(f[pos] * ratio, f[pos] - SHRINK_STEP))
                    if (next < f[pos]) {
                        f[pos] = next
                        limitedBy[pos] = VolumeLimit.RAST
                        changed = true
                    }
                }
            }
            if (!changed) break
            blocks = c.expand(f)
        }
    }

    if (c.floors.isNotEmpty()) {
        val full = dayVolumes(c.expand(c.nominal.map { 1.0 }))
        for (iter in 0 until MAX_ITER) {
            val vol = dayVolumes(blocks)
            var changed = false
            for ((e, tol) in c.floors) {
                val target = minOf(tol, (full[e] ?: 0).toDouble())
                val v = (vol[e] ?: 0).toDouble()
                if (v >= target) continue
                val ratio = if (v > 0) target / v else NO_VOLUME_RATIO
                for (pos in blocksWith(blocks, e, c.adjustable)) {
                    val next = minOf(1.0, maxOf(f[pos] * ratio, f[pos] + GROW_STEP))
                    if (next > f[pos]) {
                        f[pos] = next
                        limitedBy[pos] = VolumeLimit.TOLERISANO
                        changed = true
                    }
                }
            }
            if (!changed) break
            blocks = c.expand(f)
        }
    }
    return VolumeResult(blocks, f, limitedBy)
}
