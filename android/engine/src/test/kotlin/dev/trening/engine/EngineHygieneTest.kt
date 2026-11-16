package dev.trening.engine

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Cistoca `:engine` (CLAUDE.md, TECH 4.1, 4.3): bez `kotlin.math.round` (half-even), sata, slucajnosti,
 * podrazumevanog locale-a ili zone, I/O-a i Android-a. Skenira izvorni kod modula; `git grep` daje isto.
 */
class EngineHygieneTest {
    private val forbidden =
        mapOf(
            "kotlin.math.round" to Regex("""kotlin\.math\.round\b|import\s+kotlin\.math\.\*|(?<![\w.])round\s*\("""),
            "sat" to
                Regex("""currentTimeMillis|nanoTime|\bClock\b|LocalDate(Time)?\.now|Instant\.now|ZonedDateTime\.now"""),
            "slucajnost" to Regex("""\bRandom\b|randomUUID|Math\.random|shuffled\s*\("""),
            "locale ili zona" to
                Regex(
                    """Locale\.getDefault|ZoneId\.systemDefault|TimeZone\.getDefault|\.lowercase\(\)|\.uppercase\(\)""",
                ),
            "I/O" to Regex("""java\.io|java\.nio|System\.(out|err|getenv|getProperty)|\bprintln\s*\(|\bFile\s*\("""),
            "Android" to Regex("""^\s*import\s+(android|androidx)\.""", RegexOption.MULTILINE),
            "!!" to Regex("""!!"""),
            // Redosled iteracije HashMap/HashSet nije deo ugovora; engine koristi LinkedHashMap ili sortirane kolekcije.
            "HashMap ili HashSet" to Regex("""(?<![A-Za-z])(HashMap|hashMapOf|HashSet|hashSetOf)\b"""),
        )

    private val blockComment = Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL)
    private val lineComment = Regex("""//[^\n]*""")

    /** Uklanja komentare, ali ostavlja prelome redova (da sadržaj redova ostane prepoznatljiv). */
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
    fun `main izvori engine-a ne koriste zabranjene API-je`() {
        val sources = mainSources()
        assertTrue(sources.size > 10, "Nema izvora u ${File("src/main/kotlin").absolutePath}")
        val offenders =
            sources.flatMap { f ->
                // Komentari mogu da pominju zabranjene API-je (npr. "kotlin.math.round je zabranjen").
                val code = stripComments(f.readText()).lines()
                forbidden.flatMap { (what, re) ->
                    code.filter { re.containsMatchIn(it) }.map { "${f.name}: $what: ${it.trim()}" }
                }
            }
        assertTrue(offenders.isEmpty(), offenders.joinToString("\n"))
    }

    @Test
    fun `komentari se uklanjaju a kod ostaje`() {
        val text = "val a = 1 // HashMap\n/* kotlin.math.round\n * HashSet */ val b = HashMap<Int, Int>()\n* 2"
        val stripped = stripComments(text)
        assertTrue("HashSet" !in stripped && "kotlin.math" !in stripped, stripped)
        assertTrue(forbidden.getValue("HashMap ili HashSet").containsMatchIn(stripped.lines()[2]), stripped)
        // Red koji počinje sa `*` više se ne preskače (npr. množenje na novom redu).
        assertTrue("* 2" in stripped.lines().last())
    }

    @Test
    fun `zabrana HashMap ne hvata LinkedHashMap`() {
        val re = forbidden.getValue("HashMap ili HashSet")
        assertTrue(re.containsMatchIn("val m = HashMap<String, Int>()"))
        assertTrue(re.containsMatchIn("val s = hashSetOf(1)"))
        assertTrue(!re.containsMatchIn("val m = LinkedHashMap<String, Int>()"))
        assertTrue(!re.containsMatchIn("val s = LinkedHashSet<Int>()"))
    }
}
