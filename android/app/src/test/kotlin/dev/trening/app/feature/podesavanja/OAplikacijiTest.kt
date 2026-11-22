package dev.trening.app.feature.podesavanja

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import dev.trening.app.testing.UI_WAIT_MS
import dev.trening.engine.ENGINE_VERSION
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** O aplikaciji (T056): verzije i svaka licenca (fontovi OFL, Phosphor, Bouncy Castle, SQLCipher). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OAplikacijiTest {
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()
    private lateinit var fixture: PodesavanjaFixture

    @Before
    fun prepare() {
        fixture = PodesavanjaFixture(folder.newFolder())
        compose.showAtFontScale2 {
            OAplikacijiScreen(fixture.dependencies(), title = "O aplikaciji")
        }
    }

    @After
    fun cleanUp() {
        fixture.close()
    }

    @Test
    fun prikazujeVerzijuAplikacijeIEngine() {
        compose.onNodeWithTag(VERSION_APP_TAG).assertIsDisplayed()
        compose.onNode(hasTestTag(VERSION_APP_TAG) and hasText("Aplikacija: ", substring = true)).assertExists()
        compose
            .onNode(hasTestTag(VERSION_ENGINE_TAG) and hasText("engine): $ENGINE_VERSION", substring = true))
            .assertExists()
    }

    @Test
    fun svakaLicencaIzTiketaJeNaEkranuISvakiFajlPostoji() {
        val ids = licenseEntries.map { it.id }
        assertEquals(listOf("fonts", "phosphor", "bouncycastle", "sqlcipher", "apache"), ids)
        val assets = fixture.context.assets
        for (entry in licenseEntries) {
            compose.onNodeWithTag(licenseTag(entry.id)).performScrollTo().assertIsDisplayed()
            for (file in entry.assetFiles) {
                val text = assets.open("licenses/$file").bufferedReader().use { it.readText() }
                assertTrue("$file je prazan", text.isNotBlank())
            }
        }
    }

    @Test
    fun otvaranjeLicenceDajeTekstSaTalkBackStanjem() {
        val expectations =
            mapOf(
                "fonts" to "SIL Open Font License",
                "phosphor" to "MIT License",
                "bouncycastle" to "Legion of the Bouncy Castle",
                "sqlcipher" to "ZETETIC LLC",
            )
        for ((id, marker) in expectations) {
            val card = compose.onNodeWithTag(licenseTag(id)).performScrollTo()
            card.assertIsDisplayed()
            compose
                .onNode(
                    hasAnyAncestor(hasTestTag(licenseTag(id))) and
                        SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription),
                ).assert(
                    SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Tekst licence je sakriven"),
                ).assertHeightIsAtLeast(56.dp)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                .performClick()
            compose.waitUntil(UI_WAIT_MS) {
                compose
                    .onAllNodes(hasAnyAncestor(hasTestTag(licenseTextTag(id))) and hasText(marker, substring = true))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
        }
    }

    @Test
    fun nemaVodoravnogSkrolovanjaNaFontScale2() {
        compose.assertNoHorizontalScroll()
    }
}
