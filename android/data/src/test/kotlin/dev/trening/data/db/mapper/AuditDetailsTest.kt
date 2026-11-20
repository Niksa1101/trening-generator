package dev.trening.data.db.mapper

import dev.trening.data.db.constraint.ProfileConstraints
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AuditDetailsTest {
    @Test
    fun `detalji su samo id-jevi i kodovi, ključevi po abecedi`() {
        val details =
            AuditDetails.of {
                id("plan_version_id", 12)
                ids("session_ids", listOf(4, 5))
                code("guard", "stale")
            }
        assertEquals("""{"guard":"stale","plan_version_id":12,"session_ids":[4,5]}""", details.json)
        assertEquals("{}", AuditDetails.EMPTY.json)
        assertEquals("{}", AuditDetails.of { }.json)
    }

    @Test
    fun `brojčane vrednosti i slobodan tekst se odbijaju`() {
        // Čist broj (ocena bola, masa, ponavljanja) ne prolazi kao kod.
        assertThrows(IllegalArgumentException::class.java) { AuditDetails.of { code("pain", "7") } }
        assertThrows(IllegalArgumentException::class.java) { AuditDetails.of { code("note", "Bolelo me je levo") } }
        assertThrows(IllegalArgumentException::class.java) { AuditDetails.of { code("guard", "Stale") } }
        assertThrows(IllegalArgumentException::class.java) { AuditDetails.of { code("guard", "a".repeat(65)) } }
    }

    @Test
    fun `ključevi su ograničeni i id ključ se mora završiti sa _id`() {
        assertThrows(IllegalArgumentException::class.java) { AuditDetails.of { id("pain_level", 7) } }
        assertThrows(IllegalArgumentException::class.java) { AuditDetails.of { ids("sessions", listOf(1)) } }
        assertThrows(IllegalArgumentException::class.java) { AuditDetails.of { code("cycle_id", "abc") } }
        assertThrows(IllegalArgumentException::class.java) { AuditDetails.of { code("Guard", "stale") } }
        assertThrows(IllegalArgumentException::class.java) { AuditDetails.of { code("guard x", "stale") } }
        assertThrows(IllegalArgumentException::class.java) {
            AuditDetails.of {
                code("guard", "stale")
                code("guard", "other")
            }
        }
    }

    @Test
    fun `predugačak detalj se odbija pre baze`() {
        val ids = (1L..ProfileConstraints.MAX_AUDIT_DETAILS.toLong()).toList()
        assertThrows(IllegalArgumentException::class.java) { AuditDetails.of { ids("session_ids", ids) } }
        assertTrue(
            AuditDetails.of { ids("session_ids", ids.take(100)) }.json.length < ProfileConstraints.MAX_AUDIT_DETAILS,
        )
    }
}
