package dev.trening.engine.testing

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.io.File

/** Ucitavanje fixture-a iz `src/test/resources` (samo za testove; main kod nema I/O). */
object Fixtures {
    /** Tekst resursa, putanja je relativna u odnosu na koren resursa, npr. `parity/canonical.json`. */
    fun text(path: String): String {
        val stream =
            checkNotNull(Fixtures::class.java.classLoader.getResourceAsStream(path)) { "Nema test resursa: $path" }
        return stream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    fun json(path: String): JsonElement = Json.parseToJsonElement(text(path))

    fun jsonObject(path: String): JsonObject = json(path) as? JsonObject ?: error("$path nije JSON objekat")

    /** Resurs ako postoji, inace `null` (npr. opcioni `parity-exceptions.json`). */
    fun textOrNull(path: String): String? =
        Fixtures::class.java.classLoader
            .getResourceAsStream(path)
            ?.use { it.readBytes().toString(Charsets.UTF_8) }

    /**
     * Putanje fajlova u folderu resursa ([dir], npr. `parity`) cije ime pocinje sa [prefix] i zavrsava se sa `.json`,
     * sortirane po imenu (stabilan redosled testova).
     */
    fun list(
        dir: String,
        prefix: String = "",
    ): List<String> {
        val url = checkNotNull(Fixtures::class.java.classLoader.getResource(dir)) { "Nema test foldera: $dir" }
        val folder = File(url.toURI())
        val names = folder.list().orEmpty().filter { it.startsWith(prefix) && it.endsWith(".json") }
        return names.sorted().map { "$dir/$it" }
    }
}
