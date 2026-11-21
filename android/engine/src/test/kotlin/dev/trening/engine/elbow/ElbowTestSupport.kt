package dev.trening.engine.elbow

import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.EffectiveMax
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.PctQuery
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.model.VolumeQuery
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Dekoderi vektora iz `parity/elbow.json` (`maxes` u env/ctx je ime iz `maxSets`). */
internal object ElbowTestSupport {
    val maxSets: Map<String, MaxTable> =
        ElbowVectors.root.getValue("maxSets").jsonObject.mapValues { (_, v) ->
            EngineJson.decodeFromJsonElement(MapSerializer(TestCode.serializer(), EffectiveMax.serializer()), v)
        }

    fun elbow(e: JsonElement): ElbowPhase = EngineJson.decodeFromJsonElement(ElbowPhase.serializer(), e)

    fun dips(e: JsonElement): DipsPhase = EngineJson.decodeFromJsonElement(DipsPhase.serializer(), e)

    fun exercise(e: JsonElement): ExerciseCode = EngineJson.decodeFromJsonElement(ExerciseCode.serializer(), e)

    fun spec(e: JsonElement): BlockSpec = EngineJson.decodeFromJsonElement(BlockSpec.serializer(), e)

    private fun JsonObject.opt(key: String): JsonElement? = get(key)?.takeIf { it !is JsonNull }

    private fun maxesOf(name: JsonElement?): MaxTable? = name?.let { checkNotNull(maxSets[it.jsonPrimitive.content]) }

    fun env(e: JsonElement): ElbowModifierEnv {
        val o = e.jsonObject
        return ElbowModifierEnv(
            elbow = elbow(o.getValue("elbow")),
            elbowWeek = o.getValue("elbowWeek").jsonPrimitive.int,
            dips = dips(o.getValue("dips")),
            dipsWeek = o.getValue("dipsWeek").jsonPrimitive.int,
            maxes = maxesOf(o.opt("maxes")),
            tolerated =
                o.opt("tolerated")?.let {
                    EngineJson.decodeFromJsonElement(ListSerializer(ToleratedVolume.serializer()), it)
                },
        )
    }

    fun substitutionContext(e: JsonElement): SubstitutionContext {
        val o = e.jsonObject
        return SubstitutionContext(
            elbow = elbow(o.getValue("elbow")),
            dips = dips(o.getValue("dips")),
            dipsWeek = o.getValue("dipsWeek").jsonPrimitive.int,
            maxes = maxesOf(o.opt("maxes")),
        )
    }

    fun pctQuery(e: JsonElement): PctQuery {
        val o = e.jsonObject
        return PctQuery(
            blockKind = EngineJson.decodeFromJsonElement(BlockKind.serializer(), o.getValue("blockKind")),
            exercise = exercise(o.getValue("exercise")),
            pattern = o.opt("pattern")?.let { EngineJson.decodeFromJsonElement(Pattern.serializer(), it) },
            base = o.opt("base")?.let { EngineJson.decodeFromJsonElement(TestCode.serializer(), it) },
            pct = o.getValue("pct").jsonPrimitive.double,
        )
    }

    fun volumeQuery(e: JsonElement): VolumeQuery {
        val o = e.jsonObject
        return VolumeQuery(
            blockKind = EngineJson.decodeFromJsonElement(BlockKind.serializer(), o.getValue("blockKind")),
            patterns =
                o.getValue("patterns").jsonArray.map { EngineJson.decodeFromJsonElement(Pattern.serializer(), it) },
            exercises = o.getValue("exercises").jsonArray.map(::exercise),
        )
    }

    fun number(x: Double?): JsonElement = if (x == null) JsonNull else JsonPrimitive(x)
}
