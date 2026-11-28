package dev.trening.app.feature.problem

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.domain.IdempotencyKeys
import dev.trening.app.time.FakeAppClock
import dev.trening.data.repo.ElbowChange
import dev.trening.data.repo.ElbowChangeKind
import dev.trening.data.repo.ProblemReport
import dev.trening.data.repo.ProblemState
import dev.trening.data.repo.ReplanOutcome
import dev.trening.data.repo.ReportOutcome
import dev.trening.data.repo.SafetyEventView
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.RomStatus
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.SafetySymptom
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** Ekran "Prijavi problem" (T079): AT11 bez override-a, dupli tap, fontScale 2.0, TalkBack i 360dp. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProblemScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2026, 11, 16)

    private val todayEvent =
        SafetyEventView(
            id = 1,
            localDate = today,
            symptoms = listOf(SafetySymptom.CHEST_PAIN),
            region = null,
            action = SafetyAction.URGENT_CARE,
            acknowledged = false,
            canResolve = false,
        )

    private class FakeActions(
        var state: ProblemState,
        var outcome: ReportOutcome = ReportOutcome(),
    ) : ProblemActions {
        val reports = mutableListOf<Pair<ProblemReport, String>>()
        val acknowledged = mutableListOf<Long>()
        val resolved = mutableListOf<Long>()
        var gate: CompletableDeferred<Unit>? = null
        var failing = false

        override suspend fun load(): ProblemState = state

        override suspend fun report(
            report: ProblemReport,
            key: String,
        ): ReportOutcome {
            reports += report to key
            gate?.await()
            check(!failing) { "pad posle lokalnog upisa" }
            return outcome
        }

        override suspend fun acknowledge(eventId: Long): Boolean {
            acknowledged += eventId
            state = state.copy(unresolved = state.unresolved.map { it.copy(acknowledged = true) })
            return true
        }

        override suspend fun resolve(eventId: Long): Boolean {
            resolved += eventId
            state = state.copy(unresolved = emptyList())
            return true
        }
    }

    @After
    fun tearDown() = compose.activityRule.scenario.close()

    private fun show(
        actions: FakeActions,
        fontScale: Float = 1f,
    ) {
        val app = AppContainer(ApplicationProvider.getApplicationContext(), clock = FakeAppClock())
        val dependencies = ProblemDependencies(app, SessionContainer(), actions)
        val viewModel = ProblemViewModel(dependencies.actions, IdempotencyKeys(SavedStateHandle()))
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TgTheme {
                    ReportProblemScreen(
                        dependencies = dependencies,
                        title = "Prijavi problem",
                        viewModel = viewModel,
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun state(
        events: List<SafetyEventView> = emptyList(),
        elbow: ElbowPhases? = null,
    ) = ProblemState(today, events, elbow, sessionInProgress = true)

    private fun tag(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)

    /** Tekst svih elemenata na koje se može tapnuti (dugmad, prekidači, izbori). */
    private fun clickableTexts(): List<String> =
        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick))
            .fetchSemanticsNodes()
            .map { node -> node.texts() }

    private fun SemanticsNode.texts(): String =
        (
            config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                children.map { it.texts() }
        ).joinToString(" ")

    private fun assertNoOverride() {
        val forbidden = listOf("nastavi", "ignoriš", "ignoris", "zanemari", "poništi", "ponisti", "ipak", "override")
        val texts = clickableTexts()
        assertTrue("nema klikabilnih elemenata", texts.isNotEmpty())
        for (text in texts) {
            val lower = text.lowercase()
            assertTrue("override dugme: $text", forbidden.none { it in lower })
        }
        assertTrue(compose.onAllNodes(hasTestTag(PROBLEM_RESOLVE_TAG)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `AT11 aktivan hard stop nema nijednu akciju za nastavak istog dana`() {
        show(FakeActions(state(listOf(todayEvent))))
        compose.onNode(hasText("hitnu pomoć", substring = true)).assertExists()
        assertNoOverride()
        tag(PROBLEM_ACK_TAG).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNode(hasText("Uputstvo je pročitano", substring = true)).assertExists()
        assertNoOverride()
    }

    @Test
    fun `AT11 posle prijave ishod ne nudi nastavak, samo Gotovo i Nazad`() {
        val actions =
            FakeActions(
                state(),
                ReportOutcome(
                    safetyEventId = 1,
                    action = SafetyAction.URGENT_CARE,
                    stoppedItems = 3,
                    sessionClosed = true,
                ),
            )
        show(actions)
        tag(problemSymptomTag(SafetySymptom.CHEST_PAIN)).performScrollTo().performClick()
        actions.state = state(listOf(todayEvent))
        tag(PROBLEM_STOP_TAG).performScrollTo().performClick()
        compose.waitForIdle()
        tag(PROBLEM_DONE_TAG).assertExists()
        compose.onNode(hasText("Prekinute su preostale serije za 3", substring = true)).assertExists()
        assertNoOverride()
        assertEquals(ProblemReport.HardStop(setOf(SafetySymptom.CHEST_PAIN), null), actions.reports.single().first)
    }

    @Test
    fun `stop traze bar jedan simptom, lokalni simptom pita za regiju`() {
        val actions = FakeActions(state())
        show(actions)
        tag(PROBLEM_STOP_TAG).performScrollTo().assertIsNotEnabled()
        tag(problemSymptomTag(SafetySymptom.TINGLING)).performScrollTo().performClick()
        tag(problemRegionTag(BodyRegion.KNEE)).performScrollTo().performClick()
        tag(PROBLEM_STOP_TAG).performScrollTo().assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals(
            ProblemReport.HardStop(setOf(SafetySymptom.TINGLING), BodyRegion.KNEE),
            actions.reports.single().first,
        )
    }

    @Test
    fun `AT23 dupli tap salje jednu komandu sa istim kljucem`() {
        val actions = FakeActions(state())
        actions.gate = CompletableDeferred()
        show(actions)
        tag(PROBLEM_LIMIT_TAG).performScrollTo().performClick()
        tag(PROBLEM_LIMIT_TAG).performClick()
        compose.waitForIdle()
        assertEquals(1, actions.reports.size)
        tag(PROBLEM_LIMIT_TAG).assertIsNotEnabled()
        actions.gate?.complete(Unit)
        compose.waitForIdle()
        tag(PROBLEM_DONE_TAG).assertExists()
    }

    @Test
    fun `isti sadrzaj prijave ponavlja kljuc, izmenjen dobija nov`() {
        val actions = FakeActions(state())
        actions.failing = true
        show(actions)

        fun toggle(symptom: SafetySymptom) {
            tag(problemSymptomTag(symptom)).performScrollTo().performClick()
        }

        fun send() {
            tag(PROBLEM_STOP_TAG).performScrollTo().performClick()
            compose.waitForIdle()
        }

        toggle(SafetySymptom.TINGLING)
        send()
        send()
        toggle(SafetySymptom.NUMBNESS)
        send()
        tag(problemRegionTag(BodyRegion.KNEE)).performScrollTo().performClick()
        send()
        tag(problemRegionTag(BodyRegion.ELBOW)).performScrollTo().performClick()
        toggle(SafetySymptom.NUMBNESS)
        send()

        val keys = actions.reports.map { it.second }
        assertEquals(5, keys.size)
        assertEquals(keys[0], keys[1])
        assertEquals(keys[0], keys[4])
        assertEquals(3, keys.toSet().size)
    }

    @Test
    fun `ogranicenje salje izbor pokreta i prikazuje novu fazu i preracun`() {
        val actions =
            FakeActions(
                state(elbow = ElbowPhases(ElbowPhase.L2, DipsPhase.P1)),
                ReportOutcome(
                    elbow =
                        ElbowChange(
                            ElbowChangeKind.TIGHTENED,
                            ElbowPhase.L2,
                            DipsPhase.P1,
                            ElbowPhase.L1,
                            DipsPhase.P0,
                        ),
                    replan = ReplanOutcome.Revised(5, "2026-11-17"),
                ),
            )
        show(actions)
        compose.onNode(hasText("Pooštri lakat režim")).assertExists()
        tag("problem_rom_limited").performScrollTo().performClick()
        tag(PROBLEM_LIMIT_TAG).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(ProblemReport.Limitation(rom = RomStatus.LIMITED), actions.reports.single().first)
        compose.onNode(hasText("L2 → L1", substring = true)).assertExists()
        compose.onNode(hasText("je preračunat", substring = true)).assertExists()
    }

    @Test
    fun `stop se resava tek sutradan, uz potvrdu`() {
        val actions = FakeActions(state(listOf(todayEvent.copy(localDate = today.minusDays(1), canResolve = true))))
        show(actions)
        tag(PROBLEM_RESOLVE_TAG).performScrollTo().performClick()
        compose.onNode(hasText("Da, prošli su")).performClick()
        compose.waitForIdle()
        assertEquals(listOf(1L), actions.resolved)
        assertTrue(compose.onAllNodes(hasTestTag(PROBLEM_EVENT_TAG)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `fontScale 2 mete od 48dp, glavno dugme 56dp i bez horizontalnog skrola na 360dp`() {
        show(FakeActions(state(listOf(todayEvent))), fontScale = 2f)
        tag(PROBLEM_STOP_TAG).performScrollTo().assertHeightIsAtLeast(56.dp)
        tag(PROBLEM_LIMIT_TAG).performScrollTo().assertHeightIsAtLeast(56.dp)
        tag(problemSymptomTag(SafetySymptom.NIGHT_PAIN)).performScrollTo().assertHeightIsAtLeast(48.dp)
        tag("problem_function_mild").performScrollTo().assertHeightIsAtLeast(48.dp)
        val root = compose.onNodeWithTag(PROBLEM_SCREEN_TAG).fetchSemanticsNode().boundsInRoot
        val nodes = compose.onAllNodes(SemanticsMatcher("svi") { true }, useUnmergedTree = true).fetchSemanticsNodes()
        for (node in nodes) {
            assertTrue("izlazi van ekrana: ${node.texts()}", node.boundsInRoot.right <= root.right + 1f)
        }
    }

    @Test
    fun `TalkBack izbor nosi stanje recima, prekidac ima tekst`() {
        show(FakeActions(state()))
        tag("problem_rom_full").performScrollTo().performClick()
        compose.waitForIdle()
        val selected = tag("problem_rom_full").fetchSemanticsNode()
        assertEquals("izabrano", selected.config.getOrNull(SemanticsProperties.StateDescription))
        val other = tag("problem_rom_limited").fetchSemanticsNode()
        assertEquals("nije izabrano", other.config.getOrNull(SemanticsProperties.StateDescription))
        compose.onNode(hasText("Oštar bol")).assertExists()
    }
}
