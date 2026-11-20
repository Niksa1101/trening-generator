package dev.trening.engine.legacy

import dev.trening.engine.catalog.getExercise
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.blockKind
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Razvijanje blokova test nedelje i retesta (TS `expandBlock`, grane `test` i `tekst`). Test nedelja sadrzi samo
// te dve vrste blokova, pa ovo ne zavisi od dispecera blokova (T020); T068 moze da pozove dispecer umesto ovoga.

/** Jedan blok dana test nedelje; [position] je mesto u danu, [maxes] daje prethodni max i gumu za retest (F3.3). */
internal fun expandTestWeekBlock(
    spec: BlockSpec,
    maxes: MaxTable,
    position: Int,
): GeneratedBlock {
    val meta = LinkedHashMap<String, JsonElement>(spec.meta ?: JsonObject(emptyMap()))
    return when (spec) {
        is BlockSpec.Tekst -> {
            spec.exercise?.let { meta[MetaKeys.EXERCISE_CODE] = JsonPrimitive(it.code) }
            GeneratedBlock(
                position = position,
                kind = BlockKind.TEKST,
                label = spec.label,
                restKind = RestKind.NEMA,
                text = spec.text,
                meta = JsonObject(meta),
                items = emptyList(),
            )
        }

        is BlockSpec.Test -> expandTest(spec, maxes, position, meta)

        else -> throw EngineException("invalid_spec", "Test nedelja ne sadrži blok ${spec.blockKind.code}")
    }
}

/** Blokovi jednog dana, pozicije 0..n-1. */
internal fun expandTestWeekBlocks(
    specs: List<BlockSpec>,
    maxes: MaxTable,
): List<GeneratedBlock> = specs.mapIndexed { i, s -> expandTestWeekBlock(s, maxes, i) }

private fun expandTest(
    spec: BlockSpec.Test,
    maxes: MaxTable,
    position: Int,
    meta: MutableMap<String, JsonElement>,
): GeneratedBlock {
    // D18-engine: test je blok bez stavki (rezultat ide u `test_result`); sve o testu je u `meta`.
    val def = getExercise(spec.exercise)
    val prev = maxes[spec.test]
    meta[MetaKeys.TEST_CODE] = JsonPrimitive(spec.test.code)
    meta[MetaKeys.EXERCISE_CODE] = JsonPrimitive(spec.exercise.code)
    meta[MetaKeys.PROTOCOL] = JsonPrimitive(spec.protocol.code)
    meta[MetaKeys.PER_LEG] = JsonPrimitive(spec.perLeg ?: def.perLeg)
    if (spec.paused == true) meta[MetaKeys.PAUSED] = JsonPrimitive(true)
    spec.rir?.let { meta[MetaKeys.RIR] = JsonPrimitive(it) }
    meta[MetaKeys.PREVIOUS] = prev?.let { JsonPrimitive(it.value) } ?: JsonNull
    meta[MetaKeys.BAND] = prev?.band?.let { JsonPrimitive(it) } ?: JsonNull
    val beep = spec.protocol == TestProtocol.BEEP
    val interval = spec.intervalSec
    if (beep) {
        if (interval == null) throw EngineException("invalid_spec", "Beep test traži intervalSec")
        if (interval < 1) {
            throw EngineException("invalid_spec", "intervalSec mora biti ceo broj ≥ 1, dobijeno $interval")
        }
        meta[MetaKeys.BEEP_INTERVAL_SEC] = JsonPrimitive(interval)
    }
    return GeneratedBlock(
        position = position,
        kind = BlockKind.TEST,
        label = spec.label ?: "Test: ${def.name}",
        sets = if (beep) null else 1,
        restKind = if (beep) RestKind.EMOM else RestKind.NEMA,
        emomIntervalSec = if (beep) interval else null,
        text = spec.text,
        meta = JsonObject(meta),
        items = emptyList(),
    )
}
