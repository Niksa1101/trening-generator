package dev.trening.app.feature.istorija

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.plan.PLAN_READ_ONLY_TAG
import dev.trening.app.feature.plan.Plan
import dev.trening.app.feature.plan.PlanCycle
import dev.trening.app.feature.plan.PlanPage
import dev.trening.app.feature.plan.PlanScreenFixture
import dev.trening.app.format.History
import dev.trening.app.format.Labels
import dev.trening.app.format.MaxChange
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.AppShell
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.data.repo.HistoryRepository
import dev.trening.designsystem.component.TG_OVERFLOW_MENU_TAG
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.Goal
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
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
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IstorijaTest {
    @get:Rule
    val compose = createComposeRule()
    private lateinit var database: TreningDatabase
    private var cycleId = 0L
    private val now = Instant.parse("2026-11-23T10:00:00Z")

    @Before
    fun prepare() {
        database = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
        cycleId = runBlocking { PlanScreenFixture.insert(database) }
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun bezZavrsenihCiklusaPrikazujePrazanOpis() {
        show(Istorija)
        waitForText("Još nema završenih ciklusa")
        compose.onNodeWithText("Još nema završenih ciklusa").assertIsDisplayed()
    }

    @Test
    fun listaPrikazujeCiklusSaBrojevimaIzBazeNaFontu2() {
        finishCycle()
        show(Istorija)
        waitForText("Lakat režim: uključen")
        val fixture =
            runBlocking { HistoryRepository(database).overview() }
                .macrocycles
                .single()
                .cycles
                .single()
        val sets = fixture.sets
        val lines =
            listOf(
                "Prema početnom planu: " + History.setCompletion(sets.done, sets.baselineTotal, sets.baselinePct),
                "Prema prilagođenom planu: " + History.setCompletion(sets.done, sets.adjustedTotal, sets.adjustedPct),
                "Prema započetim treninzima: " + History.setCompletion(sets.done, sets.performedTotal, sets.actualPct),
                "Prioriteti: Max 100 % · Izdržljivost 0 % · Izgled 0 %",
                "Razvojne nedelje: ${Labels.goal(Goal.MAX)} 7",
                "${Labels.goal(Goal.MAX)} · ${Labels.template(TemplateId.ZIMSKI)}",
                "Završen",
                Labels.test(TestCode.Z) + ": " + History.maxChange(MaxChange(12, 15, 3.0, 25.0)),
                Labels.test(TestCode.S) + ": nova referenca 24 (protokol se promenio, ranije 20)",
                Labels.test(TestCode.N) + ": 8 → — (nije ponovo testirano)",
            )
        for (line in lines) compose.onAllNodesWithText(line, substring = true).onFirst().assertExists()
        // Prvi dan fixture-a ima 1 sesiju sa 1 čekiranom serijom; baseline je veći od nje.
        assertEquals(1, sets.done)
        assertEquals(true, sets.baselineTotal > sets.done)
        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .assertCountEquals(0)
    }

    @Test
    fun otvaranjeStarogCiklusaJeSamoZaCitanjeNaSvimNivoima() {
        finishCycle()
        show(Istorija)
        waitForText("Lakat režim: uključen")
        compose.onNodeWithTag(istorijaCycleTag(cycleId)).performScrollTo().performClick()
        waitForTag(PLAN_READ_ONLY_TAG)
        waitForText("Nedelja 1 · Trening")
        // Samo za pregled: nema dugmeta Istorija ni izmene, samo nazad i nedelje.
        compose.onNodeWithText("Istorija ciklusa").assertDoesNotExist()
        assertClickableOnly("Nazad", "Nedelja 1", "Danas", "Plan", "Napredak", "Podešavanja")
        compose.onNodeWithText("Nedelja 1 · Trening").performScrollTo().performClick()
        waitForText("Ponedeljak, 16. novembar")
        waitForTag(PLAN_READ_ONLY_TAG)
        compose.onNodeWithText("Ponedeljak, 16. novembar").performScrollTo().performClick()
        waitForText("Početni plan")
        waitForTag(PLAN_READ_ONLY_TAG)
        compose.onNodeWithText("Arhiviran ciklus", substring = true).assertIsDisplayed()
    }

    @Test
    fun planTabImaDugmeIstorijaCiklusaKojeOtvaraListu() {
        show(Plan)
        // D235-plan: ulaz u Istoriju je u meniju ⋮ kalendara.
        waitForTag(TG_OVERFLOW_MENU_TAG)
        compose.onNodeWithTag(TG_OVERFLOW_MENU_TAG).performClick()
        waitForText("Istorija ciklusa")
        compose.onNodeWithText("Istorija ciklusa").performScrollTo().performClick()
        waitForText("Još nema završenih ciklusa")
    }

    @Test
    fun akcijeIzmeneSeNePrikazujuUArhivskomPrikazu() {
        compose.setContent {
            TgTheme {
                PlanPage(
                    title = "Arhiva",
                    routeName = "Probni",
                    readOnly = true,
                    editActions = { TgButton(text = "Izmeni plan", onClick = {}) },
                ) {}
            }
        }
        compose.onNodeWithText("Izmeni plan").assertDoesNotExist()
        compose.onNodeWithTag(PLAN_READ_ONLY_TAG).assertIsDisplayed()
    }

    @Test
    fun akcijeIzmeneSePrikazujuUObicnomPrikazu() {
        compose.setContent {
            TgTheme {
                PlanPage(
                    title = "Plan",
                    routeName = "Probni",
                    editActions = { TgButton(text = "Izmeni plan", onClick = {}) },
                ) {}
            }
        }
        compose.onNodeWithText("Izmeni plan").assertIsDisplayed()
        compose.onNodeWithTag(PLAN_READ_ONLY_TAG).assertDoesNotExist()
    }

    /** Svaki dodirljiv element je nazad, navigacija ka nedeljama/danima ili tab donje trake. */
    private fun assertClickableOnly(vararg allowedPrefixes: String) {
        val clickable = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        for (node in clickable) {
            val text =
                node.config
                    .getOrNull(SemanticsProperties.Text)
                    ?.joinToString(" ") { it.text }
                    .orEmpty()
            val allowed = allowedPrefixes.any { text.startsWith(it) }
            assertEquals("Neočekivana akcija: '$text'", true, allowed || text.isEmpty())
        }
    }

    private fun finishCycle() {
        runBlocking {
            val cycles = database.cycleDao()
            val tests = database.testDao()
            val current = checkNotNull(cycles.cycle(cycleId))
            cycles.updateCycleState(
                cycleId,
                current.version,
                CycleStatus.COMPLETED,
                activeMarker = null,
                planMarker = 1,
                endDate = PlanScreenFixture.date.plusDays(6),
                completedAt = now,
            )
            val start = tests.insertTestBattery(battery(TestBatteryKind.INITIAL))
            val retest = tests.insertTestBattery(battery(TestBatteryKind.RETEST))
            tests.insertTestObservation(observation(start, TestCode.Z, 12, "a"))
            tests.insertTestObservation(observation(start, TestCode.S, 20, "a"))
            tests.insertTestObservation(observation(start, TestCode.N, 8, "a"))
            tests.insertTestObservation(observation(retest, TestCode.Z, 15, "a"))
            tests.insertTestObservation(observation(retest, TestCode.S, 24, "b"))
            val reread = checkNotNull(cycles.cycle(cycleId))
            cycles.setInitialBattery(cycleId, reread.version, start)
            cycles.setRetestBattery(cycleId, reread.version + 1, retest)
        }
    }

    private fun battery(kind: TestBatteryKind) =
        TestBatteryEntity(
            cycleId = cycleId,
            kind = kind,
            startDate = PlanScreenFixture.date,
            endDate = PlanScreenFixture.date.plusDays(6),
            createdAt = now,
        )

    private fun observation(
        battery: Long,
        code: TestCode,
        reps: Int,
        conditions: String,
    ) = TestObservationEntity(
        batteryId = battery,
        testCode = code,
        protocolCode = "max",
        protocolVersion = 1,
        exerciseCode = "sklek",
        method = TestProtocol.MAX,
        resultStatus = TestResultStatus.OBSERVED,
        observedReps = reps,
        conditionsHash = conditions,
        createdAt = now,
        updatedAt = now,
    )

    private fun show(route: AppRoute) {
        val app = AppContainer(ApplicationProvider.getApplicationContext())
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
        compose.runOnUiThread { controller.navigate(route) }
    }

    private fun waitForText(text: String) {
        compose.waitUntil(15_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(15_000) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
    }
}
