package dev.trening.app.feature.danas

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.lakat.PrijaviProblem
import dev.trening.app.time.FakeAppClock
import dev.trening.data.db.TreningDatabase
import dev.trening.data.repo.BackupFacts
import dev.trening.designsystem.theme.TgTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** T079: "Prijavi problem" je jedan tap od "Danas", uz bilo koju glavnu akciju. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DanasReportEntryTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var database: TreningDatabase
    private var opened: DanasDestination? = null

    @Before
    fun setUp() {
        database = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
        runBlocking { DanasFixture(database).world() }
    }

    @After
    fun tearDown() {
        compose.activityRule.scenario.close()
        database.close()
    }

    @Test
    fun `jedan tap sa Danas vodi na PrijaviProblem`() {
        val app = AppContainer(ApplicationProvider.getApplicationContext(), clock = FakeAppClock())
        val backup = BackupFacts(lastSuccess = LocalDate.of(2026, 11, 14), lastAttemptFailed = false)
        val dependencies = DanasDependencies(app, SessionContainer(database)) { backup }
        compose.setContent {
            TgTheme {
                DanasScreen(
                    dependencies = dependencies,
                    title = "Danas",
                    onOpen = { opened = it },
                )
            }
        }
        compose.waitUntil(WAIT_MS) {
            compose.onAllNodes(hasTestTag(DANAS_REPORT_TAG)).fetchSemanticsNodes().isNotEmpty()
        }
        compose
            .onNodeWithTag(DANAS_REPORT_TAG)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(DanasDestination.Route(PrijaviProblem), opened)
    }

    private companion object {
        const val WAIT_MS = 15_000L
    }
}
