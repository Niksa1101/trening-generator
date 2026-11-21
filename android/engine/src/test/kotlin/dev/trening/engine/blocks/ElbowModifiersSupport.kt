package dev.trening.engine.blocks

import dev.trening.engine.elbow.ElbowModifierEnv
import dev.trening.engine.elbow.elbowBlockModifiers
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.PartialModifiers
import dev.trening.engine.model.ToleratedVolume
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

/**
 * Lakat modifikatori za parity vektore (`kind: "elbow"` u `parity/blocks.json`: `elbow`, `dips`, `elbowWeek`,
 * `dipsWeek`, `factor`, `tolerated`, `maxes`). `maxes` u opisu je ime tabele iz `maxSets`; opis bez njega nema donju
 * granicu tolerisanog.
 */
internal fun elbowModifiers(
    desc: JsonObject,
    maxSets: Map<String, MaxTable>,
): PartialModifiers {
    fun phase(key: String): String = desc.getValue(key).jsonPrimitive.content

    val env =
        ElbowModifierEnv(
            elbow = EngineJson.decodeFromJsonElement(ElbowPhase.serializer(), JsonPrimitive(phase("elbow"))),
            elbowWeek = desc.getValue("elbowWeek").jsonPrimitive.int,
            dips = EngineJson.decodeFromJsonElement(DipsPhase.serializer(), JsonPrimitive(phase("dips"))),
            dipsWeek = desc.getValue("dipsWeek").jsonPrimitive.int,
            maxes = desc["maxes"]?.takeIf { it !is JsonNull }?.let { checkNotNull(maxSets[it.jsonPrimitive.content]) },
            tolerated =
                desc["tolerated"]?.takeIf { it !is JsonNull }?.let {
                    EngineJson.decodeFromJsonElement(ListSerializer(ToleratedVolume.serializer()), it)
                },
        )
    val factor = desc["factor"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.doubleOrNull
    return elbowBlockModifiers(env, factor)
}
