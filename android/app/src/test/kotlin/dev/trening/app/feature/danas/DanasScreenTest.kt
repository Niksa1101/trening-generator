package dev.trening.app.feature.danas

import android.Manifest
import android.app.Application
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.backup.Backup
import dev.trening.app.feature.checkin.CheckIn
import dev.trening.app.feature.checkin.PostWorkout
import dev.trening.app.feature.evaluacija.Evaluacija
import dev.trening.app.feature.lakat.Lakat
import dev.trening.app.feature.lakat.LakatBol
import dev.trening.app.feature.lakat.PrijaviProblem
import dev.trening.app.feature.plan.PlanDay
import dev.trening.app.feature.retest.Retest
import dev.trening.app.feature.revision.REVISION_SHEET_TAG
import dev.trening.app.feature.test.TestDan
import dev.trening.app.feature.trening.Trening
import dev.trening.app.feature.wizard.Wizard
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.TopLevelTab
import dev.trening.app.time.FakeAppClock
import dev.trening.data.db.TreningDatabase
import dev.trening.data.repo.BackupFacts
import dev.trening.designsystem.component.tgCalendarDayTag
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.WizardStep
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.LocalDate

/**
 * "Danas" iz stanja baze (T060): svako od 12 pravila D101 daje pravu akciju i pravi ekran, baneri nikad ne zamenjuju
 * glavnu akciju, a dugme od 56dp ostaje vidljivo i na `fontScale` 2.0.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DanasScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var database: TreningDatabase
    private lateinit var fixture: DanasFixture
    private var opened: DanasDestination? = null
    private val today = DanasFixture.today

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

    private fun arrange(block: suspend DanasFixture.() -> Unit) = runBlocking { fixture.block() }

    private fun show(
        fontScale: Float = 1f,
        backup: BackupFacts = FRESH_BACKUP,
        saveRequested: Boolean = false,
        clock: FakeAppClock = FakeAppClock(),
    ) {
        val app = AppContainer(ApplicationProvider.getApplicationContext(), clock = clock)
        if (saveRequested) app.backupSaveRequests.request()
        val dependencies = DanasDependencies(app, SessionContainer(database)) { backup }
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TgTheme {
                    DanasScreen(dependencies = dependencies, title = "Danas", onOpen = { opened = it })
                }
            }
        }
    }

    private fun waitFor(
        description: String,
        condition: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + WAIT_MS
        while (!condition()) {
            compose.waitForIdle()
            if (condition()) break
            check(System.currentTimeMillis() < deadline) { "Isteklo vreme: $description" }
            Thread.sleep(20)
        }
    }

    private fun waitForText(text: String) =
        waitFor(
            "tekst $text",
        ) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun isShown(text: String): Boolean =
        compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    /** Prikaže ekran, proveri naslov glavne akcije i tekst dugmeta, pa klikne dugme i proveri odredište. */
    private fun expect(
        title: String,
        cta: String,
        destination: DanasDestination,
    ) {
        show()
        waitForText(title)
        compose.onNodeWithTag(DANAS_ACTION_TAG).assertIsDisplayed().assertTextContains(cta)
        compose.onNodeWithTag(DANAS_ACTION_TAG).performClick()
        assertEquals(destination, opened)
    }

    private fun route(route: AppRoute) = DanasDestination.Route(route)

    // --- 12 pravila D101 ---

    @Test
    fun `pravilo 1 nereseni bezbednosni dogadjaj vodi na uputstvo`() {
        arrange {
            world()
            safetyEvent()
        }
        expect("Prekini i pročitaj uputstva", "Pročitaj uputstva", route(PrijaviProblem))
    }

    @Test
    fun `pravilo 2 procena povrede`() {
        arrange {
            world()
            injury(InjuryStatus.ASSESSMENT_REQUIRED)
        }
        expect("Potrebna je procena", "Počni procenu", route(Lakat))
    }

    @Test
    fun `pravilo 3 bez makrociklusa nastavlja podesavanje od prvog koraka`() {
        expect("Nastavi podešavanje", "Nastavi", route(Wizard(step = "goals")))
    }

    @Test
    fun `pravilo 3 nacrt wizarda vodi na korak iz nacrta`() {
        arrange {
            world()
            wizardDraft(WizardStep.STATE)
        }
        expect("Nastavi podešavanje", "Nastavi", route(Wizard(step = "state")))
    }

    @Test
    fun `pravilo 4 trening u toku se nastavlja`() {
        arrange {
            world()
            session(SessionStatus.IN_PROGRESS)
        }
        expect("Nastavi trening", "Nastavi trening", route(Trening(today)))
    }

    @Test
    fun `pravilo 5 otvoren predlog ima prednost nad treningom i otvara list za potvrdu`() {
        arrange {
            world()
            planProposal()
        }
        show()
        waitForText("Potvrdi predlog")
        compose.onNodeWithTag(DANAS_ACTION_TAG).assertIsDisplayed().assertTextContains("Pogledaj predlog")
        compose.onNodeWithTag(DANAS_ACTION_TAG).performClick()
        waitFor("list za potvrdu") {
            compose.onAllNodes(hasTestTag(REVISION_SHEET_TAG)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `pravilo 6 lakat rezim bez jutarnjeg unosa bola`() {
        arrange {
            world()
            injury()
            session(SessionStatus.COMPLETED, today.minusDays(1))
        }
        expect("Upiši jutarnji bol", "Upiši bol", route(LakatBol(today.minusDays(1), PainMoment.SUTRADAN)))
    }

    @Test
    fun `stalnog dugmeta Lakat nema, a upozorenje za lakat i dalje vodi na Lakat`() {
        arrange {
            world()
            val injury = injury()
            painLog(today, PainMoment.PRE_TRENINGA, 5, injury)
        }
        show()
        waitForText("Upozorenje za lakat")
        compose.onAllNodes(hasText("Lakat")).assertCountEquals(0)
        compose.onNode(hasText("Pogledaj savet")).performScrollTo().performClick()
        assertEquals(route(Lakat), opened)
    }

    @Test
    fun `pravilo 7 dan treninga bez provere stanja`() {
        arrange { world() }
        expect("Proveri stanje pre treninga", "Proveri stanje", route(CheckIn))
    }

    @Test
    fun `pravilo 8 dan testa sa proverom stanja vodi na test`() {
        arrange {
            world(cycleStatus = CycleStatus.TESTING, dayType = DayType.TEST)
            checkIn()
        }
        expect("Danas su testovi", "Počni testove", route(TestDan(today)))
    }

    @Test
    fun `pravilo 9 dan treninga sa proverom stanja nudi pocetak treninga`() {
        arrange {
            world()
            checkIn()
        }
        expect("Počni trening: gornji deo", "Počni trening", route(Trening(today)))
    }

    @Test
    fun `pravilo 10 zavrsen trening bez unosa posle treninga`() {
        arrange {
            world()
            checkIn()
            session(SessionStatus.COMPLETED)
        }
        expect("Upiši kako je prošlo", "Upiši", route(PostWorkout(today)))
    }

    @Test
    fun `pravilo 11 retest nedelja vodi na proveru spremnosti`() {
        arrange {
            world(cycleStatus = CycleStatus.RETESTING, dayType = DayType.ODMOR, weekKind = WeekKind.RETEST)
            addDay(today.plusDays(1), DayType.TEST)
        }
        expect("Vreme je za retest", "Počni retest", route(Retest(1)))
    }

    @Test
    fun `pravilo 11 zavrsen ciklus vodi na evaluaciju`() {
        arrange { world(cycleStatus = CycleStatus.COMPLETED, dayType = DayType.ODMOR) }
        expect("Kraj ciklusa: pregled", "Pogledaj rezultate", route(Evaluacija(1)))
    }

    @Test
    fun `pravilo 11 makrociklus u pregledu vodi na evaluaciju`() {
        arrange {
            world(
                macrocycleStatus = MacrocycleStatus.REVIEW,
                cycleStatus = CycleStatus.COMPLETED,
                dayType = DayType.ODMOR,
            )
        }
        expect("Kraj ciklusa: pregled", "Pogledaj rezultate", route(Evaluacija(1)))
    }

    @Test
    fun `pravilo 12 dan odmora pokazuje odmor i sledeci trening`() {
        arrange {
            world(dayType = DayType.ODMOR)
            addDay(today.plusDays(2), DayType.UPPER)
        }
        show()
        waitForText("Danas je odmor")
        waitForText("Sledeći trening: sre 18. nov.")
        compose.onNodeWithTag(DANAS_ACTION_TAG).assertTextContains("Pogledaj plan").performClick()
        assertEquals(DanasDestination.Tab(TopLevelTab.PLAN), opened)
        assertTrue(isShown("Odmor"))
    }

    // --- prikaz ---

    @Test
    fun `cilj, faza i ocekivano trajanje ciklusa su na ekranu`() {
        arrange { world() }
        show()
        waitForText("Povećanje maxa · Zimski")
        waitForText("Ciklus 1 · nedelja 1 od 6 · Trening")
        waitForText("do 21. dec (još oko 5 nedelja)")
        compose.onNodeWithTag(DANAS_CYCLE_TAG).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(DanasDestination.Tab(TopLevelTab.PLAN), opened)
    }

    @Test
    fun `promena dana sa razlogom i brojem serija`() {
        arrange {
            world()
            checkIn()
            val session = session(SessionStatus.READY)
            adjustment(ReasonCode.READINESS_YELLOW_SINGLE, session)
        }
        show()
        waitForText("Danas manje serija zbog umora")
        waitForText("Plan za danas je prilagođen (1)")
        compose
            .onNodeWithTag(DANAS_CHANGE_TAG)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(route(PlanDay(today.toString(), CYCLE_ID)), opened)
    }

    // --- nedeljna traka i kartica dana (D236) ---

    private fun weekCell(date: LocalDate) = compose.onNodeWithTag(tgCalendarDayTag(date))

    @Test
    fun `nedeljna traka ide od ponedeljka do nedelje i dan sa planom otvara ekran dana`() {
        arrange {
            world()
            addDay(today.plusDays(2), DayType.UPPER)
        }
        show()
        val wednesday = today.plusDays(2)
        waitFor("dani nedelje iz plana") {
            compose
                .onAllNodes(hasContentDescription("Sreda, 18. novembar", substring = true) and hasClickAction())
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        for (offset in 0L..6L) weekCell(today.plusDays(offset)).assertIsDisplayed()
        weekCell(today.minusDays(1)).assertDoesNotExist()
        weekCell(today).assert(hasContentDescription("danas", substring = true))
        weekCell(today.plusDays(1)).assert(hasContentDescription("bez plana", substring = true))
        weekCell(today.plusDays(1)).assertHasNoClickAction()
        weekCell(wednesday).performClick()
        assertEquals(route(PlanDay(wednesday.toString(), resolveCycle = true)), opened)
    }

    @Test
    fun `kartica dana ima broj vezbi, kratak spisak i ulaz u ceo plan dana`() {
        arrange {
            world()
            exercises(5)
        }
        show()
        waitForText("Gornji deo · 5 vežbi")
        waitForText("Gornji deo tela")
        compose.onNodeWithTag(DANAS_DAY_PLAN_TAG).performScrollTo().assertTextContains("Ceo plan dana (još 1)")
        compose.onNodeWithTag(DANAS_DAY_PLAN_TAG).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(route(PlanDay(today.toString(), resolveCycle = true)), opened)
    }

    @Test
    fun `na fontScale 2 traka ima mete od 48dp, nema horizontalnog skrola i prijava je vidljiva`() {
        arrangeAllBanners()
        show(fontScale = 2f)
        waitForText("Proveri stanje pre treninga")
        for (offset in 0L..6L) {
            weekCell(today.plusDays(offset)).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithTag(DANAS_REPORT_TAG).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag(DANAS_ACTION_TAG).assertIsDisplayed().assertHeightIsAtLeast(56.dp)
        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .assertCountEquals(0)
    }

    // --- baneri i velicina fonta ---

    private fun arrangeAllBanners() =
        arrange {
            world()
            val injury = injury()
            painLog(today, PainMoment.PRE_TRENINGA, 5, injury)
            val session = session(SessionStatus.PLANNED)
            adjustment(ReasonCode.READINESS_YELLOW_SINGLE, session)
        }

    @Test
    fun `baneri se prikazuju iznad akcije i nikad je ne zamenjuju`() {
        arrangeAllBanners()
        show(backup = BackupFacts(lastSuccess = today.minusDays(40), lastAttemptFailed = true))
        waitForText("Proveri stanje pre treninga")
        waitForText("Backup nije uspeo")
        waitForText("Nisi pravio backup duže od 14 dana")
        waitForText("Upozorenje za lakat")
        waitForText("Plan za danas je prilagođen (1)")
        compose.onNodeWithTag(DANAS_BANNERS_TAG).assertIsDisplayed()
        compose.onNodeWithTag(DANAS_ACTION_TAG).assertIsDisplayed().assertTextContains("Proveri stanje")
        compose.onNodeWithTag(DANAS_ACTION_TAG).performClick()
        assertEquals(route(CheckIn), opened)
    }

    @Test
    fun `dugme banera vodi na ekran koji resava upozorenje`() {
        arrangeAllBanners()
        show(backup = BackupFacts(lastSuccess = today.minusDays(40), lastAttemptFailed = true))
        waitForText("Backup nije uspeo")
        compose.onAllNodes(hasText("Napravi backup")).onFirst().performClick()
        assertEquals(route(Backup), opened)
    }

    // --- backup baneri i kartica "fajl po fajl" (T069) ---

    @Test
    fun `baner neuspeha nosi razlog i dugme popravke vodi na Backup`() {
        arrange { world() }
        show(
            backup =
                BackupFacts(
                    lastSuccess = today.minusDays(3),
                    lastAttemptFailed = true,
                    failureReason = "permission_revoked",
                ),
        )
        waitForText("Folder za backup nije dostupan. Izaberi ga ponovo.")
        compose.onAllNodes(hasText("Izaberi folder")).onFirst().performClick()
        assertEquals(route(Backup), opened)
        // Zdrav sledeci korak ostaje glavna akcija.
        compose.onNodeWithTag(DANAS_ACTION_TAG).assertIsDisplayed().assertTextContains("Proveri stanje")
    }

    @Test
    fun `backup koji nikad nije napravljen posle onboardinga ima poseban tekst`() {
        arrange { world() }
        show(backup = BackupFacts(lastSuccess = null))
        waitForText("Backup još nije napravljen.")
        compose.onAllNodes(hasText("Podesi backup")).onFirst().performClick()
        assertEquals(route(Backup), opened)
    }

    @Test
    fun `stariji od 14 dana ima tekst sa brojem dana i dugme Napravi backup`() {
        arrange { world() }
        show(backup = BackupFacts(lastSuccess = today.minusDays(15)))
        waitForText("Nisi pravio backup duže od 14 dana.")
        compose.onAllNodes(hasText("Napravi backup")).onFirst().assertIsDisplayed()
    }

    @Test
    fun `kartica fajl po fajl nudi cuvanje i ne menja glavnu akciju`() {
        arrange { world() }
        show(backup = BackupFacts(lastSuccess = today.minusDays(8), fileDue = true))
        waitForText("Sačuvaj nedeljni backup")
        compose.onNodeWithTag(DANAS_BACKUP_CARD_TAG).assertIsDisplayed()
        compose.onNodeWithTag(DANAS_BACKUP_SAVE_TAG).assertIsDisplayed().assertTextContains("Sačuvaj backup")
        compose.onNodeWithTag(DANAS_ACTION_TAG).assertIsDisplayed().assertTextContains("Proveri stanje")
    }

    @Test
    fun `kartica fajl po fajl otvara create document sa datiranim imenom`() {
        arrange { world() }
        show(backup = BackupFacts(lastSuccess = today.minusDays(8), fileDue = true))
        waitForText("Sačuvaj nedeljni backup")

        compose.onNodeWithTag(DANAS_BACKUP_SAVE_TAG).performClick()

        var started: Intent? = null
        // `nextStartedActivityForResult` vadi događaj iz reda, pa se čita samo jednom.
        waitFor("picker za dokument") {
            started = Shadows.shadowOf(compose.activity).nextStartedActivityForResult?.intent
            started != null
        }
        val intent = requireNotNull(started)
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, intent.action)
        assertEquals("trening-backup-20261116-0900.tgbak", intent.getStringExtra(Intent.EXTRA_TITLE))
    }

    @Test
    fun `tap na obavestenje otvara picker cim se Danas ucita, uz dospelu karticu`() {
        arrange { world() }
        show(backup = BackupFacts(lastSuccess = today.minusDays(8), fileDue = true), saveRequested = true)

        var started: Intent? = null
        waitFor("picker za dokument") {
            started = Shadows.shadowOf(compose.activity).nextStartedActivityForResult?.intent
            started != null
        }
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, requireNotNull(started).action)
        assertEquals(
            "trening-backup-20261116-0900.tgbak",
            requireNotNull(started).getStringExtra(Intent.EXTRA_TITLE),
        )
    }

    @Test
    fun `tap na obavestenje bez dospele kartice ne otvara picker`() {
        arrange { world() }
        show(backup = FRESH_BACKUP, saveRequested = true)
        waitForText("Proveri stanje pre treninga")
        compose.waitForIdle()

        assertEquals(null, Shadows.shadowOf(compose.activity).nextStartedActivityForResult)
    }

    @Test
    fun `kartice nema kad backup nije dospeo`() {
        arrange { world() }
        show(backup = FRESH_BACKUP)
        waitForText("Proveri stanje pre treninga")
        compose.onAllNodes(hasTestTag(DANAS_BACKUP_CARD_TAG)).assertCountEquals(0)
    }

    @Test
    fun `dospeli check-in je na Danas i kada dozvola za obavestenja nije odobrena`() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        arrange { world() }
        show(clock = FakeAppClock(Instant.parse("2026-11-16T18:15:00Z")))

        waitForText("Podsetnik za proveru spremnosti")
        compose.onNodeWithTag(DANAS_ACTION_TAG).performClick()
        assertEquals(DanasDestination.Route(CheckIn), opened)
    }

    @Test
    fun `kartica ima dugme od najmanje 48dp i na fontScale 2`() {
        arrange { world() }
        show(fontScale = 2f, backup = BackupFacts(lastSuccess = today.minusDays(8), fileDue = true))
        waitForText("Sačuvaj nedeljni backup")
        compose.onNodeWithTag(DANAS_BACKUP_SAVE_TAG).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag(DANAS_ACTION_TAG).assertIsDisplayed().assertHeightIsAtLeast(56.dp)
    }

    @Test
    fun `glavna akcija je vidljiva i visoka najmanje 56dp na fontScale 2`() {
        arrangeAllBanners()
        show(fontScale = 2f, backup = BackupFacts(lastSuccess = today.minusDays(40), lastAttemptFailed = true))
        waitForText("Proveri stanje pre treninga")
        compose.onNodeWithTag(DANAS_ACTION_TAG).assertIsDisplayed().assertHeightIsAtLeast(56.dp)
    }

    @Test
    fun `dugme od 56dp i na obicnoj velicini fonta`() {
        arrange { world() }
        show()
        waitForText("Proveri stanje pre treninga")
        compose.onNodeWithTag(DANAS_ACTION_TAG).assertHeightIsAtLeast(56.dp)
    }

    // --- reconciler kroz ekran ---

    @Test
    fun `planirani deload dan prebacuje ciklus u deload pre prikaza, ponovno ucitavanje ne dupla prelaz`() {
        arrange { world(weekKind = WeekKind.DELOAD) }
        show()
        waitForText("· Deload")
        val app = AppContainer(ApplicationProvider.getApplicationContext(), clock = FakeAppClock())
        val dependencies = DanasDependencies(app, SessionContainer(database)) { FRESH_BACKUP }
        runBlocking {
            dependencies.loader.load()
            dependencies.loader.load()
        }
        val rows = runBlocking { database.auditDao().recentStateTransitions(10) }
        assertEquals(1, rows.size)
        assertEquals(AuditEntity.CYCLE, rows.single().entityType)
        assertEquals(CYCLE_ID, rows.single().entityId)
    }

    @Test
    fun `greska pri citanju pokazuje poruku sa dugmetom za ponovni pokusaj`() {
        compose.setContent {
            TgTheme { DanasView(content = DanasContent.Failed, title = "Danas", onOpen = {}, onRetry = {}) }
        }
        compose.onNodeWithTag(DANAS_SCREEN_TAG).assertIsDisplayed()
        waitForText("Danas se nije učitao")
        waitForText("Pokušaj ponovo")
    }

    private companion object {
        const val WAIT_MS = 15_000L
        const val CYCLE_ID = 1L
        val FRESH_BACKUP = BackupFacts(lastSuccess = LocalDate.of(2026, 11, 14), lastAttemptFailed = false)
    }
}
