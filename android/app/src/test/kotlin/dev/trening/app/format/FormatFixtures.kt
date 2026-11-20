package dev.trening.app.format

import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockMeta
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.SetFormula
import dev.trening.engine.model.TestCode
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement

// Gradivni blokovi za testove formata (isti podrazumevani brojevi kao `web/tests/format/notation.test.ts`).

internal fun item(
    position: Int = 0,
    exercise: ExerciseCode = ExerciseCode.ZGIB,
    base: TestCode? = TestCode.Z,
    baseValue: Int? = 45,
    pct: Double? = 0.6,
    plannedPct: Double? = 0.6,
    reps: Int? = 27,
    scheme: List<Int>? = null,
    durationSec: Int? = null,
    perLeg: Boolean = false,
    substitutedFrom: ExerciseCode? = null,
    note: String? = null,
): GeneratedItem =
    GeneratedItem(
        position = position,
        exerciseCode = exercise,
        baseCode = base,
        baseValue = baseValue,
        pct = pct,
        plannedPct = plannedPct,
        reps = reps,
        repsScheme = scheme,
        durationSec = durationSec,
        perLeg = perLeg,
        substitutedFrom = substitutedFrom,
        note = note,
    )

internal fun block(
    items: List<GeneratedItem> = listOf(item()),
    kind: BlockKind = BlockKind.RAVNE,
    label: String? = null,
    sets: Int? = 5,
    restKind: RestKind = RestKind.FIKSNA,
    restSec: Int? = 300,
    restPerRepSec: Int? = null,
    emomIntervalSec: Int? = null,
    meta: BlockMeta = JsonObject(emptyMap()),
): GeneratedBlock =
    GeneratedBlock(
        position = 0,
        kind = kind,
        label = label,
        sets = sets,
        restKind = restKind,
        restSec = restSec,
        restPerRepSec = restPerRepSec,
        emomIntervalSec = emomIntervalSec,
        meta = meta,
        items = items,
    )

internal inline fun <reified T> json(value: T): JsonElement = EngineJson.encodeToJsonElement(value)

internal fun setFormula(
    base: TestCode,
    baseValue: Int,
    pct: Double,
): SetFormula = SetFormula(base, baseValue, pct, pct)
