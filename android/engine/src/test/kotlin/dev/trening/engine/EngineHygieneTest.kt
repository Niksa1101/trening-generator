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
        )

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
                val code =
                    f.readLines().filterNot {
                        it.trimStart().startsWith("//") || it.trimStart().startsWith("*") ||
                            it.trimStart().startsWith("/*")
                    }
                forbidden.flatMap { (what, re) ->
                    code.filter { re.containsMatchIn(it) }.map { "${f.name}: $what: ${it.trim()}" }
                }
            }
        assertTrue(offenders.isEmpty(), offenders.joinToString("\n"))
    }
}
