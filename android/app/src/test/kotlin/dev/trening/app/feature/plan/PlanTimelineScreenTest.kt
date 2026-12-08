package dev.trening.app.feature.plan

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.backup.InMemoryPreferencesStore
import dev.trening.app.nav.AppShell
import dev.trening.app.testing.UI_WAIT_MS
import dev.trening.app.testing.awaitTag
import dev.trening.app.testing.awaitText
import dev.trening.app.timer.logic.Moment
import dev.trening.app.timer.logic.RestTimerState
import dev.trening.app.timer.logic.TimerClock
import dev.trening.app.timer.service.TimerController
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.prefs.AppPreferences
import dev.trening.designsystem.component.TG_CONFIRM_BUTTON_TAG
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.Goal
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlanTimelineScreenTest {
    @get:Rule
    val compose = createComposeRule()
    private lateinit var database: TreningDatabase
    private var cycleId = 0L
    private var provisionalId = 0L
    private val now = Instant.parse("2026-11-16T10:00:00Z")

    @Before
    fun prepare() {
        database = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
        runBlocking {
            cycleId = PlanScreenFixture.insert(database)
            val first = checkNotNull(database.cycleDao().cycle(cycleId))
            // revizija iz fixture-a je potvrđena i važeća, kao posle wizarda
            val revision = checkNotNull(database.macrocycleDao().macrocycleRevision(first.macrocycleRevisionId))
            database.macrocycleDao().decideRevision(revision.id, revision.version, DecisionStatus.CONFIRMED, null, now)
            database.macrocycleDao().setCurrentRevision(first.macrocycleId, 1, revision.id, revision.plannedEndDate)
            provisionalId = database.cycleDao().insertCycle(provisional(first))
        }
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    private fun provisional(first: CycleEntity) =
        CycleEntity(
            macrocycleId = first.macrocycleId,
            macrocycleRevisionId = first.macrocycleRevisionId,
            sequenceNo = 2,
            goal = Goal.IZDRZLJIVOST,
            templateId = TemplateId.ZIMSKI,
            templateVersion = "fixture_v1",
            status = CycleStatus.PROPOSED,
            developmentWeeks = 6,
            plannedStartDate = first.plannedStartDate.plusWeeks(1),
            plannedEndDate = first.plannedStartDate.plusWeeks(10),
            createdAt = now,
        )

    @Test
    fun okvirniCiklusJeOznacenTekstomAPozicijaJePrikazanaSaFontom2() {
        show()
        waitForText("Ciklus 2 · Zimski")
        compose.awaitTag(PLAN_POSITION_TAG)
        compose.onNodeWithText("Ciklus 1 od 2", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Okvirni ciklus").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Okvirni datumi", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Planirani cilj: Izdržljivost").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Zaključan cilj: Povećanje maxa").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Istorija ciklusa").assertExists()
        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .assertCountEquals(0)
    }

    @Test
    fun linijaSePomeraKadSeDatumiPomere() {
        show()
        waitForText("Okvirni datumi", substring = true)
        // retest je odložen: ciklus 1 dobija još jednu nedelju, okvirni ciklus 2 počinje nedelju dana kasnije
        val before = textOf("Okvirni datumi")
        runBlocking { addWeek(index = 2, WeekKind.RETEST) }
        compose.waitUntil(UI_WAIT_MS) { textOf("Okvirni datumi") != before }
        assertTrue(textOf("Okvirni datumi").contains("23. nov"))
    }

    @Test
    fun prekidTraziTacnoJednuPotvrduIUpisujePrelaz() {
        val moment = Moment(10_000, now.toEpochMilli())
        val timer = TimerController(AppPreferences(InMemoryPreferencesStore()), { moment }, {})
        runBlocking {
            val sessions = database.sessionDao()
            val session = checkNotNull(sessions.sessionOn(PlanScreenFixture.date))
            sessions.updateSession(session.copy(status = SessionStatus.IN_PROGRESS, startedAt = now))
            timer.start(RestTimerState("rest", session.planDayId, "Pauza", TimerClock.countdown(moment, 90_000)))
        }
        show(timer)
        waitForText("Prekini ciklus 1")
        compose.onNodeWithText("Prekini ciklus 1").performScrollTo().performClick()
        waitForText("Prekinuti ciklus?")
        waitForText("Trening u toku biće zatvoren kao delimičan.", substring = true)
        assertTrue(timer.sessionRunning.value)
        // pre potvrde se ništa ne upisuje
        assertEquals(CycleStatus.TRAINING, cycle(cycleId).status)
        assertEquals(0, runBlocking { database.auditDao().recentStateTransitions(10) }.size)

        compose.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).performClick()
        waitForText("Ciklus je prekinut.")
        assertNull(timer.state.value)
        assertFalse(timer.sessionRunning.value)

        compose.onAllNodes(hasText("Prekinuti ciklus?")).assertCountEquals(0)
        assertEquals(CycleStatus.ABORTED, cycle(cycleId).status)
        val transition = runBlocking { database.auditDao().recentStateTransitions(10) }.single()
        assertEquals(CommandStatus.APPLIED, transition.status)
        assertEquals(AuditEntity.CYCLE, transition.entityType)
        assertEquals("aborted", transition.toState)
        assertEquals(1, runBlocking { database.auditDao().recentAuditLog(10) }.count { it.event == "cycle_abort" })
        // ciklus 1 je sada prekinut i nudi se samo odbacivanje okvirnog ciklusa
        waitForText("Prekinut")
        compose.onAllNodes(hasText("Prekini ciklus 1")).assertCountEquals(0)
    }

    @Test
    fun odustajanjeOdPrekidaNistaNeMenja() {
        show()
        waitForText("Prekini ciklus 1")
        compose.onNodeWithText("Prekini ciklus 1").performScrollTo().performClick()
        waitForText("Ne, nastavi")
        compose.onNodeWithText("Ne, nastavi").performClick()

        compose.waitUntil(
            UI_WAIT_MS,
        ) { compose.onAllNodes(hasText("Prekinuti ciklus?")).fetchSemanticsNodes().isEmpty() }
        assertEquals(CycleStatus.TRAINING, cycle(cycleId).status)
        assertEquals(0, runBlocking { database.auditDao().recentStateTransitions(10) }.size)
    }

    @Test
    fun odbacivanjeOkvirnogCiklusaIdeKrozReviziju() {
        show()
        waitForText("Odbaci okvirni ciklus 2")
        compose.onNodeWithText("Odbaci okvirni ciklus 2").performScrollTo().performClick()
        waitForText("Odbaciti okvirni ciklus?")
        compose.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).performClick()
        waitForText("Okvirni ciklus je odbačen.")

        assertEquals(CycleStatus.DISCARDED, cycle(provisionalId).status)
        assertNull(cycle(provisionalId).planMarker)
        val revisions = runBlocking { database.macrocycleDao().revisionsOf(cycle(cycleId).macrocycleId) }
        assertEquals(2, revisions.size)
        assertEquals(DecisionStatus.CONFIRMED, revisions.last().status)
        compose.onAllNodes(hasText("Ciklus 2 · Zimski")).assertCountEquals(0)
    }

    private suspend fun addWeek(
        index: Int,
        kind: WeekKind,
    ) {
        val plan = database.planDao()
        val version = checkNotNull(plan.baseline(cycleId)).id
        val first = PlanScreenFixture.date.plusWeeks(index.toLong() - 1)
        val week =
            plan.insertPlanWeek(
                PlanWeekEntity(
                    planVersionId = version,
                    cycleId = cycleId,
                    weekIndex = index,
                    weekKind = kind,
                    startDate = first,
                    endDate = first.plusDays(6),
                ),
            )
        plan.insertPlanDay(
            PlanDayEntity(
                cycleId = cycleId,
                planVersionId = version,
                planWeekId = week,
                date = first,
                weekIndex = index,
                dayType = DayType.ODMOR,
                dayRole = TrainingDayRole.REST,
                title = "Odmor",
            ),
        )
        plan.activateDaysOfVersion(version)
    }

    private fun cycle(id: Long): CycleEntity = runBlocking { checkNotNull(database.cycleDao().cycle(id)) }

    private fun textOf(prefix: String): String =
        compose
            .onAllNodes(hasText(prefix, substring = true))
            .fetchSemanticsNodes()
            .firstOrNull()
            ?.config
            ?.getOrNull(SemanticsProperties.Text)
            ?.joinToString("") { it.text }
            .orEmpty()

    private fun show(timer: TimerController? = null) {
        val app = AppContainer(ApplicationProvider.getApplicationContext(), controllerOverride = timer)
        val session = SessionContainer(database)
        lateinit var controller: NavHostController
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                TgTheme {
                    controller = rememberNavController()
                    AppShell(app, session, navController = controller)
                }
            }
        }
        compose.waitForIdle()
        compose.runOnUiThread { controller.navigate(PlanCiklusi) }
    }

    private fun waitForText(
        text: String,
        substring: Boolean = false,
    ) = compose.awaitText(text, substring)
}
