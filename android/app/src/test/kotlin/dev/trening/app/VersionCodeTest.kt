package dev.trening.app

import dev.trening.engine.ENGINE_VERSION
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

// JUnit 5 u :app modulu (de.mannodermaus.android-junit5)
class VersionCodeTest {
    @Test
    fun `versionCode prati app versionName iz gradle properties`() {
        val parts = BuildConfig.VERSION_NAME.split('.').map { it.toInt() }
        assertEquals(parts[0] * 10_000 + parts[1] * 100 + parts[2], BuildConfig.VERSION_CODE)
    }

    @Test
    fun `engine je dostupan iz app modula`() {
        assertEquals("2.0.0", ENGINE_VERSION)
    }
}
