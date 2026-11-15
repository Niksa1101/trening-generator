package dev.trening.designsystem.theme

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** Licence fontova (OFL) i ikona (MIT) moraju biti u `assets/licenses`, uz izvor (T007, TECH 9.3). */
class TgLicensesTest {
    private val dir = File("src/main/assets/licenses")

    private fun text(name: String): String {
        val f = File(dir, name)
        assertTrue(f.isFile, "nedostaje ${f.path}")
        return f.readText()
    }

    @Test
    fun `svaka porodica fontova ima OFL licencu`() {
        listOf("SourceSans3-OFL.txt", "IBMPlexSans-OFL.txt", "GeistMono-OFL.txt").forEach {
            val t = text(it)
            assertTrue(t.contains("SIL Open Font License", ignoreCase = true), "$it nije OFL")
            assertTrue(t.contains("Copyright"), "$it nema copyright")
        }
    }

    @Test
    fun `Phosphor ima MIT licencu`() {
        val t = text("Phosphor-MIT.txt")
        assertTrue(t.startsWith("MIT License"))
        assertTrue(t.contains("Phosphor"))
    }

    @Test
    fun `SOURCES navodi izvor svake porodice`() {
        val t = text("SOURCES.txt")
        listOf("Source Sans 3", "IBM Plex Sans", "Geist Mono", "Phosphor Icons").forEach {
            assertTrue(t.contains(it), "SOURCES.txt ne navodi $it")
        }
        assertTrue(t.contains("https://raw.githubusercontent.com/"))
    }
}
