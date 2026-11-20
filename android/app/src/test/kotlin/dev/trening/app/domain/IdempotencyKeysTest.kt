package dev.trening.app.domain

import androidx.lifecycle.SavedStateHandle
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import java.util.UUID

class IdempotencyKeysTest {
    @Test
    fun actionKeySurvivesSavedStateRecreation() {
        val original = SavedStateHandle()
        val initial = IdempotencyKeys(original)
        val key = initial.forAction("activate")
        assertEquals(4, UUID.fromString(key).version())
        assertEquals(key, initial.forAction("activate"))

        val recreated = IdempotencyKeys(SavedStateHandle(original.keys().associateWith { original.get<String>(it) }))
        assertEquals(key, recreated.forAction("activate"))
        assertNotEquals(key, recreated.forAction("discard"))

        recreated.clear("activate")
        assertNotEquals(key, recreated.forAction("activate"))
    }
}
