package dev.trening.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Zaštita od nove SQLCipher konekcije (D128, TECH 6.3): `DatabaseOpener` briše ključ odmah posle otvaranja,
 * pa baza sme da ima samo jednu konekciju koja se nikad ne zatvara i ponovo otvara. Skenira main izvore `:data`
 * (po uzoru na `EngineHygieneTest`).
 */
class DataHygieneTest {
    private val forbidden =
        mapOf(
            "auto-close (ponovo otvara bazu bez ključa)" to Regex("""setAutoCloseTimeout"""),
            "WAL (konekcije za čitanje traže ključ)" to
                Regex(
                    """WRITE_AHEAD_LOGGING|enableWriteAheadLogging|journal_mode\s*=\s*WAL""",
                    RegexOption.IGNORE_CASE,
                ),
            // Room AUTOMATIC bira WAL na većini uređaja.
            "journal AUTOMATIC (može biti WAL)" to Regex("""JournalMode\.AUTOMATIC"""),
            "destruktivna migracija (briše korisničke podatke)" to Regex("""fallbackToDestructiveMigration"""),
        )

    private val blockComment = Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL)
    private val lineComment = Regex("""//[^\n]*""")

    /** Uklanja komentare (KDoc objašnjava zabrane), ali ostavlja prelome redova. */
    private fun stripComments(text: String): String =
        text
            .replace(blockComment) { match -> "\n".repeat(match.value.count { it == '\n' }) }
            .replace(lineComment, "")

    private fun mainSources(): List<File> =
        File("src/main/kotlin")
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()

    @Test
    fun `main izvori data modula čuvaju jednu konekciju i podatke pri migraciji`() {
        val sources = mainSources()
        assertTrue(sources.size > 10, "Nema izvora u ${File("src/main/kotlin").absolutePath}")
        val offenders =
            sources.flatMap { f ->
                val code = stripComments(f.readText()).lines()
                forbidden.flatMap { (what, re) ->
                    code.filter { re.containsMatchIn(it) }.map { "${f.name}: $what: ${it.trim()}" }
                }
            }
        assertTrue(offenders.isEmpty(), offenders.joinToString("\n"))
    }

    @Test
    fun `database opener postavlja journal TRUNCATE`() {
        val opener = stripComments(mainSources().single { it.name == "DatabaseOpener.kt" }.readText())
        assertTrue(Regex("""setJournalMode\(\s*RoomDatabase\.JournalMode\.TRUNCATE\s*\)""").containsMatchIn(opener))
    }

    @Test
    fun `komentari se uklanjaju a kod ostaje`() {
        val text = "// setAutoCloseTimeout\n/* WRITE_AHEAD_LOGGING */ val a = 1\nb.enableWriteAheadLogging()"
        val stripped = stripComments(text)
        val hits = forbidden.values.count { re -> stripped.lines().any { re.containsMatchIn(it) } }
        assertEquals(1, hits, stripped)
        assertTrue(forbidden.values.any { it.containsMatchIn("builder.setAutoCloseTimeout(1, SECONDS)") })
        assertTrue(forbidden.values.any { it.containsMatchIn(".setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)") })
        assertTrue(forbidden.values.any { it.containsMatchIn(".setJournalMode(JournalMode.AUTOMATIC)") })
    }
}
