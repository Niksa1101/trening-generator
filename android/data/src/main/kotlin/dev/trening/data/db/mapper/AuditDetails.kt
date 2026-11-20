package dev.trening.data.db.mapper

import dev.trening.data.db.constraint.ProfileConstraints
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * `details_json` za `audit_log` (DB 3.10): samo id-jevi povezanih redova i kratki kodovi (npr. guard koji je
 * odbio), nikad zdravstvene vrednosti ni slobodan tekst. Ograničenje je tipsko: ključ koji nosi id se završava
 * sa `_id` / `_ids`, a kod počinje malim slovom (čist broj, npr. ocena bola ili masa, se odbija).
 *
 * ```
 * AuditDetails.of { id("plan_version_id", 12); code("guard", "stale") }.json
 * ```
 */
class AuditDetails private constructor(
    private val entries: Map<String, JsonElement>,
) {
    /** Kompaktan JSON objekat, ključevi po abecedi (isti ulaz daje isti tekst). */
    val json: String = JsonObject(entries.toSortedMap()).toString()

    init {
        require(json.length <= ProfileConstraints.MAX_AUDIT_DETAILS) { "details_json je predugačak (${json.length})" }
    }

    class Builder {
        private val entries = mutableMapOf<String, JsonElement>()

        /** Id jednog povezanog reda; ključ se završava sa `_id`. */
        fun id(
            key: String,
            value: Long,
        ) {
            put(key, JsonPrimitive(value), suffix = "_id")
        }

        /** Id-jevi povezanih redova; ključ se završava sa `_ids`. */
        fun ids(
            key: String,
            values: List<Long>,
        ) {
            put(key, JsonArray(values.map(::JsonPrimitive)), suffix = "_ids")
        }

        /** Kratak kod (guard, razlog, vrsta): `a-z0-9_:.-`, počinje slovom, najviše 64 znaka. */
        fun code(
            key: String,
            value: String,
        ) {
            require(CODE.matches(value)) { "Neispravan kod u audit detaljima ($key)" }
            put(key, JsonPrimitive(value), suffix = null)
        }

        internal fun build(): AuditDetails = AuditDetails(entries.toMap())

        private fun put(
            key: String,
            value: JsonElement,
            suffix: String?,
        ) {
            require(KEY.matches(key)) { "Neispravan ključ u audit detaljima: $key" }
            require(suffix == null || key.endsWith(suffix)) { "Ključ '$key' mora da se završi sa '$suffix'" }
            require(
                suffix != null || !key.endsWith("_id") && !key.endsWith("_ids"),
            ) { "Ključ '$key' je rezervisan za id-jeve" }
            require(entries.put(key, value) == null) { "Dupliran ključ u audit detaljima: $key" }
        }
    }

    companion object {
        private val KEY = Regex("[a-z][a-z0-9_]{0,39}")
        private val CODE = Regex("[a-z][a-z0-9_:.\\-]{0,63}")

        val EMPTY: AuditDetails = AuditDetails(emptyMap())

        fun of(block: Builder.() -> Unit): AuditDetails = Builder().apply(block).build()
    }
}
