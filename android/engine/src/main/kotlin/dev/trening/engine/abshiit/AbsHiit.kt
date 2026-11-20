package dev.trening.engine.abshiit

import dev.trening.engine.blocks.expandBlock
import dev.trening.engine.blocks.invalidSpec
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockMeta
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExpandContext
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.decode
import dev.trening.engine.model.intOrNull
import dev.trening.engine.model.stringOrNull
import dev.trening.engine.templates.PlaceholderIntensity
import dev.trening.engine.templates.isPlaceholder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private const val FILLED = "filled"
private const val INTENSITY = "intensity"
private const val COMBO = "combo"
private const val ROTATE = "rotate"
private const val DESCRIPTION = "description"
private const val SUBSTITUTED_FROM = "substitutedFrom"
private const val CIRCUITS = "circuits"
private const val CIRCUIT_REST_SEC = "circuitRestSec"
private const val CIRCUIT_REST_MAX_SEC = "circuitRestMaxSec"

private val burpiFamily = setOf(ExerciseCode.BURPI, ExerciseCode.BURPI_SA_SKLEKOM, ExerciseCode.POLU_BURPI)

data class AbsHiitContext(
    /** Prva trening nedelja ima indeks 0. Deload ne pomera indeks šablona. */
    val weekOrdinal: Int,
    val cycleOrdinal: Int,
    val elbowPhase: ElbowPhase? = null,
)

fun absHiitLevel(
    kind: BlockKind,
    weekOrdinal: Int,
    cycleOrdinal: Int,
): Int {
    if (weekOrdinal < 0) throw invalidSpec("weekOrdinal mora biti ≥ 0, dobijeno $weekOrdinal")
    if (cycleOrdinal < 1) throw invalidSpec("cycleOrdinal mora biti ≥ 1, dobijeno $cycleOrdinal")
    val cap =
        when (kind) {
            BlockKind.ABS -> ABS_MAX_LEVEL
            BlockKind.HIIT -> HIIT_MAX_LEVEL
            else -> throw invalidSpec("Očekivan ABS ili HIIT blok, dobijeno ${kind.code}")
        }
    val start = if (cycleOrdinal == 1) 1 else 2
    return (start + weekOrdinal / 2).coerceAtMost(cap)
}

fun hangAllowed(phase: ElbowPhase?): Boolean = phase == null || phase >= ElbowPhase.L3

fun fullBurpiAllowed(phase: ElbowPhase?): Boolean = phase == null || phase >= ElbowPhase.L2

/** Popunjava samo prazne blokove označene kao placeholder (D17). */
fun fillAbsHiit(
    spec: BlockSpec,
    ctx: AbsHiitContext,
): BlockSpec {
    if (!isPlaceholder(spec)) return spec
    val meta = checkNotNull(spec.meta)
    return when (spec) {
        is BlockSpec.Abs -> {
            val light = meta.stringOrNull(INTENSITY) == PlaceholderIntensity.LAGANO.code
            val level = if (light) 1 else absHiitLevel(BlockKind.ABS, ctx.weekOrdinal, ctx.cycleOrdinal)
            fillAbs(meta, ABS_LEVELS[level - 1], ctx.elbowPhase)
        }
        is BlockSpec.Hiit -> {
            val half = meta.stringOrNull(INTENSITY) == PlaceholderIntensity.POLA.code
            val level = if (half) 1 else absHiitLevel(BlockKind.HIIT, ctx.weekOrdinal, ctx.cycleOrdinal)
            fillHiit(meta, HIIT_LEVELS[level - 1], ctx.elbowPhase, half)
        }
        else -> spec
    }
}

/** Propušta popunjeni blok kroz iste modifikatore kao i ostatak plana. */
fun expandAbsHiit(
    spec: BlockSpec,
    maxes: MaxTable,
    ctx: AbsHiitContext,
    expandCtx: ExpandContext = ExpandContext(),
): GeneratedBlock {
    val block = expandBlock(fillAbsHiit(spec, ctx), maxes, expandCtx)
    val substitutions = block.meta.decode<Map<String, ExerciseCode>>(SUBSTITUTED_FROM).orEmpty()
    return block.copy(
        text = block.meta.stringOrNull(DESCRIPTION) ?: block.text,
        items =
            block.items.map { item ->
                val original = substitutions[item.position.toString()]
                if (item.substitutedFrom == null && original != null) item.copy(substitutedFrom = original) else item
            },
    )
}

private fun fillAbs(
    source: BlockMeta,
    level: AbsLevel,
    phase: ElbowPhase?,
): BlockSpec.Abs {
    val items =
        level.items.map { movement ->
            if (hangAllowed(phase) || !getExercise(movement.exercise).hang) {
                movement.toItem()
            } else {
                val replacement =
                    movement.noHang ?: throw invalidSpec("ABS vežba u visu nema zamenu: ${movement.exercise.code}")
                replacement.toItem().copy(
                    note = substitutionNote(movement.exercise),
                    substitutedFrom = movement.exercise,
                )
            }
        }
    val description =
        "ABS ${level.level}: ${items.size} vežbi u krugu redom bez pauze, " +
            "${level.rounds} kruga, ${level.roundRestSec}s između krugova."
    return BlockSpec.Abs(
        level = level.level,
        rounds = level.rounds,
        items = items.map { it.copy(substitutedFrom = null) },
        rest = RestSpec.Fiksna(level.roundRestSec),
        label = "ABS ${level.level}",
        meta = filledMeta(source, level.level, description, items),
    )
}

private fun fillHiit(
    source: BlockMeta,
    level: HiitLevel,
    phase: ElbowPhase?,
    half: Boolean,
): BlockSpec.Hiit {
    val combo = source[COMBO]?.jsonPrimitive?.booleanOrNull == true
    val exercises =
        if (combo) {
            val abs = COMBO_ABS[level.level - 1]
            level.exercises.flatMapIndexed { i, exercise -> listOf(exercise, abs[i % abs.size]) }
        } else {
            level.exercises
        }
    val items = exercises.map { hiitItem(it, phase) }
    val rounds = if (half) (level.rounds + 1) / 2 else level.rounds
    val name = if (combo) "ABS-HIIT" else "HIIT"
    val label = "$name ${level.level}" + if (half) " (pola)" else ""
    val description =
        "$label: ${level.workSec}s rad / ${level.restSec}s odmor, $rounds rundi, vežbe se smenjuju redom." +
            circuitDescription(source)
    return BlockSpec.Hiit(
        level = level.level,
        rounds = rounds,
        items = items.map { it.copy(substitutedFrom = null) },
        workSec = level.workSec,
        restSec = level.restSec,
        label = label,
        meta = filledMeta(source, level.level, description, items, rotate = true),
    )
}

private fun AbsMovement.toItem(): ItemSpec =
    ItemSpec(exercise = exercise, fixedReps = dose.reps, durationSec = dose.sec, note = note)

private fun hiitItem(
    exercise: ExerciseCode,
    phase: ElbowPhase?,
): ItemSpec =
    when {
        exercise in burpiFamily && !fullBurpiAllowed(phase) ->
            ItemSpec(
                exercise = ExerciseCode.POLU_BURPI_BEZ_SKLEKA,
                note = substitutionNote(exercise),
                substitutedFrom = exercise,
            )
        !hangAllowed(phase) && getExercise(exercise).hang ->
            throw invalidSpec("HIIT vežba u visu nema zamenu: ${exercise.code}")
        else -> ItemSpec(exercise = exercise)
    }

private fun substitutionNote(exercise: ExerciseCode): String = "umesto: ${getExercise(exercise).name} (lakat)"

private fun circuitDescription(source: BlockMeta): String {
    val circuits = source.intOrNull(CIRCUITS) ?: 1
    if (circuits <= 1) return ""
    val rest = source.intOrNull(CIRCUIT_REST_SEC)
    val maxRest = source.intOrNull(CIRCUIT_REST_MAX_SEC) ?: rest ?: 180
    return " $circuits kruga, između krugova ${rest ?: 120}–${maxRest}s."
}

private fun filledMeta(
    source: BlockMeta,
    level: Int,
    description: String,
    items: List<ItemSpec>,
    rotate: Boolean = false,
): BlockMeta =
    buildJsonObject {
        source.forEach { (key, value) -> if (key != MetaKeys.PLACEHOLDER) put(key, value) }
        put(FILLED, true)
        put(MetaKeys.LEVEL, level)
        put(DESCRIPTION, description)
        if (rotate) put(ROTATE, true)
        val substitutions =
            items
                .mapIndexedNotNull { i, item -> item.substitutedFrom?.let { i.toString() to JsonPrimitive(it.code) } }
                .toMap()
        if (substitutions.isNotEmpty()) put(SUBSTITUTED_FROM, JsonObject(substitutions))
    }
