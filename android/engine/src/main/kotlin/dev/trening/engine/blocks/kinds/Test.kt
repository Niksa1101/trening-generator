package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.blocks.assertPositiveInt
import dev.trening.engine.blocks.invalidSpec
import dev.trening.engine.blocks.jsonIntOrNull
import dev.trening.engine.blocks.jsonStringOrNull
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.TestProtocol
import kotlinx.serialization.json.JsonPrimitive

/**
 * Test (Sistem 2; D18-engine): blok bez stavki, jer DB trazi broj ili vreme u `plan_item`, a rezultat ide u
 * `test_result`. Sve o testu je u `meta`; beep protokol je EMOM-ov interval.
 */
internal fun expandTest(
    env: ExpandEnv,
    spec: BlockSpec.Test,
): GeneratedBlock {
    val def = getExercise(spec.exercise)
    val prev = env.maxes[spec.test]
    val meta = env.meta
    meta[MetaKeys.TEST_CODE] = JsonPrimitive(spec.test.code)
    meta[MetaKeys.EXERCISE_CODE] = JsonPrimitive(spec.exercise.code)
    meta[MetaKeys.PROTOCOL] = JsonPrimitive(spec.protocol.code)
    meta[MetaKeys.PER_LEG] = JsonPrimitive(spec.perLeg ?: def.perLeg)
    if (spec.paused == true) meta[MetaKeys.PAUSED] = JsonPrimitive(true)
    spec.rir?.let { meta[MetaKeys.RIR] = JsonPrimitive(it) }
    meta[MetaKeys.PREVIOUS] = jsonIntOrNull(prev?.value)
    meta[MetaKeys.BAND] = jsonStringOrNull(prev?.band)
    val beep = spec.protocol == TestProtocol.BEEP
    if (beep) {
        val interval = spec.intervalSec ?: throw invalidSpec("Beep test traži intervalSec")
        assertPositiveInt("intervalSec", interval)
        meta[MetaKeys.BEEP_INTERVAL_SEC] = JsonPrimitive(interval)
    }
    return env
        .block("Test: ${def.name}")
        .copy(
            sets = if (beep) null else 1,
            restKind = if (beep) RestKind.EMOM else RestKind.NEMA,
            emomIntervalSec = if (beep) spec.intervalSec else null,
            text = spec.text,
        )
}
