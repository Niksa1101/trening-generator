package dev.trening.engine.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

/** Pomocni alati T004 testova (fixture-i iz T002); opsti harness za sve engine testove je T005. */
internal object ModelFixtureSupport {
    private val parser = Json

    /** Fajl iz `src/test/resources` (putanja bez vodeceg `/`). */
    fun resource(path: String): File {
        val url = checkNotNull(ModelFixtureSupport::class.java.classLoader.getResource(path)) { "Nema resursa $path" }
        return File(url.toURI())
    }

    fun load(path: String): JsonElement = parser.parseToJsonElement(resource(path).readText(Charsets.UTF_8))

    /** Fajlovi iz foldera resursa po prefiksu imena, sortirani. */
    fun files(
        dir: String,
        prefix: String,
    ): List<String> =
        resource(dir)
            .listFiles { f -> f.isFile && f.name.startsWith(prefix) && f.name.endsWith(".json") }
            .orEmpty()
            .map { "$dir/${it.name}" }
            .sorted()

    /** Uklanja `null` vrednosti iz objekata (null = izostavljeno, TECH 10.3). */
    fun stripNulls(e: JsonElement): JsonElement =
        when (e) {
            is JsonObject -> JsonObject(e.filterValues { it !is JsonNull }.mapValues { stripNulls(it.value) })
            is JsonArray -> JsonArray(e.map(::stripNulls))
            else -> e
        }

    /** Prvo mesto na kom se dva JSON stabla razlikuju (`null` = jednaka; null = izostavljeno, brojevi numericki). */
    fun firstDifference(
        expected: JsonElement,
        actual: JsonElement,
    ): String? = diff(stripNulls(expected), stripNulls(actual), "$")

    private fun diff(
        a: JsonElement,
        b: JsonElement,
        path: String,
    ): String? =
        when {
            a is JsonObject && b is JsonObject -> diffObjects(a, b, path)
            a is JsonArray && b is JsonArray -> diffArrays(a, b, path)
            a is JsonPrimitive && b is JsonPrimitive -> diffPrimitives(a, b, path)
            else -> "$path: razlicit tip ($a vs $b)"
        }

    private fun diffObjects(
        a: JsonObject,
        b: JsonObject,
        path: String,
    ): String? {
        (a.keys + b.keys).sorted().forEach { k ->
            val x = a[k]
            val y = b[k]
            when {
                x == null -> return "$path.$k: visak u modelu ($y)"
                y == null -> return "$path.$k: nedostaje u modelu (ocekivano $x)"
                else -> diff(x, y, "$path.$k")?.let { return it }
            }
        }
        return null
    }

    private fun diffArrays(
        a: JsonArray,
        b: JsonArray,
        path: String,
    ): String? {
        if (a.size != b.size) return "$path: duzina ${a.size} vs ${b.size}"
        a.indices.forEach { i -> diff(a[i], b[i], "$path[$i]")?.let { return it } }
        return null
    }

    private fun diffPrimitives(
        a: JsonPrimitive,
        b: JsonPrimitive,
        path: String,
    ): String? {
        val equal =
            if (!a.isString && !b.isString) {
                val x = a.content.toDoubleOrNull()
                val y = b.content.toDoubleOrNull()
                if (x != null && y != null) x == y else a.content == b.content
            } else {
                a.isString == b.isString && a.content == b.content
            }
        return if (equal) null else "$path: ${a.content} vs ${b.content}"
    }
}
