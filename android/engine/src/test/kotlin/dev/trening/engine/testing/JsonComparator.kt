package dev.trening.engine.testing

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** Jedna razlika izmedju ocekivanog i dobijenog JSON-a. [expected]/[actual] su `null` kad vrednost nedostaje. */
data class JsonDifference(
    val path: JsonPath,
    val reason: String,
    val expected: String?,
    val actual: String?,
) {
    override fun toString(): String =
        "$path: $reason (ocekivano=${expected ?: "<nema>"}, dobijeno=${actual ?: "<nema>"})"
}

/**
 * Poredjenje JSON stabala za parity i golden testove (TECH 10.3):
 * `null` je isto sto i izostavljen kljuc, brojevi se porede numericki (`1` = `1.0`),
 * ignorisane putanje se preskacu zajedno sa potomcima, a svaka razlika nosi JSON putanju.
 */
object JsonComparator {
    /** Putanje koje parity uvek preskace (verzija engine-a se razlikuje po dizajnu, TECH 4.9). */
    val DEFAULT_IGNORED: List<String> = listOf("\$.engineVersion")

    private const val PREVIEW_LIMIT = 120

    /** Sve razlike, redom (kljucevi sortirani, indeksi rastuci); prazna lista znaci jednako. */
    fun differences(
        expected: JsonElement,
        actual: JsonElement,
        ignoredPaths: List<String> = DEFAULT_IGNORED,
    ): List<JsonDifference> {
        val ignored = ignoredPaths.map(JsonPath::pattern)
        val out = mutableListOf<JsonDifference>()
        compare(JsonPath(), expected, actual, ignored, out)
        return out
    }

    /** Prva razlika ili `null`. */
    fun firstDifference(
        expected: JsonElement,
        actual: JsonElement,
        ignoredPaths: List<String> = DEFAULT_IGNORED,
    ): JsonDifference? = differences(expected, actual, ignoredPaths).firstOrNull()

    private fun compare(
        path: JsonPath,
        expected: JsonElement,
        actual: JsonElement,
        ignored: List<JsonPathPattern>,
        out: MutableList<JsonDifference>,
    ) {
        if (ignored.any { it.covers(path) }) return
        when {
            expected is JsonObject && actual is JsonObject -> compareObjects(path, expected, actual, ignored, out)
            expected is JsonArray && actual is JsonArray -> compareArrays(path, expected, actual, ignored, out)
            expected is JsonPrimitive && actual is JsonPrimitive -> comparePrimitives(path, expected, actual, out)
            else -> out += typeMismatch(path, expected, actual)
        }
    }

    private fun compareObjects(
        path: JsonPath,
        expected: JsonObject,
        actual: JsonObject,
        ignored: List<JsonPathPattern>,
        out: MutableList<JsonDifference>,
    ) {
        for (key in (expected.keys + actual.keys).sorted()) {
            val childPath = path.key(key)
            val e = expected[key] ?: JsonNull
            val a = actual[key] ?: JsonNull
            when {
                e is JsonNull && a is JsonNull -> Unit // null = izostavljeno
                ignored.any { it.covers(childPath) } -> Unit
                e is JsonNull -> out += JsonDifference(childPath, "ocekivano je null/nema", null, preview(a))
                a is JsonNull -> out += JsonDifference(childPath, "dobijeno je null/nema", preview(e), null)
                else -> compare(childPath, e, a, ignored, out)
            }
        }
    }

    private fun compareArrays(
        path: JsonPath,
        expected: JsonArray,
        actual: JsonArray,
        ignored: List<JsonPathPattern>,
        out: MutableList<JsonDifference>,
    ) {
        val common = minOf(expected.size, actual.size)
        for (i in 0 until common) compare(path.index(i), expected[i], actual[i], ignored, out)
        val reason = "razlicita duzina niza (ocekivano ${expected.size}, dobijeno ${actual.size})"
        for (i in common until maxOf(expected.size, actual.size)) {
            val childPath = path.index(i)
            if (ignored.any { it.covers(childPath) }) continue
            out +=
                JsonDifference(
                    childPath,
                    reason,
                    expected.getOrNull(i)?.let(::preview),
                    actual.getOrNull(i)?.let(::preview),
                )
        }
    }

    private fun comparePrimitives(
        path: JsonPath,
        expected: JsonPrimitive,
        actual: JsonPrimitive,
        out: MutableList<JsonDifference>,
    ) {
        when {
            expected is JsonNull && actual is JsonNull -> Unit
            expected.isString != actual.isString -> out += typeMismatch(path, expected, actual)
            expected.isString ->
                if (expected.content != actual.content) {
                    out += JsonDifference(path, "razlicit tekst", preview(expected), preview(actual))
                }
            !sameScalar(expected, actual) ->
                out += JsonDifference(path, "razlicita vrednost", preview(expected), preview(actual))
        }
    }

    private fun sameScalar(
        expected: JsonPrimitive,
        actual: JsonPrimitive,
    ): Boolean {
        val eBool = expected.booleanOrNull
        val aBool = actual.booleanOrNull
        if (eBool != null || aBool != null) return eBool == aBool
        val eNum = expected.content.toDoubleOrNull()
        val aNum = actual.content.toDoubleOrNull()
        // Double == poredi numericki (0.0 == -0.0); null i tekst su vec obradjeni iznad
        return if (eNum != null && aNum != null) eNum == aNum else expected.content == actual.content
    }

    private fun typeMismatch(
        path: JsonPath,
        expected: JsonElement,
        actual: JsonElement,
    ) = JsonDifference(path, "razlicit tip (${kind(expected)} i ${kind(actual)})", preview(expected), preview(actual))

    private fun kind(element: JsonElement): String =
        when (element) {
            is JsonNull -> "null"
            is JsonObject -> "objekat"
            is JsonArray -> "niz"
            is JsonPrimitive ->
                when {
                    element.isString -> "tekst"
                    element.booleanOrNull != null -> "boolean"
                    else -> "broj"
                }
        }

    private fun preview(element: JsonElement): String {
        val text = element.toString()
        return if (text.length > PREVIEW_LIMIT) text.take(PREVIEW_LIMIT) + "..." else text
    }
}
