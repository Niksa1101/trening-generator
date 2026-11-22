package dev.trening.data.restore

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException

/** Pad procesa u sred zamene (TECH 7.6.6, D127): tvrdi se da je posle svakog pada ceo skup ili stari ili novi. */
class RestoreSwapTest {
    /** Pad procesa: nije `IOException`, pa [RestoreSwap] ne pokušava vraćanje (kao ubijen proces). */
    private class SimulatedCrash : RuntimeException()

    private class Layout(
        dir: File,
    ) {
        val databases = File(dir, "databases").also { it.mkdirs() }
        val keys = File(dir, "keys").also { it.mkdirs() }
        val files = RestoreFiles(File(databases, "trening.db"), File(keys, "db_key.bin"))
        val live get() = files.database
        val key get() = files.keyFile

        /** Stanje pre restore-a: stara baza + stari ključ. */
        fun oldWorld() {
            files.database.writeText("stara baza")
            files.keyFile.writeText("stari kljuc")
            files.escrow.writeText("stari escrow")
            files.password.writeText("stara lozinka")
        }

        /** Korak 1 i priprema: privremena nova baza i `db_key.bin.new`. */
        fun prepared() {
            files.temp.writeText("nova baza")
            files.pendingKey.writeText("novi kljuc")
            files.pendingEscrow.writeText("novi escrow")
            files.pendingPassword.writeText("nova lozinka")
        }

        fun state(): Pair<String?, String?> =
            live.takeIf { it.isFile }?.readText() to key.takeIf { it.isFile }?.readText()

        fun assertOld() {
            assertEquals("stara baza" to "stari kljuc", state())
            assertEquals("stari escrow", files.escrow.readText())
            assertEquals("stara lozinka", files.password.readText())
            assertNoLeftovers()
        }

        fun assertNew() {
            assertEquals("nova baza" to "novi kljuc", state())
            assertEquals("novi escrow", files.escrow.readText())
            assertEquals("nova lozinka", files.password.readText())
            assertNoLeftovers()
        }

        fun assertNoLeftovers() {
            assertFalse(files.temp.exists(), "privremena baza")
            assertFalse(files.preRestore.exists(), ".pre-restore")
            assertFalse(files.pendingKey.exists(), "db_key.bin.new")
            assertFalse(files.pendingEscrow.exists(), "db_key_escrow.bin.new")
            assertFalse(files.pendingPassword.exists(), "backup_pw.bin.new")
        }
    }

    private fun crashingAt(
        layout: Layout,
        step: SwapStep,
    ): RestoreSwap = RestoreSwap(layout.files) { if (it == step) throw SimulatedCrash() }

    /** Novi proces posle pada: nova instanca bez hook-a. */
    private fun restart(layout: Layout): RestoreSwap = RestoreSwap(layout.files)

    @Test
    fun `zamena bez pada daje novu bazu i novi kljuc bez otpada`(
        @TempDir dir: File,
    ) {
        val layout =
            Layout(dir).apply {
                oldWorld()
                prepared()
            }
        RestoreSwap(layout.files).swap()
        layout.assertNew()
        assertEquals(SettleResult.CLEAN, restart(layout).settle())
        layout.assertNew()
    }

    @Test
    fun `pad posle koraka 1 (kljuc umotan, baza nije dirnuta) vraca staro`(
        @TempDir dir: File,
    ) {
        val layout =
            Layout(dir).apply {
                oldWorld()
                prepared()
            }
        // Proces je ubijen pre swap(): stanje je samo `.new` i privremena baza.
        assertEquals(SettleResult.CLEAN, restart(layout).settle())
        layout.assertOld()
    }

    @Test
    fun `pad posle koraka 2a (stara baza preimenovana) vraca staro bez kljuca`(
        @TempDir dir: File,
    ) {
        val layout =
            Layout(dir).apply {
                oldWorld()
                prepared()
            }
        assertThrows(SimulatedCrash::class.java) { crashingAt(layout, SwapStep.OLD_MOVED).swap() }
        assertFalse(layout.live.exists(), "u ovom trenutku nema žive baze")
        assertTrue(layout.files.preRestore.isFile)

        assertEquals(SettleResult.CLEAN, restart(layout).settle())
        layout.assertOld()
    }

    @Test
    fun `pad posle koraka 2b (nova baza na mestu) probni kljuc uspeva - daje novo`(
        @TempDir dir: File,
    ) {
        val layout =
            Layout(dir).apply {
                oldWorld()
                prepared()
            }
        assertThrows(SimulatedCrash::class.java) { crashingAt(layout, SwapStep.NEW_MOVED).swap() }
        assertEquals("nova baza", layout.live.readText())
        assertEquals("stari kljuc", layout.key.readText())

        val next = restart(layout)
        assertEquals(SettleResult.NEEDS_KEY_PROBE, next.settle())
        // Ništa se ne briše dok proba ne odluči.
        assertTrue(layout.files.preRestore.isFile)
        assertTrue(layout.files.pendingKey.isFile)

        next.confirmNew()
        layout.assertNew()
        assertEquals(SettleResult.CLEAN, restart(layout).settle())
        layout.assertNew()
    }

    @Test
    fun `pad posle koraka 2b - nova baza se ne otvara, vraca se pre-restore`(
        @TempDir dir: File,
    ) {
        val layout =
            Layout(dir).apply {
                oldWorld()
                prepared()
            }
        assertThrows(SimulatedCrash::class.java) { crashingAt(layout, SwapStep.NEW_MOVED).swap() }

        val next = restart(layout)
        assertEquals(SettleResult.NEEDS_KEY_PROBE, next.settle())
        next.rollback()
        layout.assertOld()
        assertEquals(SettleResult.CLEAN, restart(layout).settle())
        layout.assertOld()
    }

    @Test
    fun `pad posle koraka 3 (kljuc preimenovan) ostavlja novo i brise pre-restore`(
        @TempDir dir: File,
    ) {
        val layout =
            Layout(dir).apply {
                oldWorld()
                prepared()
            }
        assertThrows(SimulatedCrash::class.java) { crashingAt(layout, SwapStep.KEY_PROMOTED).swap() }
        assertEquals("nova baza" to "novi kljuc", layout.state())
        assertTrue(layout.files.preRestore.isFile)

        assertEquals(SettleResult.CLEAN, restart(layout).settle())
        layout.assertNew()
    }

    @Test
    fun `pad posle promocije tajni zadrzava novu bazu i sve nove tajne`(
        @TempDir dir: File,
    ) {
        val layout =
            Layout(dir).apply {
                oldWorld()
                prepared()
            }
        assertThrows(SimulatedCrash::class.java) { crashingAt(layout, SwapStep.SECRETS_PROMOTED).swap() }

        assertTrue(layout.files.preRestore.isFile)
        assertEquals(SettleResult.CLEAN, restart(layout).settle())
        layout.assertNew()
    }

    @Test
    fun `tajne bez novog kljuca se unapredjuju i bez stare baze`(
        @TempDir dir: File,
    ) {
        val layout =
            Layout(dir).apply {
                oldWorld()
                prepared()
            }
        layout.files.database.writeText("nova baza")
        layout.files.keyFile.writeText("novi kljuc")
        assertTrue(layout.files.pendingKey.delete())

        assertEquals(SettleResult.CLEAN, restart(layout).settle())
        layout.assertNew()
    }

    @Test
    fun `I-O greska pre preimenovanja kljuca vraca staro stanje i baca izuzetak`(
        @TempDir dir: File,
    ) {
        for (step in listOf(SwapStep.OLD_MOVED, SwapStep.NEW_MOVED)) {
            val layout =
                Layout(File(dir, step.name)).apply {
                    oldWorld()
                    prepared()
                }
            val swap = RestoreSwap(layout.files) { if (it == step) throw IOException("disk") }
            assertThrows(IOException::class.java) { swap.swap() }
            layout.assertOld()
        }
    }

    @Test
    fun `swap bez privremene baze ili kljuca ne dira nista`(
        @TempDir dir: File,
    ) {
        val layout = Layout(dir).apply { oldWorld() }
        assertThrows(IOException::class.java) { RestoreSwap(layout.files).swap() }
        layout.assertOld()
        layout.files.temp.writeText("nova baza")
        assertThrows(IOException::class.java) { RestoreSwap(layout.files).swap() }
        assertEquals("stara baza" to "stari kljuc", layout.state())
    }

    @Test
    fun `ostaci pripreme bez kljuca se brisu pri startu`(
        @TempDir dir: File,
    ) {
        val layout = Layout(dir).apply { oldWorld() }
        layout.files.temp.writeText("nova baza")
        File(layout.files.temp.path + "-journal").writeText("j")
        File(layout.files.temp.path + ".pre-v1").writeText("kopija")
        File(layout.files.pendingKey.path + ".tmp").writeText("t")
        File(layout.files.keyFile.path + ".tmp").writeText("t")

        assertEquals(SettleResult.CLEAN, restart(layout).settle())
        layout.assertOld()
        assertEquals(listOf("trening.db"), layout.databases.list()?.toList())
        assertEquals(setOf("db_key.bin", "db_key_escrow.bin", "backup_pw.bin"), layout.keys.list()?.toSet())
    }

    @Test
    fun `dok proces sam radi restore, settle ne dira njegove fajlove`(
        @TempDir dir: File,
    ) {
        val layout =
            Layout(dir).apply {
                oldWorld()
                prepared()
            }
        val swap = RestoreSwap(layout.files)
        swap.markActive(true)
        assertEquals(SettleResult.CLEAN, swap.settle())
        assertTrue(layout.files.temp.isFile)
        assertTrue(layout.files.pendingKey.isFile)
        swap.markActive(false)
        assertEquals(SettleResult.CLEAN, swap.settle())
        assertFalse(layout.files.temp.exists())
    }

    @Test
    fun `discardPrepared brise privremenu bazu i novi kljuc`(
        @TempDir dir: File,
    ) {
        val layout =
            Layout(dir).apply {
                oldWorld()
                prepared()
            }
        val liveKeyWrite = File(layout.files.keyFile.path + ".tmp").apply { writeText("upis živog ključa") }
        RestoreSwap(layout.files).discardPrepared()
        layout.assertOld()
        assertTrue(liveKeyWrite.isFile)
    }

    @Test
    fun `prateci fajlovi stare baze se preimenuju zajedno sa njom`(
        @TempDir dir: File,
    ) {
        val layout =
            Layout(dir).apply {
                oldWorld()
                prepared()
            }
        File(layout.live.path + "-journal").writeText("journal stare")
        assertThrows(SimulatedCrash::class.java) { crashingAt(layout, SwapStep.NEW_MOVED).swap() }
        assertFalse(File(layout.live.path + "-journal").exists())
        assertEquals("journal stare", File(layout.files.preRestore.path + "-journal").readText())

        val next = restart(layout)
        next.settle()
        next.rollback()
        assertEquals("journal stare", File(layout.live.path + "-journal").readText())
        assertEquals("stara baza", layout.live.readText())
    }

    @Test
    fun `ostatak pre-restore uspele zamene bez novog kljuca se brise, a bez zive baze vraca`(
        @TempDir dir: File,
    ) {
        val withLive = Layout(File(dir, "a")).apply { oldWorld() }
        withLive.files.preRestore.writeText("zaostala")
        assertEquals(SettleResult.CLEAN, restart(withLive).settle())
        withLive.assertOld()

        val withoutLive = Layout(File(dir, "b"))
        withoutLive.oldWorld()
        assertTrue(withoutLive.files.database.renameTo(withoutLive.files.preRestore))
        assertEquals(SettleResult.CLEAN, restart(withoutLive).settle())
        withoutLive.assertOld()
    }
}
