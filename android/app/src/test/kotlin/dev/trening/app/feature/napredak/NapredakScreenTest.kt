package dev.trening.app.feature.napredak

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.plan.PlanScreenFixture
import dev.trening.app.time.FakeAppClock
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.InjuryStateEntity
import dev.trening.data.db.entity.PainLogEntity
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.data.db.entity.TrainingProfileEntity
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.InjuryActivationSource
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.Side
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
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

/**
 * Napredak iz sačuvanih zapisa (T066, AT22): baseline / adjusted / actual, rezultati po protokolu bez rekorda iz
 * procene, training max odvojeno, bol i dodatne vežbe; sve na 360dp i `fontScale` 2.0 bez horizontalnog skrola.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NapredakScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var database: TreningDatabase
    private val now = Instant.parse("2026-11-20T10:00:00Z")

    @Before
    fun setUp() {
        database = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
    }

    @After
    fun tearDown() {
        compose.activityRule.scenario.close()
        database.close()
    }

    private fun show(
        session: SessionContainer = SessionContainer(database),
        today: LocalDate = LocalDate.parse("2026-11-30"),
        onOpenHistory: () -> Unit = {},
        onOpenElbow: () -> Unit = {},
    ) {
        val app = AppContainer(ApplicationProvider.getApplicationContext(), clock = FakeAppClock())
        val dependencies = NapredakDependencies(app, session) { today }
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                TgTheme {
                    NapredakScreen(
                        dependencies = dependencies,
                        title = "Napredak",
                        onOpenHistory = onOpenHistory,
                        onOpenElbow = onOpenElbow,
                    )
                }
            }
        }
    }

    private fun waitForText(text: String) {
        compose.waitUntil(
            WAIT_MS,
        ) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun assertNoText(text: String) = compose.onAllNodes(hasText(text, substring = true)).assertCountEquals(0)

    private fun assertNoHorizontalScroll() =
        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .assertCountEquals(0)

    private fun lockedBattery(
        cycle: Long,
        kind: TestBatteryKind,
        start: LocalDate,
        observation: (Long) -> TestObservationEntity,
    ) = runBlocking {
        val tests = database.testDao()
        val battery =
            tests.insertTestBattery(
                TestBatteryEntity(
                    cycleId = cycle,
                    kind = kind,
                    status = TestBatteryStatus.IN_PROGRESS,
                    startDate = start,
                    endDate = start.plusDays(6),
                    createdAt = now,
                ),
            )
        tests.insertTestObservation(observation(battery))
        tests.updateBatteryState(battery, 1, TestBatteryStatus.LOCKED, now)
    }

    private fun observation(
        battery: Long,
        code: TestCode = TestCode.Z,
        reps: Int? = 10,
        level: Int? = null,
        rir: Int? = null,
        method: TestProtocol = TestProtocol.MAX,
        conditions: String = "cond-1",
    ) = TestObservationEntity(
        batteryId = battery,
        testCode = code,
        protocolCode = method.code,
        protocolVersion = 1,
        exerciseCode = "zgib",
        method = method,
        resultStatus = TestResultStatus.OBSERVED,
        observedReps = reps,
        observedLevel = level,
        reportedRir = rir,
        estimatedMax = if (reps != null && rir != null) reps + rir else null,
        conditionsHash = conditions,
        comparability = TestComparability.UNKNOWN,
        observedAt = now,
        createdAt = now,
        updatedAt = now,
    )

    @Test
    fun praznaBazaPokazujePrazanEkran() {
        show()
        waitForText("Još nema podataka za napredak")
        compose.onNodeWithText("Napredak").assertIsDisplayed()
        assertNoHorizontalScroll()
    }

    @Test
    fun istorijaSeOtvaraIzNapretka() {
        var opened = false
        show(onOpenHistory = { opened = true })
        waitForText("Još nema podataka za napredak")
        compose.onNodeWithText("Istorija ciklusa").assertIsDisplayed().performClick()
        assertTrue(opened)
    }

    @Test
    fun neuspehCitanjaPokazujeGreskuIPonovniPokusaj() {
        show(session = SessionContainer())
        waitForText("Napredak se nije učitao")
        compose.onNodeWithText("Pokušaj ponovo").assertIsDisplayed().performClick()
        waitForText("Napredak se nije učitao")
    }

    @Test
    fun at22PocetnoPrilagodjenoIUradjenoSuOdvojeniAKorekcijaNijeNeuspeh() {
        runBlocking { PlanScreenFixture.insert(database) }
        show()
        waitForText("Nedelja 1 · Trening")
        for (label in listOf("Početno:", "Prilagođeno:", "Urađeno:")) waitForText(label)
        compose.onNodeWithText("Potisak").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Vuča").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Plan prilagođen").performScrollTo().assertIsDisplayed()
        compose
            .onNode(
                hasText("Namerno smanjenje nije neuspeh", substring = true),
            ).performScrollTo()
            .assertIsDisplayed()
        assertNoText("propušteno")
        assertNoHorizontalScroll()
    }

    @Test
    fun rekordNikadNijeProcenaITrainingMaxJeOdvojen() {
        val cycle = runBlocking { PlanScreenFixture.insert(database) }
        lockedBattery(cycle, TestBatteryKind.INITIAL, LocalDate.parse("2026-11-09")) {
            observation(it, reps = 10, rir = 3)
        }
        lockedBattery(cycle, TestBatteryKind.RETEST, LocalDate.parse("2026-11-23")) {
            observation(it, reps = 12, rir = 5)
        }
        show()
        waitForText("Najbolje izvedeno: 12 pon.")
        compose.onNodeWithText("Rezultati (pon.): 10 → 12").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Procena (nije rekord, nije izmereno): 17 pon.").performScrollTo().assertIsDisplayed()
        assertNoText("Najbolje izvedeno: 17")
        assertNoText("Najbolje izvedeno: 13")
        compose.onNodeWithText("Training max", substring = false).performScrollTo().assertIsDisplayed()
        assertNoHorizontalScroll()
    }

    @Test
    fun razliciteProtokoleIBeepIntervaleNeSabira() {
        val cycle = runBlocking { PlanScreenFixture.insert(database) }
        lockedBattery(cycle, TestBatteryKind.INITIAL, LocalDate.parse("2026-11-09")) {
            observation(it, TestCode.Z, reps = 10)
        }
        lockedBattery(cycle, TestBatteryKind.INITIAL, LocalDate.parse("2026-11-10")) {
            observation(it, TestCode.BEEP_Z, reps = null, level = 9, method = TestProtocol.BEEP)
        }
        lockedBattery(cycle, TestBatteryKind.INITIAL, LocalDate.parse("2026-11-11")) {
            observation(it, TestCode.BEEP_S, reps = null, level = 14, method = TestProtocol.BEEP)
        }
        show()
        waitForText("Najbolje izvedeno: 10 pon.")
        compose.onNodeWithText("Beep zgib · interval 60 s").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Najbolje izvedeno: 9 nivo").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Beep sklek · interval 30 s").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Najbolje izvedeno: 14 nivo").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun bolSePokazujeBezPredvidjanjaOporavka() {
        val cycle = runBlocking { PlanScreenFixture.insert(database) }
        runBlocking {
            val injury = database.injuryDao()
            for ((date, score) in listOf("2026-11-17" to 5, "2026-11-24" to 3)) {
                injury.insertPainLog(
                    PainLogEntity(
                        referenceDate = LocalDate.parse(date),
                        moment = PainMoment.TOKOM,
                        region = BodyRegion.ELBOW,
                        side = Side.DESNI,
                        location = PainLocation.SPOLJA,
                        score = score,
                        loggedAt = now,
                        updatedAt = now,
                    ),
                )
            }
        }
        assertTrue(cycle > 0)
        show()
        waitForText("Bol: lakat")
        compose.onNodeWithText("Poslednji unos: 3 od 10", substring = true).performScrollTo().assertIsDisplayed()
        compose
            .onNodeWithText(
                "najjači bol je manji (5 → 3 od 10)",
                substring = true,
            ).performScrollTo()
            .assertIsDisplayed()
        assertNoText("izlečen")
        assertNoHorizontalScroll()
    }

    private fun elbowInjury(
        status: InjuryStatus,
        withProfile: Boolean = true,
    ) {
        runBlocking {
            if (withProfile) {
                database.profileDao().insertTrainingProfile(TrainingProfileEntity(createdAt = now, updatedAt = now))
            }
            database.injuryDao().insertInjuryState(
                InjuryStateEntity(
                    region = BodyRegion.ELBOW,
                    status = status,
                    activationSource = InjuryActivationSource.REPORT_PROBLEM,
                    activatedOn = LocalDate.parse("2026-11-20"),
                    activatedAt = now,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
    }

    /** D243: prijava problema pre završenog wizard-a uključuje lakat; ulaz u Lakat postoji i bez profila. */
    @Test
    fun karticaLakatPostojiIBezProfilaTreninga() {
        elbowInjury(InjuryStatus.ACTIVE, withProfile = false)
        show()
        waitForText("Otvori Lakat")
        compose.onNodeWithTag(NAPREDAK_ELBOW_TAG).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun karticaLakatPostojiUzAktivanLakatIOtvaraGa() {
        elbowInjury(InjuryStatus.ACTIVE)
        var opened = false
        show(onOpenElbow = { opened = true })
        waitForText("Otvori Lakat")
        compose
            .onNodeWithTag(NAPREDAK_ELBOW_TAG)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertTrue(opened)
        assertNoHorizontalScroll()
    }

    @Test
    fun pauziranLakatRezimNemaKarticuLakat() {
        elbowInjury(InjuryStatus.PAUSED)
        show()
        waitForText("Još nema podataka za napredak")
        compose.waitForIdle()
        compose.onAllNodes(hasTestTag(NAPREDAK_ELBOW_TAG)).assertCountEquals(0)
    }

    @Test
    fun grafikPostojiSamoZaUporedivRezultat() {
        val cycle = runBlocking { PlanScreenFixture.insert(database) }
        lockedBattery(cycle, TestBatteryKind.INITIAL, LocalDate.parse("2026-11-09")) { observation(it, reps = 10) }
        show()
        waitForText("Najbolje izvedeno: 10 pon.")
        compose.onNodeWithText("Treninzi do danas").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Procenat plana", substring = false).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Grafik, ", substring = true).performScrollTo().assertIsDisplayed()
    }

    private companion object {
        const val WAIT_MS = 15_000L
    }
}
