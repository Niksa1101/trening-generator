package dev.trening.data.backup

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.ZoneId

class BackupFileNameTest {
    private val belgrade = ZoneId.of("Europe/Belgrade")
    private val moment = Instant.parse("2026-11-15T13:20:00Z")

    @Test
    fun `ime ima datum i vreme u datoj zoni`() {
        assertEquals("trening-backup-20261115-1420.tgbak", BackupFileName.generate(moment, belgrade, emptySet()))
        assertEquals(
            "trening-backup-20261115-1320.tgbak",
            BackupFileName.generate(moment, ZoneId.of("UTC"), emptySet()),
        )
        assertEquals(
            "trening-backup-20261115-2220.tgbak",
            BackupFileName.generate(moment, ZoneId.of("Asia/Tokyo"), emptySet()),
        )
    }

    @Test
    fun `zona pomera i datum a ne samo sate`() {
        val lateEvening = Instant.parse("2026-11-15T23:30:00Z")
        assertEquals("trening-backup-20261116-0030.tgbak", BackupFileName.generate(lateEvening, belgrade, emptySet()))
        assertEquals(
            "trening-backup-20261115-2330.tgbak",
            BackupFileName.generate(lateEvening, ZoneId.of("UTC"), emptySet()),
        )
    }

    @Test
    fun `kolizija dodaje -2 -3 i dalje`() {
        val base = "trening-backup-20261115-1420"
        assertEquals("$base-2.tgbak", BackupFileName.generate(moment, belgrade, setOf("$base.tgbak")))
        assertEquals("$base-3.tgbak", BackupFileName.generate(moment, belgrade, setOf("$base.tgbak", "$base-2.tgbak")))
        // Rupa u nizu: -2 je slobodno.
        assertEquals("$base-2.tgbak", BackupFileName.generate(moment, belgrade, setOf("$base.tgbak", "$base-3.tgbak")))
    }

    @Test
    fun `nepovezana imena ne uticu`() {
        val existing =
            setOf("trening-backup-20261115-1419.tgbak", "beleske.txt", "trening-backup-20261115-1420.tgbak.bak")
        assertEquals("trening-backup-20261115-1420.tgbak", BackupFileName.generate(moment, belgrade, existing))
    }

    @Test
    fun `poredjenje ne razlikuje velika i mala slova`() {
        val existing = setOf("TRENING-BACKUP-20261115-1420.TGBAK")
        assertEquals("trening-backup-20261115-1420-2.tgbak", BackupFileName.generate(moment, belgrade, existing))
    }

    @Test
    fun `zimsko vreme koje se ponavlja dobija sufiks`() {
        // 2026-10-25: u Beogradu 02:30 se desi dvaput (CEST pa CET).
        val first = Instant.parse("2026-10-25T00:30:00Z")
        val second = Instant.parse("2026-10-25T01:30:00Z")
        val a = BackupFileName.generate(first, belgrade, emptySet())
        val b = BackupFileName.generate(second, belgrade, setOf(a))
        assertEquals("trening-backup-20261025-0230.tgbak", a)
        assertEquals("trening-backup-20261025-0230-2.tgbak", b)
    }

    @Test
    fun `nikad ne vraca postojece ime`() {
        val existing = mutableSetOf<String>()
        repeat(25) {
            val name = BackupFileName.generate(moment, belgrade, existing)
            assertFalse(name in existing)
            existing += name
        }
        assertEquals(25, existing.size)
    }
}
