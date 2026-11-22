package dev.trening.app.feature.podesavanja

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import dev.trening.app.lock.LockState
import dev.trening.app.testing.UI_WAIT_MS
import dev.trening.data.prefs.LockTimeout
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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

/** Bezbednost (T056, D104): vreme do zaključavanja se čuva, a "Zaključaj" zaključava odmah. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BezbednostTest {
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()
    private lateinit var fixture: PodesavanjaFixture

    @Before
    fun prepare() {
        fixture = PodesavanjaFixture(folder.newFolder())
        compose.showAtFontScale2 {
            BezbednostScreen(fixture.dependencies(), title = "Bezbednost")
        }
        compose.waitUntil(UI_WAIT_MS) {
            compose
                .onAllNodes(
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected),
                ).fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    @After
    fun cleanUp() {
        fixture.close()
    }

    private fun savedTimeout(): LockTimeout = runBlocking { fixture.preferences.lockTimeout.first() }

    @Test
    fun cetiriOpcijeSaPodrazumevanih5Minuta() {
        assertEquals(listOf(0, 1, 5, 15), LockTimeout.entries.map { it.minutes })
        for (option in LockTimeout.entries) {
            val node = compose.onNodeWithTag(lockTimeoutTag(option)).performScrollTo()
            node.assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            node.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            if (option == LockTimeout.DEFAULT) node.assertIsSelected() else node.assertIsNotSelected()
        }
        compose.onNodeWithText("Odmah (pri svakom povratku)").assertExists()
        compose.onNodeWithText("15 minuta").assertExists()
        compose.assertNoHorizontalScroll()
    }

    @Test
    fun izborSeCuvaIOstajeIzabran() {
        for (option in listOf(LockTimeout.FIFTEEN_MINUTES, LockTimeout.IMMEDIATELY, LockTimeout.ONE_MINUTE)) {
            compose.onNodeWithTag(lockTimeoutTag(option)).performScrollTo().performClick()
            compose.awaitPreference { fixture.preferences.lockTimeout.first() == option }
            compose.waitUntil(UI_WAIT_MS) {
                runCatching { compose.onNodeWithTag(lockTimeoutTag(option)).assertIsSelected() }.isSuccess
            }
        }
        assertEquals(LockTimeout.ONE_MINUTE, savedTimeout())
    }

    @Test
    fun zakljucajOdmahZakljucavaSesiju() {
        assertTrue(fixture.lock.manager.state.value is LockState.Unlocked)
        compose
            .onNodeWithTag(LOCK_NOW_TAG)
            .performScrollTo()
            .assertHeightIsAtLeast(56.dp)
            .performClick()
        compose.waitForIdle()
        assertTrue(fixture.lock.manager.state.value is LockState.Locked)
    }
}
