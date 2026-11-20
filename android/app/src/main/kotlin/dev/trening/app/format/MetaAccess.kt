package dev.trening.app.format

import dev.trening.engine.model.BlockMeta
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

// Citanje `plan_block.meta` samo za prikaz: kao TS `typeof === "number"` / `string` / `=== true`,
// pogresan tip daje `null` (nikad izuzetak).

internal fun BlockMeta.number(key: String): Int? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull

internal fun BlockMeta.decimal(key: String): Double? =
    (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull

internal fun BlockMeta.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

internal fun BlockMeta.flag(key: String): Boolean =
    (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == true

/** Niz celih brojeva; `null` ako kljuca nema ili nije niz. */
internal fun BlockMeta.numbers(key: String): List<Int>? =
    (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.intOrNull }

internal fun BlockMeta.isArray(key: String): Boolean = this[key] is JsonArray

internal fun BlockMeta.obj(key: String): JsonObject? = this[key] as? JsonObject
