package dev.trening.app.feature.plan

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.danas.DANAS_SCREEN_TAG
import dev.trening.app.feature.problem.PROBLEM_SCREEN_TAG
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.AppShell
import dev.trening.app.testing.awaitTag
import dev.trening.app.testing.awaitText
import dev.trening.app.time.FakeAppClock
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.designsystem.component.TG_OVERFLOW_MENU_TAG
import dev.trening.designsystem.component.tgCalendarDayTag
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekKind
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
import java.time.Instant
import java.time.LocalDate

/** Ekran dana (D240-plan), kroz pravu navigaciju i bazu. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlanDayScreenTest {
    @get:Rule
    val compose = createComposeRule()
    private lateinit var database: TreningDatabase
    private lateinit var controller: NavHostController
    private var cycleId = 0L
    private val now = Instant.parse("2026-11-16T10:00:00Z")
    private val monday = PlanScreenFixture.date
    private val restDay = monday.plusDays(6)

    /** Prvi dan drugog ciklusa, odmah posle prvog. */
    private val secondCycleDay = monday.plusDays(7)

    @Before
    fun prepare() {
        database = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
        runBlocking {
            cycleId = PlanScreenFixture.insert(database)
            insertSecondCycle(secondCycleDay)
        }
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun strelicePrelazeUDrugiCiklusANazadVodiPravoUKalendar() {
        show(Plan)
        compose.awaitTag(tgCalendarDayTag(restDay))
        compose.onNodeWithTag(tgCalendarDayTag(restDay)).performScrollTo().performClick()
        compose.awaitText("Dan odmora")
        compose.onNodeWithTag(PLAN_DAY_NEXT_TAG).performClick()
        compose.awaitText("DRUGI CIKLUS")
        compose.waitForIdle()
        assertEquals(
            PlanDay(secondCycleDay.toString(), resolveCycle = true),
            controller.currentBackStackEntry?.toRoute<PlanDay>(),
        )
        compose.onNodeWithTag(PLAN_DAY_PREV_TAG).performClick()
        compose.awaitText("Dan odmora")
        compose.waitForIdle()
        compose.runOnUiThread { controller.popBackStack() }
        compose.awaitTag(planScreenTag("Plan"))
    }

    @Test
    fun resolveCycleNalaziCiklusDatumaABezNjegaVaziAktivni() {
        show(PlanDay(secondCycleDay.toString()))
        compose.awaitText("Nema sačuvanog plana za ovaj dan.")
        compose.runOnUiThread {
            controller.popBackStack()
            controller.navigate(PlanDay(secondCycleDay.toString(), resolveCycle = true))
        }
        compose.awaitText("DRUGI CIKLUS")
    }

    @Test
    fun karticaVezbeStatusIIzmeneSaFontom2() {
        show(PlanDay(monday.toString(), cycleId), fontScale = 2f)
        compose.awaitText("MAXXING")
        compose.onNodeWithText("Ponedeljak, 16. nov").assertExists()
        compose.onNodeWithText("Delimično završen").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Delimično završen"),
        )
        compose.onNodeWithText("Urađeno: 7 (1 od 2)").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Izmenjeno").assertExists()
        compose.onNodeWithText("Pauza 90s").assertExists()
        val card = compose.onNodeWithText("2 × 10").performScrollTo().getBoundsInRoot()
        assertTrue("kartica vežbe", card.height >= 48.dp)
        compose.onNodeWithText("Prikaži izmene", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("Smanjeno po tvom izboru.").performScrollTo().assertIsDisplayed()
        for (tag in listOf(PLAN_DAY_PREV_TAG, PLAN_DAY_NEXT_TAG)) {
            compose.onNodeWithTag(tag).assertIsDisplayed()
            assertTrue(tag, compose.onNodeWithTag(tag).getBoundsInRoot().height >= 48.dp)
        }
        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .assertCountEquals(0)
    }

    @Test
    fun prosliDanBezUpisaJePropusten() {
        show(PlanDay(secondCycleDay.toString(), resolveCycle = true), today = secondCycleDay.plusDays(1))
        compose.awaitText("Propušteno")
        compose.onNodeWithText("Nema upisa za ovaj trening.").assertExists()
        compose.onAllNodes(hasText("Urađeno", substring = true)).assertCountEquals(0)
    }

    @Test
    fun meniNudiDanasSamoZaDanasnjiDan() {
        show(PlanDay(monday.toString(), cycleId))
        compose.awaitText("MAXXING")
        compose.onNodeWithTag(TG_OVERFLOW_MENU_TAG).performClick()
        compose.onNodeWithTag(PLAN_DAY_MENU_TODAY_TAG).assertDoesNotExist()
        compose.onNodeWithTag(PLAN_DAY_MENU_REPORT_TAG).performClick()
        compose.awaitTag(PROBLEM_SCREEN_TAG)
        compose.runOnUiThread {
            controller.popBackStack()
            controller.navigate(PlanDay(TODAY.toString(), resolveCycle = true))
        }
        compose.awaitText("Utorak, 17. nov")
        compose.waitForIdle()
        compose.onNodeWithTag(TG_OVERFLOW_MENU_TAG).performClick()
        compose.onNodeWithTag(PLAN_DAY_MENU_TODAY_TAG).performClick()
        compose.awaitTag(DANAS_SCREEN_TAG)
    }

    private suspend fun insertSecondCycle(date: LocalDate) {
        val first = checkNotNull(database.cycleDao().cycle(cycleId))
        val second =
            database.cycleDao().insertCycle(
                first.copy(
                    id = 0,
                    sequenceNo = 2,
                    status = CycleStatus.COMPLETED,
                    activeMarker = null,
                    plannedStartDate = date,
                    plannedEndDate = date.plusDays(6),
                    startDate = date,
                    endDate = date.plusDays(6),
                ),
            )
        val plan = database.planDao()
        val version =
            plan.insertPlanVersion(
                plan.planVersionsOfCycle(cycleId).single().copy(
                    id = 0,
                    cycleId = second,
                    effectiveFrom = date,
                    status = DecisionStatus.PROPOSED,
                    openMarker = 1,
                    decidedAt = null,
                    decidedBy = null,
                    version = 1,
                ),
            )
        val week =
            plan.insertPlanWeek(
                PlanWeekEntity(
                    planVersionId = version,
                    cycleId = second,
                    weekIndex = 1,
                    weekKind = WeekKind.TRENING,
                    startDate = date,
                    endDate = date.plusDays(6),
                ),
            )
        plan.insertPlanDay(
            PlanDayEntity(
                cycleId = second,
                planVersionId = version,
                planWeekId = week,
                date = date,
                weekIndex = 1,
                dayType = DayType.UPPER,
                dayRole = TrainingDayRole.PERFORMANCE,
                title = "DRUGI CIKLUS",
            ),
        )
        plan.activateDaysOfVersion(version)
        plan.confirmPlanVersion(version, 1, now, ChangeSource.ENGINE)
    }

    private fun show(
        route: AppRoute,
        fontScale: Float = 1f,
        today: LocalDate = TODAY,
    ) {
        val clock = FakeAppClock(instant = Instant.parse("${today}T08:00:00Z"))
        val app = AppContainer(ApplicationProvider.getApplicationContext(), clock = clock)
        val session = SessionContainer(database)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TgTheme {
                    controller = rememberNavController()
                    AppShell(app, session, navController = controller)
                }
            }
        }
        compose.waitForIdle()
        compose.runOnUiThread { controller.navigate(route) }
    }

    private companion object {
        /** Utorak posle dana iz fixture-a. */
        val TODAY: LocalDate = LocalDate.of(2026, 11, 17)
    }
}
