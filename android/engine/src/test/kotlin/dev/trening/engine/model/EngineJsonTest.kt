package dev.trening.engine.model

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class EngineJsonTest {
    private val withExtra = """{"exercise":"zgib","repsPerSet":5,"nepoznato":1}"""

    @Test
    fun `strogi EngineJson odbija nepoznato polje`() {
        assertThrows(SerializationException::class.java) {
            EngineJson.decodeFromString(ToleratedVolume.serializer(), withExtra)
        }
    }

    @Test
    fun `blagi EngineStorageJson preskace nepoznato polje`() {
        val volume = EngineStorageJson.decodeFromString(ToleratedVolume.serializer(), withExtra)
        assertEquals(ToleratedVolume(ExerciseCode.ZGIB, repsPerSet = 5), volume)
    }

    @Test
    fun `oba pisu isti JSON`() {
        val volume = ToleratedVolume(ExerciseCode.ZGIB, repsPerSet = 5, totalPerSession = 20)
        val strict = EngineJson.encodeToString(ToleratedVolume.serializer(), volume)
        val lenient = EngineStorageJson.encodeToString(ToleratedVolume.serializer(), volume)
        assertEquals(strict, lenient)
        assertEquals(volume, EngineStorageJson.decodeFromString(ToleratedVolume.serializer(), strict))
    }

    @Test
    fun `blagi cita unije sa diskriminatorom kind i preskace nepoznato polje`() {
        val base = EngineJson.encodeToJsonElement(PhaseHistoryEntry.serializer(), sampleEntry()) as JsonObject
        val extended = JsonObject(base + ("novo" to JsonPrimitive("x")))
        assertThrows(SerializationException::class.java) {
            EngineJson.decodeFromJsonElement(PhaseHistoryEntry.serializer(), extended)
        }
        assertEquals(sampleEntry(), EngineStorageJson.decodeFromJsonElement(PhaseHistoryEntry.serializer(), extended))
    }

    private fun sampleEntry(): PhaseHistoryEntry =
        PhaseHistoryEntry.Elbow(phase = ElbowPhase.L1, effectiveFrom = "2026-11-02")
}
