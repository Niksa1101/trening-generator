package dev.trening.app.feature.danas

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.checkin.CheckIn
import dev.trening.app.testing.UI_WAIT_MS
import dev.trening.app.time.FakeAppClock
import dev.trening.data.db.TreningDatabase
import dev.trening.data.repo.BackupFacts
import dev.trening.designsystem.theme.TgTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** Kartica provere spremnosti na "Danas" (T071): ocena rečju i ulaz u pregled i izmenu pre početka treninga. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DanasReadinessCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var database: TreningDatabase
    private lateinit var fixture: DanasFixture
    private var opened: DanasDestination? = null

    @Before
    fun setUp() {
        database = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
        fixture = DanasFixture(database)
    }

    @After
    fun tearDown() {
        compose.activityRule.scenario.close()
        database.close()
    }

    private fun show() {
        val app = AppContainer(ApplicationProvider.getApplicationContext(), clock = FakeAppClock())
        val backup = BackupFacts(lastSuccess = LocalDate.of(2026, 11, 14), lastAttemptFailed = false)
        val dependencies = DanasDependencies(app, SessionContainer(database)) { backup }
        compose.setContent {
            TgTheme {
                DanasScreen(dependencies = dependencies, title = "Danas", onOpen = { opened = it })
            }
        }
        compose.waitUntil(UI_WAIT_MS) {
            compose.onAllNodes(hasTestTag(DANAS_ACTION_TAG)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `posle provere kartica pokazuje ocenu rečju i otvara pregled`() {
        runBlocking {
            fixture.world()
            fixture.checkIn()
        }
        show()
        compose.onNodeWithTag(DANAS_READINESS_TAG).assertIsDisplayed()
        compose.onNode(hasText("Zeleno: trening po planu")).assertIsDisplayed()
        compose.onNodeWithTag(DANAS_READINESS_REVIEW_TAG).performClick()
        assertEquals(DanasDestination.Route(CheckIn), opened)
    }

    @Test
    fun `bez provere nema kartice, a glavna akcija ostaje provera spremnosti`() {
        runBlocking { fixture.world() }
        show()
        assertTrue(compose.onAllNodes(hasTestTag(DANAS_READINESS_TAG)).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithTag(DANAS_ACTION_TAG).performClick()
        assertEquals(DanasDestination.Route(CheckIn), opened)
    }
}
