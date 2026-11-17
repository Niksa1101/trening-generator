package dev.trening.data.db

import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.GeneratedPlan
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import java.io.File

/**
 * Parity izlazi legacy generatora (`GeneratedPlan`) iz `:engine` test resursa. `:data` testovi ih čitaju sa
 * diska (folder `engine/src/test/resources/parity` pored `data/`), jer test resursi `:engine` nisu zavisnost.
 */
object ParityPlans {
    private val folder: File by lazy {
        generateSequence(File(System.getProperty("user.dir") ?: ".").absoluteFile) { it.parentFile }
            .map { File(it, "engine/src/test/resources/parity") }
            .firstOrNull(File::isDirectory)
            ?: error("Nema engine/src/test/resources/parity iznad ${System.getProperty("user.dir")}")
    }

    /** `GeneratedPlan` iz polja `output` fixture-a [name] (bez `.json`), npr. `cycle-beast-normal-default-small`. */
    fun load(name: String): GeneratedPlan {
        val root = Json.parseToJsonElement(File(folder, "$name.json").readText(Charsets.UTF_8)).jsonObject
        return EngineJson.decodeFromJsonElement(GeneratedPlan.serializer(), root.getValue("output"))
    }
}
