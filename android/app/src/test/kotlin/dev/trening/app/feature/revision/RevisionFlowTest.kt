package dev.trening.app.feature.revision

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.domain.revision.ProposeRevisionUseCase
import dev.trening.app.feature.trening.TreningFixture
import dev.trening.app.time.FakeAppClock
import dev.trening.data.db.TreningDatabase
import dev.trening.data.revision.ProposeResult
import dev.trening.data.revision.RevisionDraft
import dev.trening.data.revision.RevisionInputs
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.GeneratedWeek
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.WeekKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** List nad pravom bazom: predlog se upisuje use case-om, a jedan tap potvrđuje (T059). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RevisionFlowTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var database: TreningDatabase
    private lateinit var session: SessionContainer
    private lateinit var dependencies: RevisionDependencies
    private val clock = FakeAppClock()
    private val date = TreningFixture.date
    private var cycle = 0L
    private var proposalId = 0L
    private val decided = mutableListOf<RevisionOutcome>()

    @Before
    fun setUp() {
        database = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
        session = SessionContainer(database)
        dependencies =
            RevisionDependencies(AppContainer(ApplicationProvider.getApplicationContext(), clock = clock), session)
        runBlocking {
            cycle = TreningFixture.insert(database, blocks = false).cycle
            val rule = checkNotNull(database.planDao().baseline(cycle)).ruleConfigId
            val result = ProposeRevisionUseCase(session, clock)(draft(rule))
            proposalId = (result as ProposeResult.Proposed).planVersionId
        }
    }

    @After
    fun tearDown() {
        compose.activityRule.scenario.close()
        database.close()
    }

    private fun draft(rule: Long): RevisionDraft {
        val block =
            GeneratedBlock(
                position = 0,
                kind = BlockKind.RAVNE,
                sets = 2,
                restKind = RestKind.FIKSNA,
                restSec = 90,
                items = listOf(GeneratedItem(position = 0, exerciseCode = ExerciseCode.ZGIB, reps = 5, perLeg = false)),
            )
        val days =
            listOf(
                GeneratedDay(
                    date.toString(),
                    1,
                    WeekKind.TRENING,
                    dayType = DayType.UPPER,
                    title = "Gornji deo tela",
                    blocks = listOf(block),
                ),
                GeneratedDay(
                    date.plusDays(1).toString(),
                    1,
                    WeekKind.TRENING,
                    dayType = DayType.ODMOR,
                    title = "Odmor",
                    blocks = emptyList(),
                ),
            )
        val plan =
            GeneratedPlan(
                engineVersion = "fixture",
                inputsHash = "h".repeat(64),
                days = days,
                endDate = date.plusDays(6).toString(),
                trainingWeeks = 1,
                weeks =
                    listOf(
                        GeneratedWeek(
                            1,
                            WeekKind.TRENING,
                            null,
                            date.toString(),
                            date.plusDays(6).toString(),
                            emptyList(),
                        ),
                    ),
            )
        return RevisionDraft(
            cycleId = cycle,
            plan = plan,
            basedOnVersion = 1,
            reason = ReasonCode.PLANNED_DELOAD,
            source = ChangeSource.ENGINE,
            inputs = RevisionInputs("{}", "c".repeat(64), "fixture_v1", rule),
        )
    }

    private fun host(fontScale: Float = 1f) {
        compose.activity.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides
                    androidx.compose.ui.unit.Density(
                        androidx.compose.ui.platform.LocalDensity.current.density,
                        fontScale,
                    ),
            ) {
                TgTheme {
                    RevisionSheetHost(dependencies, proposalId, onDismiss = {}, onDecide = { decided += it })
                }
            }
        }
    }

    @Test
    fun `jedan tap potvrdjuje predlog i menja plan od danas`() {
        host(fontScale = 2f)
        waitFor { compose.onAllNodesWithTagCount(REVISION_CONFIRM_TAG) == 1 }
        compose.onNodeWithTag(REVISION_DIFF_TAG).assertIsDisplayed()
        compose.onNodeWithTag(REVISION_CONFIRM_TAG).performScrollTo().performClick()
        waitFor { decided.isNotEmpty() }
        compose.onNodeWithTag(REVISION_DECIDED_TAG).assertIsDisplayed()
        assertEquals(listOf(RevisionOutcome.CONFIRMED), decided)

        runBlocking {
            val plan = database.planDao()
            assertEquals(DecisionStatus.CONFIRMED, plan.planVersion(proposalId)?.status)
            assertEquals(proposalId, plan.currentPlanDay(cycle, date)?.planVersionId)
            assertEquals(2, database.cycleDao().cycle(cycle)?.version)
        }
    }

    @Test
    fun `odbijanje cuva plan`() {
        host()
        waitFor { compose.onAllNodesWithTagCount(REVISION_REJECT_TAG) == 1 }
        compose.onNodeWithTag(REVISION_REJECT_TAG).performScrollTo().performClick()
        waitFor { decided.isNotEmpty() }
        runBlocking {
            val plan = database.planDao()
            assertEquals(DecisionStatus.REJECTED, plan.planVersion(proposalId)?.status)
            assertEquals(checkNotNull(plan.baseline(cycle)).id, plan.currentPlanDay(cycle, date)?.planVersionId)
            assertNull(plan.openProposal(cycle))
            assertEquals(1, database.cycleDao().cycle(cycle)?.version)
        }
    }

    @Test
    fun `zastareo predlog posle promene ciklusa prikazuje stanje se promenilo`() {
        runBlocking { check(database.cycleDao().bumpVersion(cycle, 1) == 1) }
        host()
        waitFor { compose.onAllNodesWithTagCount(REVISION_STALE_TAG) == 1 }
        compose.onNodeWithTag(REVISION_STALE_TAG).assertIsDisplayed()
        assertEquals(LocalDate.parse("2026-11-16"), date)
    }

    /** Čeka stanje iz pozadinskih niti (Room): glavna petlja se prazni između provera. */
    private fun waitFor(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 15_000
        while (!condition()) {
            compose.waitForIdle()
            if (condition()) break
            check(System.currentTimeMillis() < deadline) { "Isteklo vreme" }
            Thread.sleep(20)
        }
    }

    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onAllNodesWithTagCount(tag: String): Int =
        onAllNodes(
            androidx.compose.ui.test
                .hasTestTag(tag),
        ).fetchSemanticsNodes().size
}
