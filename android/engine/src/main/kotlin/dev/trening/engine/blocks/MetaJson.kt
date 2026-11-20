package dev.trening.engine.blocks

import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.RestExtra
import dev.trening.engine.model.SetFormula
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

// Upis kljuceva u `plan_block.meta` (izmenljiva mapa u `ExpandEnv`). Tipovi su iz `model/BlockMeta.kt`.

internal fun jsonInt(v: Int): JsonElement = JsonPrimitive(v)

internal fun jsonInts(v: List<Int>): JsonElement = JsonArray(v.map { JsonPrimitive(it) })

/** Objekat tipa `T` kao JSON element (`null` polja se ne upisuju, kao u `EngineJson`). */
internal fun <T> jsonOf(
    serializer: KSerializer<T>,
    value: T,
): JsonElement = EngineJson.encodeToJsonElement(serializer, value)

/** `meta.setFormulas`: kljuc = `position` stavke kao string. */
internal fun MutableMap<String, JsonElement>.putSetFormulas(formulas: Map<String, List<SetFormula>>) {
    put(
        MetaKeys.SET_FORMULAS,
        jsonOf(MapSerializer(String.serializer(), ListSerializer(SetFormula.serializer())), formulas),
    )
}

/** `meta.restExtraSec`: jedan broj ili niz po grupi (talas). */
internal fun MutableMap<String, JsonElement>.putRestExtra(extra: RestExtra) {
    put(MetaKeys.REST_EXTRA_SEC, jsonOf(RestExtra.serializer(), extra))
}

/** Upisuje `null` kao JSON `null` (TS `meta.previous = null`), ostalo kao ceo broj. */
internal fun jsonIntOrNull(v: Int?): JsonElement = if (v == null) JsonNull else JsonPrimitive(v)

internal fun jsonStringOrNull(v: String?): JsonElement = if (v == null) JsonNull else JsonPrimitive(v)
