package dev.trening.app.feature.plan

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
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
import androidx.compose.ui.unit.width
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.nav.AppShell
import dev.trening.app.testing.UI_WAIT_MS
import dev.trening.app.testing.awaitTag
import dev.trening.app.testing.awaitText
import dev.trening.app.time.FakeAppClock
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.designsystem.component.TG_CALENDAR_LEGEND_TAG
import dev.trening.designsystem.component.TG_MONTH_NEXT_TAG
import dev.trening.designsystem.component.TG_MONTH_PREV_TAG
import dev.trening.designsystem.component.TG_MONTH_TITLE_TAG
import dev.trening.designsystem.component.TG_OVERFLOW_MENU_TAG
import dev.trening.designsystem.component.tgCalendarDayTag
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.Goal
import dev.trening.engine.model.TemplateId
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

/** Mesečni kalendar kao koren taba Plan (D235-plan), kroz pravu navigaciju i bazu. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlanCalendarScreenTest {
    @get:Rule
    val compose = createComposeRule()
    private lateinit var database: TreningDatabase
    private lateinit var controller: NavHostController
    private var cycleId = 0L
    private val now = Instant.parse("2026-11-16T10:00:00Z")

    /** Utorak posle dana iz fixture-a (16. nov, delimičan trening). */
    private val today = LocalDate.of(2026, 11, 17)

    @Before
    fun prepare() {
        database = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
        runBlocking {
            cycleId = PlanScreenFixture.insert(database)
            val first = checkNotNull(database.cycleDao().cycle(cycleId))
            val revision = checkNotNull(database.macrocycleDao().macrocycleRevision(first.macrocycleRevisionId))
            database.macrocycleDao().decideRevision(revision.id, revision.version, DecisionStatus.CONFIRMED, null, now)
            database.macrocycleDao().setCurrentRevision(first.macrocycleId, 1, revision.id, revision.plannedEndDate)
            database.cycleDao().insertCycle(provisional(first))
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
            templateId = TemplateId.LETNJI,
            templateVersion = "fixture_v1",
            status = CycleStatus.PROPOSED,
            developmentWeeks = 6,
            plannedStartDate = first.plannedStartDate.plusWeeks(1),
            plannedEndDate = first.plannedStartDate.plusWeeks(10),
            createdAt = now,
        )

    @Test
    fun mrezaLegendaITrakaCiklusaSaFontom2() {
        show(fontScale = 2f)
        compose.awaitTag(tgCalendarDayTag(PlanScreenFixture.date))
        compose.onNodeWithTag(TG_MONTH_TITLE_TAG).assert(hasText("2026", substring = true))
        compose.onNodeWithText("Ciklus 1 · Razvoj, nedelja 1 od 1").assertIsDisplayed()
        compose.onNodeWithTag(TG_CALENDAR_LEGEND_TAG).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Okvirno: plan se pravi na početku ciklusa").assertExists()
        // status nosi i reč: delimičan trening, odmor i danas su u opisu ćelije
        assertLabel(PlanScreenFixture.date, "Ponedeljak, 16. novembar, Delimično, MAXXING")
        assertLabel(PlanScreenFixture.date.plusDays(6), "Nedelja, 22. novembar, Odmor")
        assertTrue(labelOf(today).startsWith("Utorak, 17. novembar, danas"))
        // ćelije su mete od najmanje 48dp i nema skrola u stranu
        for (date in listOf(PlanScreenFixture.date, today, PlanScreenFixture.date.plusDays(6))) {
            val bounds = compose.onNodeWithTag(tgCalendarDayTag(date)).performScrollTo().getBoundsInRoot()
            assertTrue("širina ćelije $date", bounds.width >= 48.dp)
            assertTrue("visina ćelije $date", bounds.height >= 48.dp)
        }
        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .assertCountEquals(0)
    }

    @Test
    fun klikNaDanOtvaraPlanDanaAOkvirniDanSeNeOtvara() {
        show()
        compose.awaitTag(tgCalendarDayTag(PlanScreenFixture.date))
        compose.onNodeWithTag(tgCalendarDayTag(PlanScreenFixture.date.plusDays(9))).assertHasNoClickAction()
        compose.onNodeWithTag(tgCalendarDayTag(PlanScreenFixture.date)).performScrollTo().assertHasClickAction()
        compose.onNodeWithTag(tgCalendarDayTag(PlanScreenFixture.date)).performClick()
        compose.waitForIdle()
        assertEquals(
            PlanDay(PlanScreenFixture.date.toString(), cycleId),
            controller.currentBackStackEntry?.toRoute<PlanDay>(),
        )
        compose.awaitText("MAXXING")
    }

    @Test
    fun strelicePomerajuMesecIGaseSeNaGranicamaMakrociklusa() {
        show()
        compose.awaitTag(TG_MONTH_TITLE_TAG)
        compose.onNodeWithTag(TG_MONTH_TITLE_TAG).assert(hasText("2026", substring = true))
        compose.onNodeWithTag(TG_MONTH_PREV_TAG).assertIsNotEnabled()
        val november = titleText()
        compose.onNodeWithTag(TG_MONTH_NEXT_TAG).assertIsEnabled().performClick()
        compose.waitUntil(UI_WAIT_MS) { titleText() != november }
        val december = titleText()
        compose.onNodeWithTag(TG_MONTH_PREV_TAG).assertIsEnabled()
        // okvirni ciklus 2 traje do januara: decembar je okviran i nije dodirljiv
        compose.onNodeWithTag(tgCalendarDayTag(LocalDate.of(2026, 12, 8))).assertHasNoClickAction()
        compose.onNodeWithTag(TG_MONTH_NEXT_TAG).performClick()
        compose.waitUntil(UI_WAIT_MS) { titleText() != december }
        assertTrue(titleText().contains("2027"))
        compose.onNodeWithTag(TG_MONTH_NEXT_TAG).assertIsNotEnabled()
        compose.onNodeWithTag(TG_MONTH_PREV_TAG).performClick()
        compose.waitUntil(UI_WAIT_MS) { titleText() == december }
    }

    @Test
    fun meniImaSveCetiriStavkeIPrekidTraziPotvrdu() {
        show()
        compose.awaitTag(tgCalendarDayTag(PlanScreenFixture.date))
        compose.onNodeWithTag(TG_OVERFLOW_MENU_TAG).performClick()
        for (tag in listOf(PLAN_MENU_CYCLES_TAG, PLAN_MENU_HISTORY_TAG, PLAN_MENU_ABORT_TAG, PLAN_MENU_DISCARD_TAG)) {
            compose.onNodeWithTag(tag).assertIsDisplayed()
        }
        compose.onNodeWithText("Odbaci okvirne cikluse").assertIsDisplayed()
        compose.onNodeWithTag(PLAN_MENU_ABORT_TAG).performClick()
        compose.awaitText("Prekinuti ciklus?")
        compose.onNodeWithText("Ne, nastavi").performClick()
        compose.waitUntil(UI_WAIT_MS) {
            compose.onAllNodes(hasText("Prekinuti ciklus?")).fetchSemanticsNodes().isEmpty()
        }
        assertEquals(CycleStatus.TRAINING, runBlocking { database.cycleDao().cycle(cycleId) }?.status)
    }

    @Test
    fun trakaIMeniOtvarajuSveCikluse() {
        show()
        compose.awaitTag(PLAN_CALENDAR_STRIP_TAG)
        compose.onNodeWithTag(PLAN_CALENDAR_STRIP_TAG).performClick()
        compose.awaitTag(planScreenTag("PlanCiklusi"))
        compose.awaitTag(PLAN_POSITION_TAG)
        compose.runOnUiThread { controller.popBackStack() }
        compose.awaitTag(TG_OVERFLOW_MENU_TAG)
        compose.onNodeWithTag(TG_OVERFLOW_MENU_TAG).performClick()
        compose.onNodeWithTag(PLAN_MENU_CYCLES_TAG).performClick()
        compose.awaitTag(planScreenTag("PlanCiklusi"))
    }

    private fun titleText(): String =
        compose
            .onNodeWithTag(TG_MONTH_TITLE_TAG)
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .joinToString("") { it.text }

    private fun labelOf(date: LocalDate): String =
        compose
            .onNodeWithTag(tgCalendarDayTag(date))
            .fetchSemanticsNode()
            .config[SemanticsProperties.ContentDescription]
            .joinToString("")

    private fun assertLabel(
        date: LocalDate,
        expected: String,
    ) = assertEquals(expected, labelOf(date))

    private fun show(fontScale: Float = 1f) {
        val clock = FakeAppClock(instant = Instant.parse("2026-11-17T08:00:00Z"))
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
        compose.runOnUiThread { controller.navigate(Plan) }
    }
}
