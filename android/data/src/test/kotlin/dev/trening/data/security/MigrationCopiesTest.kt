package dev.trening.data.security

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class MigrationCopiesTest {
    @Test
    fun `brise samo kopije pre migracije pored baze`(
        @TempDir dir: File,
    ) {
        val database = File(dir, "trening.db").also { it.writeText("zivo") }
        val copy = File(dir, "trening.db.pre-v1").also { it.writeText("kopija") }
        val other = File(dir, "trening.db.pre-vx").also { it.writeText("drugo") }
        val unrelated = File(dir, "drugo.db.pre-v1").also { it.writeText("drugo") }

        assertEquals(1, MigrationCopies.deleteAll(database))

        assertFalse(copy.exists())
        assertTrue(database.exists())
        assertTrue(other.exists())
        assertTrue(unrelated.exists())
        assertEquals(0, MigrationCopies.deleteAll(database))
    }

    @Test
    fun `bez kopija nema posla`(
        @TempDir dir: File,
    ) {
        assertEquals(0, MigrationCopies.deleteAll(File(dir, "trening.db")))
    }
}
