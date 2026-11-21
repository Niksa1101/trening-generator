package dev.trening.engine

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * PRD F13.3: Hashimoto je samo kontekst, nikad faktor opterećenja. Nijedan ulaz, pravilo ni račun engine-a ne sme
 * da ga pominje; jedino mesto je kod stanja štitaste žlezde u `model/DbCodes.kt` (kod za bazu, bez ikakvog računa).
 */
class HashimotoNotAnInputTest {
    private val health = Regex("hashimoto|thyroid|stitast", RegexOption.IGNORE_CASE)
    private val blockComment = Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL)
    private val lineComment = Regex("""//[^\n]*""")

    @Test
    fun `engine ne koristi Hashimoto ni stanje stitaste zlezde nigde osim u sifarniku`() {
        val sources =
            File("src/main/kotlin")
                .walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .toList()
        assertTrue(sources.size > 10)
        val offenders =
            sources
                .filter { it.name != "DbCodes.kt" }
                .filter { health.containsMatchIn(it.readText().replace(blockComment, "").replace(lineComment, "")) }
                .map { it.name }
        assertTrue(offenders.isEmpty(), "Zdravstveni kontekst ušao u engine: $offenders")
    }
}
