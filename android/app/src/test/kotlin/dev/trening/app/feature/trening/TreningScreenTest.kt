package dev.trening.app.feature.trening

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.domain.IdempotencyKeys
import dev.trening.app.feature.backup.InMemoryPreferencesStore
import dev.trening.app.testing.UI_WAIT_MS
import dev.trening.app.time.FakeAppClock
import dev.trening.app.timer.logic.Moment
import dev.trening.app.timer.service.TimerController
import dev.trening.data.db.SetPerformance
import dev.trening.data.db.TreningDatabase
import dev.trening.data.prefs.AppPreferences
import dev.trening.designsystem.component.TG_CONFIRM_BUTTON_TAG
import dev.trening.designsystem.component.TG_STEPPER_PLUS_TAG
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.RehabKind
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SkipReason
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
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TreningScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var database: TreningDatabase
    private val events = mutableListOf<SetChecked>()
    private var safetyStops = 0
    private var postWorkouts = 0
    private var backs = 0
    private val date = TreningFixture.date

    @Before
    fun setUp() {
        database = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
        runBlocking { TreningFixture.insert(database) }
    }

    @After
    fun tearDown() {
        // Prvo se ekran gasi (ViewModel otkazuje upite), tek onda se baza zatvara.
        compose.activityRule.scenario.close()
        database.close()
    }

    private fun hostContent(
        fontScale: Float = 1f,
        day: LocalDate = date,
    ): @Composable () -> Unit {
        // Ovi testovi proveravaju unos serija. TreningTimerTest proverava i modalni prikaz tajmera.
        val controller =
            TimerController(AppPreferences(InMemoryPreferencesStore()), { Moment(0, 0) }) {
                error("Servis tajmera nije dostupan u testu unosa serija")
            }
        val app =
            AppContainer(
                ApplicationProvider.getApplicationContext(),
                clock = FakeAppClock(),
                controllerOverride = controller,
            )
        val dependencies = TreningDependencies(app, SessionContainer(database)) { events += it }
        return {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TgTheme {
                    TreningScreen(
                        route = Trening(day),
                        dependencies = dependencies,
                        title = "Trening",
                        onBack = { backs++ },
                        onSafetyStop = { safetyStops++ },
                        onPostWorkout = { postWorkouts++ },
                    )
                }
            }
        }
    }

    private fun show(
        fontScale: Float = 1f,
        day: LocalDate = date,
    ) = compose.setContent(hostContent(fontScale, day))

    /** Ceka stanje koje stize iz pozadinskih niti (Room): glavna petlja se prazni izmedju provera. */
    private fun waitFor(
        description: String,
        condition: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + UI_WAIT_MS
        while (!condition()) {
            compose.waitForIdle()
            if (condition()) break
            check(System.currentTimeMillis() < deadline) { "Isteklo vreme: $description" }
            Thread.sleep(20)
        }
    }

    private fun waitForText(
        text: String,
        substring: Boolean = false,
    ) = waitFor("tekst $text") { compose.onAllNodes(hasText(text, substring)).fetchSemanticsNodes().isNotEmpty() }

    private fun stateIs(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)

    private fun square(
        key: ItemKey,
        index: Int,
    ) = compose.onNodeWithTag(treningSquareTag(key.block, key.item, index))

    private fun waitForSquare(
        key: ItemKey,
        index: Int,
        state: String,
    ) = waitFor("${key.block}:${key.item}:$index $state") {
        compose
            .onAllNodes(hasTestTag(treningSquareTag(key.block, key.item, index)) and stateIs(state))
            .fetchSemanticsNodes()
            .isNotEmpty()
    }

    private fun tap(
        key: ItemKey,
        index: Int,
    ) {
        square(key, index).performScrollTo().performClick()
    }

    private val sessions get() = database.sessionDao()

    private fun session() = runBlocking { sessions.sessionOn(date) }

    private fun logs() = runBlocking { session()?.let { sessions.setLogsOfSession(it.id) }.orEmpty() }

    private fun stepperPlus() =
        compose.onNode(hasTestTag(TG_STEPPER_PLUS_TAG) and !hasAnyAncestor(hasTestTag(TRENING_PENALTY_TAG)))

    @Test
    fun `stavke po redosledu sa ciljem, RIR-om, gumom i uputstvom, ABS i rehab se vide`() {
        show()
        waitForText("Gornji deo tela")
        waitForText("Urađeno 0 od ${TreningFixture.REQUIRED_SETS} serija")
        // D237: jedna vežba po ekranu; zgib je prva stranica, sklek druga (redosled stavki ostaje).
        compose.onNodeWithText("Vežba 1 od ${TreningFixture.PAGES}").assertIsDisplayed()
        for (text in listOf("Zgib", "Ciljni RIR: 2", "Planirano")) {
            compose.onNodeWithText(text).performScrollTo().assertIsDisplayed()
        }
        assertTrue(compose.onAllNodesWithText("Sklek").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Serije").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("Pauza: 90s", substring = true).fetchSemanticsNodes().isNotEmpty())
        // Sledeca serija je "aktivna", ostale nisu urađene (nije samo boja: stanje se cita kao tekst).
        square(TreningFixture.pullups, 0).assert(stateIs("Serija 1, aktivna"))
        square(TreningFixture.pullups, 1).assert(stateIs("Serija 2, nije urađeno"))
        compose.onNodeWithTag(TRENING_PAGE_NEXT_TAG).performClick()
        waitForText("Vežba 2 od ${TreningFixture.PAGES}")
        for (text in listOf("Sklek", "Guma: plava", "Lagano spusti prsa do poda.")) {
            compose.onNodeWithText(text).performScrollTo().assertIsDisplayed()
        }
        compose.goToPage(TreningFixture.holds)
        square(TreningFixture.holds, 3).performScrollTo().assert(stateIs("Serija 2, deo 2, nije urađeno"))
        compose.goToPage(TreningFixture.abs)
        compose.onNodeWithText("ABS 1").performScrollTo().assertIsDisplayed()
        compose.goToBlockPage(TreningFixture.REHAB_BLOCK)
        compose.onNodeWithText("Rehab podlaktice").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `sve vezbe su u spisku po redosledu, sa stanjem recju`() {
        show()
        waitForText("Zgib")
        compose.onNodeWithTag(TRENING_PAGES_TAG).performScrollTo().performClick()
        waitFor("spisak stranica") {
            compose.onAllNodes(hasTestTag(treningPageTag(0, 0))).fetchSemanticsNodes().isNotEmpty()
        }
        val tags =
            listOf(
                treningPageTag(0, 0),
                treningPageTag(0, 1),
                treningPageTag(1),
                treningPageTag(2),
                treningPageTag(3),
                treningPageTag(4),
                treningPageTag(5),
                treningPageTag(TreningFixture.REHAB_BLOCK),
            )
        assertEquals(TreningFixture.PAGES, tags.size)
        val tops =
            tags.map {
                compose
                    .onNodeWithTag(it)
                    .fetchSemanticsNode()
                    .positionInRoot.y
            }
        assertEquals("stranice po redosledu: $tops", tops.sorted(), tops)
        compose.onNodeWithTag(treningPageTag(0, 0)).assert(hasText("1. Zgib (sada)", substring = true))
        compose.onNodeWithTag(treningPageTag(0, 1)).assert(hasText("Nije počelo", substring = true))
        compose.onNodeWithTag(treningPageTag(0, 1)).performClick()
        waitForText("Vežba 2 od ${TreningFixture.PAGES}")
    }

    @Test
    fun `jedan tap cekira seriju, pokrece trening i pomera aktivnu seriju`() {
        show()
        waitForText("Zgib")
        tap(TreningFixture.pullups, 0)
        waitForSquare(TreningFixture.pullups, 0, "Serija 1, urađeno")
        waitForText("Urađeno 1 od ${TreningFixture.REQUIRED_SETS} serija")
        compose.onNodeWithText("U toku").assertExists()
        square(TreningFixture.pullups, 1).assert(stateIs("Serija 2, aktivna"))
        assertEquals(SessionStatus.IN_PROGRESS, session()?.status)
        val log = logs().single()
        assertEquals(5, log.targetReps)
        assertNull(log.actualReps)
        assertEquals(1, events.size)
        assertFalse(events.single().edit)
        assertEquals(0, events.single().setIndex)
    }

    @Test
    fun `dupli tap pravi tacno jedan red i jedan pocetak sesije`() {
        show()
        waitForText("Zgib")
        square(TreningFixture.pullups, 0).performScrollTo().performClick().performClick()
        waitForSquare(TreningFixture.pullups, 0, "Serija 1, urađeno")
        compose.waitForIdle()
        square(TreningFixture.pullups, 0).performClick()
        compose.waitForIdle()
        assertEquals(1, logs().size)
        val session = checkNotNull(session())
        assertEquals(
            listOf("in_progress"),
            runBlocking { database.auditDao().stateTransitionsFor(AuditEntity.SESSION, session.id) }.map { it.toState },
        )
        assertEquals(1, events.size)
    }

    @Test
    fun `dugi pritisak menja stvarni broj, izmena je oznacena kao izmena`() {
        show()
        waitForText("Zgib")
        tap(TreningFixture.pullups, 0)
        waitForSquare(TreningFixture.pullups, 0, "Serija 1, urađeno")
        square(TreningFixture.pullups, 0).performTouchInput { longClick() }
        waitForText("Zgib: serija 1")
        waitForText("Cilj: 5 ponavljanja")
        stepperPlus().performClick().performClick()
        compose.onNodeWithText("Sačuvaj broj").performClick()
        waitFor("stvarni broj upisan") { logs().singleOrNull()?.actualReps == 7 }
        val log = logs().single()
        assertEquals(7, log.actualReps)
        assertEquals(5, log.targetReps)
        waitFor("izmena prijavljena") { events.size == 2 }
        assertTrue(events[1].edit)
        assertEquals(SessionStatus.IN_PROGRESS, session()?.status)
    }

    @Test
    fun `vremenska serija se menja u sekundama`() {
        show()
        waitForText("Zgib")
        compose.goToPage(TreningFixture.wallSit)
        square(TreningFixture.wallSit, 0).performScrollTo().performTouchInput { longClick() }
        waitForText("Cilj: 30 sekundi")
        stepperPlus().performClick()
        compose.onNodeWithText("Čekiraj sa ovim brojem").performClick()
        waitForSquare(TreningFixture.wallSit, 0, "Serija 1, urađeno")
        assertEquals(35, logs().single().actualDurationSec)
        assertNull(logs().single().actualReps)
    }

    @Test
    fun `preskakanje serije traži razlog i bez razloga ne upisuje nista`() {
        show()
        waitForText("Zgib")
        compose.onAllNodesWithText("Opcije")[0].performScrollTo().performClick()
        compose.onNodeWithText("Ne mogu ovu seriju").performClick()
        waitForText("Zašto preskačeš?")
        compose.waitForIdle()
        assertTrue(logs().isEmpty())
        assertNull(session())
        compose.onNodeWithText("Umor").performClick()
        waitForSquare(TreningFixture.pullups, 0, "Serija 1, preskočeno")
        val log = logs().single()
        assertFalse(log.done)
        assertEquals(SkipReason.FATIGUE, log.skipReason)
        // Preskocena serija ne pokrece trening i ne racuna se kao uradjena.
        assertEquals(SessionStatus.PLANNED, session()?.status)
        compose.onNodeWithText("Urađeno 0 od ${TreningFixture.REQUIRED_SETS} serija").assertExists()
    }

    @Test
    fun `preskakanje vezbe preskace sve preostale serije uz isti razlog`() {
        show()
        waitForText("Zgib")
        tap(TreningFixture.pullups, 0)
        waitForSquare(TreningFixture.pullups, 0, "Serija 1, urađeno")
        compose.onAllNodesWithText("Opcije")[0].performScrollTo().performClick()
        compose.onNodeWithText("Preskoči vežbu").performClick()
        compose.onNodeWithText("Nema opreme").performClick()
        // D237: posle preskakanja ekran prelazi na sledeću vežbu; preskočene serije se vide na stranici zgiba.
        waitFor("vežba preskočena") { logs().size == 3 }
        compose.goToPage(TreningFixture.pullups)
        waitForSquare(TreningFixture.pullups, 2, "Serija 3, preskočeno")
        assertEquals(listOf(true, false, false), logs().map { it.done })
        assertEquals(listOf(null, SkipReason.EQUIPMENT, SkipReason.EQUIPMENT), logs().map { it.skipReason })
        assertEquals(SessionStatus.IN_PROGRESS, session()?.status)
    }

    @Test
    fun `preskakanje dana traži razlog, bez njega nema sesije`() {
        show()
        waitForText("Zgib")
        compose.onNodeWithTag(TRENING_SKIP_DAY_TAG).performClick()
        waitForText("Zašto preskačeš ceo dan?")
        compose.waitForIdle()
        assertNull(session())
        compose.onNodeWithText("Drugo").performClick()
        waitForText("Dan je preskočen")
        compose.onNodeWithText("Razlog: Drugo").assertExists()
        val session = checkNotNull(session())
        assertEquals(SessionStatus.SKIPPED, session.status)
        assertEquals(SkipReason.OTHER, session.skipReason)
        assertTrue(compose.onAllNodes(hasTestTag(TRENING_FINISH_TAG)).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Gotovo").assertExists()
    }

    @Test
    fun `zavrsetak sa neuradjenim serijama trazi potvrdu i daje delimican dan`() {
        show()
        waitForText("Zgib")
        tap(TreningFixture.pullups, 0)
        waitForSquare(TreningFixture.pullups, 0, "Serija 1, urađeno")
        tap(TreningFixture.pullups, 1)
        waitForSquare(TreningFixture.pullups, 1, "Serija 2, urađeno")
        compose.onNodeWithTag(TRENING_FINISH_TAG).performClick()
        waitForText("Urađeno je 2 od ${TreningFixture.REQUIRED_SETS} serija", substring = true)
        assertEquals(SessionStatus.IN_PROGRESS, session()?.status)
        compose.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).performClick()
        waitForText("Trening je zatvoren")
        compose.onNodeWithText("Delimično").assertExists()
        assertEquals(SessionStatus.PARTIAL, session()?.status)
        compose.onNodeWithTag(TRENING_POST_WORKOUT_TAG).assertExists().performClick()
        assertEquals(1, postWorkouts)
        // Zatvoren trening: kvadratici vise ne primaju tap.
        compose.goToPage(TreningFixture.pushups)
        square(TreningFixture.pushups, 0).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(2, logs().size)
    }

    @Test
    fun `poslednja serija zatvara dan kao zavrsen bez dodatne akcije`() {
        val app = FakeAppClock()
        val repository = TreningRepository(SessionContainer(database), app)
        runBlocking {
            val keys =
                listOf(
                    TreningFixture.pullups to 3,
                    TreningFixture.pushups to 3,
                    TreningFixture.holds to 4,
                    TreningFixture.mainPenalty to 3,
                    TreningFixture.emom to 3,
                    TreningFixture.abs to 2,
                    TreningFixture.wallSit to 1,
                )
            for ((key, count) in keys) {
                for (index in 0 until count) {
                    val current = checkNotNull(repository.load(date))
                    repository.record(current, checkNotNull(current.item(key)).id, index, SetPerformance())
                }
            }
        }
        show()
        waitForText("Urađeno ${TreningFixture.REQUIRED_SETS - 1} od ${TreningFixture.REQUIRED_SETS} serija")
        tap(TreningFixture.wallSit, 1)
        waitForText("Trening je zatvoren")
        compose.onNodeWithText("Završeno").assertExists()
        assertEquals(SessionStatus.COMPLETED, session()?.status)
        compose
            .onNodeWithText("Urađeno ${TreningFixture.REQUIRED_SETS} od ${TreningFixture.REQUIRED_SETS} serija")
            .assertExists()
    }

    @Test
    fun `kaznene serije se broje brojacem i ne ulaze u status dana`() {
        show()
        waitForText("Zgib")
        compose.goToPage(TreningFixture.penalty)
        val plus = compose.onNode(hasTestTag(TG_STEPPER_PLUS_TAG) and hasAnyAncestor(hasTestTag(TRENING_PENALTY_TAG)))
        plus.performScrollTo().performClick()
        waitForText("Kaznene serije: 1 od najviše 3")
        plus.performClick()
        waitForText("Kaznene serije: 2 od najviše 3")
        compose
            .onNode(
                hasTestTag("tg_stepper_minus") and hasAnyAncestor(hasTestTag(TRENING_PENALTY_TAG)),
            ).performClick()
        waitForText("Kaznene serije: 1 od najviše 3")
        // Brojac ne pravi nove redove po koraku unazad: red ostaje, sa `done = 0` i razlogom "drugo".
        assertEquals(listOf(true, false), logs().map { it.done })
        compose.onNodeWithText("Urađeno 0 od ${TreningFixture.REQUIRED_SETS} serija").assertExists()
    }

    @Test
    fun `rehab tekst se oznacava, doza je neobavezna`() {
        show()
        waitForText("Zgib")
        compose.goToBlockPage(TreningFixture.REHAB_BLOCK)
        compose.onNodeWithTag(TRENING_REHAB_TOGGLE_TAG).performScrollTo().performClick()
        waitFor("rehab oznacen") { runBlocking { database.sessionDao().rehabLogsOn(date) }.any { it.done } }
        val marked = runBlocking { database.sessionDao().rehabLogsOn(date) }.single()
        assertEquals(RehabKind.REHAB, marked.kind)
        assertNull(marked.minutes)
        assertNull(marked.doseNote)
        assertNull(session())
        compose.onNodeWithTag(TRENING_REHAB_DOSE_TAG).performScrollTo().performClick()
        waitForText("Doza: Rehab podlaktice")
        stepperPlus().performClick().performClick().performClick()
        compose.onNodeWithText("Sačuvaj dozu").performClick()
        waitForText("Uneto trajanje: 3 min")
        val saved = runBlocking { database.sessionDao().rehabLogsOn(date) }.single()
        assertEquals(marked.id, saved.id)
        assertEquals(3, saved.minutes)
        assertTrue(saved.done)
    }

    @Test
    fun `bezbednosni stop je uvek vidljiv i vodi na prijavu problema`() {
        show()
        compose.onNodeWithTag(TRENING_SAFETY_TAG).assertIsDisplayed().performClick()
        assertEquals(1, safetyStops)
        waitForText("Zgib")
        compose.onNodeWithTag(TRENING_SAFETY_TAG).assertIsDisplayed()
        compose.onAllNodesWithText("Opcije")[0].performScrollTo().performClick()
        compose.onNodeWithText("Prijavi bol").performClick()
        assertEquals(2, safetyStops)
    }

    @Test
    fun `dan bez plana nudi povratak i stop`() {
        show(day = date.plusDays(30))
        waitForText("Nema treninga za ovaj dan")
        compose.onNodeWithTag(TRENING_SAFETY_TAG).assertIsDisplayed()
        compose.onNodeWithText("Nazad").performClick()
        assertEquals(1, backs)
    }

    @Test
    fun `dan odmora nema serija i ima samo povratak`() {
        show(day = TreningFixture.restDate)
        waitForText("Odmor")
        compose.onNodeWithText("Dan odmora: nema serija za čekiranje.").assertExists()
        compose.onNodeWithText("Gotovo").assertExists()
    }

    private fun waitForPage(number: Int) = waitForText("Vežba $number od ${TreningFixture.PAGES}")

    @Test
    fun `posle poslednje serije vezbe ekran sam prelazi na sledecu vezbu`() {
        show()
        waitForPage(1)
        for (index in 0 until 2) {
            tap(TreningFixture.pullups, index)
            waitForSquare(TreningFixture.pullups, index, "Serija ${index + 1}, urađeno")
        }
        compose.onNodeWithText("Vežba 1 od ${TreningFixture.PAGES}").assertExists()
        // Poslednja serija zgiba: sledeći korak je sklek, pa ekran prelazi na njega.
        tap(TreningFixture.pullups, 2)
        waitForPage(2)
        waitFor("zgib urađen") { logs().count { it.done } == 3 }
        square(TreningFixture.pushups, 0).assert(stateIs("Serija 1, aktivna"))
    }

    @Test
    fun `rucno izabrana stranica ostaje, a povratak na aktivnu opet prati sledeci korak`() {
        show()
        waitForPage(1)
        // Korisnik sam ide na TH/BH i tamo završi sve serije: zgib je i dalje sledeći korak, ekran ostaje.
        compose.goToPage(TreningFixture.holds)
        waitForPage(3)
        for (index in 0 until 4) {
            tap(TreningFixture.holds, index)
            waitForSquare(TreningFixture.holds, index, "Serija ${index / 2 + 1}, deo ${index % 2 + 1}, urađeno")
        }
        compose.waitForIdle()
        compose.onNodeWithText("Vežba 3 od ${TreningFixture.PAGES}").assertExists()
        // Nazad na zgib: posle njegove poslednje serije ekran prelazi dalje.
        compose.onNodeWithTag(TRENING_PAGE_PREV_TAG).performClick()
        compose.onNodeWithTag(TRENING_PAGE_PREV_TAG).performClick()
        waitForPage(1)
        for (index in 0 until 3) tap(TreningFixture.pullups, index)
        waitFor("zgib urađen") { logs().count { it.done } == 7 }
        waitForPage(2)
    }

    @Test
    fun `prevlacenje menja stranicu, a granice se postuju`() {
        show()
        waitForPage(1)
        compose.onNodeWithTag(TRENING_PAGE_PREV_TAG).assertIsNotEnabled()
        compose.onNodeWithTag(TRENING_PAGE_CONTENT_TAG).performTouchInput { swipeRight() }
        compose.waitForIdle()
        compose.onNodeWithText("Vežba 1 od ${TreningFixture.PAGES}").assertExists()
        compose.onNodeWithTag(TRENING_PAGE_CONTENT_TAG).performTouchInput { swipeLeft() }
        waitForPage(2)
        compose.onNodeWithText("Sklek").assertIsDisplayed()
        compose.onNodeWithTag(TRENING_PAGE_CONTENT_TAG).performTouchInput { swipeRight() }
        waitForPage(1)
        // Tap na kvadratić ne menja stranicu i samo štiklira (ništa ne briše).
        tap(TreningFixture.pullups, 0)
        waitForSquare(TreningFixture.pullups, 0, "Serija 1, urađeno")
        square(TreningFixture.pullups, 0).performClick()
        compose.waitForIdle()
        assertEquals(1, logs().size)
        compose.onNodeWithText("Vežba 1 od ${TreningFixture.PAGES}").assertExists()
    }

    @Test
    fun `stop je vidljiv i bez potvrde na svakoj stranici`() {
        show()
        waitForPage(1)
        for (number in 1..TreningFixture.PAGES) {
            waitForPage(number)
            compose
                .onNodeWithTag(TRENING_SAFETY_TAG)
                .assertIsDisplayed()
                .assertHeightIsAtLeast(56.dp)
                .performClick()
            assertEquals(number, safetyStops)
            if (number < TreningFixture.PAGES) compose.onNodeWithTag(TRENING_PAGE_NEXT_TAG).performClick()
        }
        compose.onNodeWithTag(TRENING_PAGE_NEXT_TAG).assertIsNotEnabled()
    }

    @Test
    fun `kontrole su najmanje 56dp i bez preloma na fontScale 2, TalkBack cita stanje`() {
        show(fontScale = 2f)
        waitForText("Zgib")
        compose.onAllNodes(hasContentDescription("Opcije za Zgib"))[0].assertExists()
        compose.onNodeWithTag(TRENING_SAFETY_TAG).assertIsDisplayed().assertHeightIsAtLeast(56.dp)
        compose.onNodeWithTag(TRENING_SKIP_DAY_TAG).assertHeightIsAtLeast(56.dp)
        compose.onNodeWithTag(TRENING_PAGE_NEXT_TAG).performScrollTo().assertHeightIsAtLeast(56.dp)
        compose.onNodeWithTag(TRENING_PAGE_PREV_TAG).performScrollTo().assertHeightIsAtLeast(56.dp)
        assertNoClipping()
        val keys =
            listOf(
                TreningFixture.pullups,
                TreningFixture.pushups,
                TreningFixture.holds,
                TreningFixture.emom,
                TreningFixture.abs,
                TreningFixture.wallSit,
            )
        for (key in keys) {
            compose.goToPage(key)
            // Na velikom fontu vežba i kvadratići su dostupni skrolom i vide se ispod zakačenog stopa.
            val node = square(key, 0).performScrollTo().assertIsDisplayed()
            node.assertWidthIsAtLeast(56.dp).assertHeightIsAtLeast(56.dp)
            node.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription))
            compose.onNodeWithTag(TRENING_SAFETY_TAG).assertIsDisplayed()
            assertNoClipping()
        }
        compose.goToBlockPage(TreningFixture.REHAB_BLOCK)
        compose.onNodeWithTag(TRENING_REHAB_TOGGLE_TAG).performScrollTo().assertHeightIsAtLeast(56.dp)
        assertNoClipping()
        // Spisak "Sve vežbe": redovi su mete od 56dp, tekst nije odsečen.
        compose
            .onNodeWithTag(TRENING_PAGES_TAG)
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        waitFor("spisak stranica") {
            compose.onAllNodes(hasTestTag(treningPageTag(0, 0))).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag(treningPageTag(0, 0)).assertHeightIsAtLeast(56.dp)
        assertNoClipping()
    }

    /** Nema horizontalnog skrola i nijedan tekst nije odsecen ili van sirine ekrana. */
    private fun assertNoClipping() {
        assertTrue(
            compose
                .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
                .fetchSemanticsNodes()
                .isEmpty(),
        )
        val width =
            compose
                .onNodeWithTag(TRENING_SCREEN_TAG)
                .fetchSemanticsNode()
                .size.width
        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .forEach { node ->
                val results = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
                results.forEach { assertFalse(it.layoutInput.text.text, it.didOverflowHeight) }
                assertTrue("tekst van sirine: ${node.boundsInRoot}", node.boundsInRoot.right <= width + 1f)
            }
    }

    @Test
    fun `novi proces vidi isto stanje iz baze`() {
        show()
        waitForText("Zgib")
        tap(TreningFixture.pullups, 0)
        waitForSquare(TreningFixture.pullups, 0, "Serija 1, urađeno")
        square(TreningFixture.pullups, 0).performTouchInput { longClick() }
        waitForText("Zgib: serija 1")
        stepperPlus().performClick()
        compose.onNodeWithText("Sačuvaj broj").performClick()
        waitFor("stvarni broj upisan") { logs().singleOrNull()?.actualReps == 6 }
        waitFor("izmena prijavljena") { events.size == 2 }
        // Proces umire: Activity i svi ViewModel-i nestaju, ostaje samo baza.
        compose.activityRule.scenario.close()
        val reborn = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            reborn.onActivity { it.setContent(content = hostContent()) }
            waitFor("stanje vraceno") {
                compose
                    .onAllNodes(
                        hasTestTag(treningSquareTag(0, 0, 0)) and stateIs("Serija 1, urađeno"),
                    ).fetchSemanticsNodes()
                    .isNotEmpty()
            }
            compose.onNodeWithText("Urađeno 1 od ${TreningFixture.REQUIRED_SETS} serija").assertExists()
            compose.onNodeWithText("U toku").assertExists()
            square(TreningFixture.pullups, 0).assert(hasText("6"))
            square(TreningFixture.pullups, 1).assert(stateIs("Serija 2, aktivna"))
            assertEquals(6, logs().single().actualReps)
        } finally {
            reborn.close()
        }
    }
}
