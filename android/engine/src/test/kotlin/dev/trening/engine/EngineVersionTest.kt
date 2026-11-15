package dev.trening.engine

import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EngineVersionTest {
    @Test
    fun `verzije su fiksirane`() {
        assertEquals("2.0.0", ENGINE_VERSION)
        assertEquals("1.1.0", LEGACY_RULES_VERSION)
    }

    @Test
    fun `pecat sadrzi obe verzije`() {
        assertEquals("engine=2.0.0 legacy=1.1.0", EngineVersion.stamp())
    }

    @Test
    fun `property test je ozicen kroz JUnit 5`() {
        runBlocking {
            checkAll(Arb.int()) { n -> assertEquals(n, n + 0) }
        }
    }
}
