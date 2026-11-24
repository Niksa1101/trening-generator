package dev.trening.app.feature.wizard

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.backup.BackupDependencies
import dev.trening.app.feature.danas.TodayLoader
import dev.trening.app.testing.UI_WAIT_MS
import dev.trening.app.testing.awaitText
import dev.trening.app.time.FakeAppClock
import dev.trening.data.db.TreningDatabase
import dev.trening.data.repo.BackupFacts
import dev.trening.designsystem.component.tgScaleTag
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.model.WizardStep
import dev.trening.engine.today.BannerKind
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** AT01 (prvi deo): wizard nastavlja tamo gde je stao posle zaključavanja ili ubijanja procesa; fontScale 2.0. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WizardScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()
    private lateinit var database: TreningDatabase
    private lateinit var app: AppContainer
    private var session by mutableStateOf(SessionContainer())
    private var exited = false

    @Before
    fun prepare() {
        app = AppContainer(ApplicationProvider.getApplicationContext(), clock = FakeAppClock())
        database = TreningDatabase.inMemoryBuilder(app.appContext).build()
        session = SessionContainer(database)
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    private fun show(initialStep: String = "goals") {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                TgTheme {
                    // Nova sesija = nov ViewModelStoreOwner: isto kao ponovno pokretanje posle ubijanja procesa.
                    key(session) {
                        CompositionLocalProvider(LocalViewModelStoreOwner provides session) {
                            WizardScreen(
                                route = Wizard(initialStep),
                                dependencies = WizardDependencies(app, session),
                                title = "Podešavanje plana",
                                onBack = { exited = true },
                            )
                        }
                    }
                }
            }
        }
    }

    /** "Ubijanje procesa": ViewModel-i nestaju, ostaje samo baza. */
    private fun killProcess() {
        compose.runOnUiThread {
            session.destroyViewModels()
            session = SessionContainer(database)
        }
        compose.waitForIdle()
    }

    private fun draft() = runBlocking { database.profileDao().wizardDraft() }

    private fun waitForDraft(condition: (WizardStep, WizardPayload) -> Boolean) {
        compose.waitUntil(UI_WAIT_MS) {
            draft()?.let { condition(it.step, WizardPayloadCodec.decode(it.payloadJson)) } == true
        }
    }

    private fun waitForText(text: String) {
        compose.awaitText(text)
    }

    private fun answer(
        question: Int,
        value: Int,
    ) {
        compose.onAllNodesWithTag(tgScaleTag(value))[question].performScrollTo().performClick()
    }

    private fun clickText(text: String) {
        compose.onNodeWithText(text).performScrollTo().performClick()
    }

    private fun clickDescription(description: String) {
        compose.onNodeWithContentDescription(description).performScrollTo().performClick()
    }

    private fun next() {
        compose.onNodeWithTag(WIZARD_NEXT_TAG).assertIsEnabled().performClick()
        compose.waitForIdle()
    }

    @Test
    fun prviKorakJeCiljeviSaIndikatoromIJednomGlavnomAkcijom() {
        show()
        waitForText("Korak 1 od 9")
        compose.onNodeWithTag(wizardStepTag("goals")).assertIsDisplayed()
        compose.onAllNodesWithTag(WIZARD_NEXT_TAG).assertCountEquals(1)
        // Dok nisu sva tri pitanja odgovorena, "Dalje" je isključeno i piše zašto.
        compose.onNodeWithTag(WIZARD_NEXT_TAG).assertIsNotEnabled()
        compose.onNodeWithText("Odgovori na sva tri pitanja da nastaviš.").assertExists()
        // Prvi nacrt postoji čim se wizard otvori (Danas ga nudi kao "Nastavi podešavanje").
        waitForDraft { step, _ -> step == WizardStep.GOALS }
        assertNotNull(draft())
    }

    @Test
    fun ciljeviPrioritetiStanjeTolerisanoISvakiKorakPrezivljavaUbijanjeProcesa() {
        show()
        waitForText("Korak 1 od 9")
        answer(0, 4)
        answer(1, 1)
        answer(2, 3)
        waitForDraft { _, payload -> payload.goals.allAnswered }
        killProcess()
        waitForText("Korak 1 od 9")
        compose.onNodeWithText("Izabrano: 4", substring = true).assertExists()

        next()
        waitForText("Korak 2 od 9")
        compose.onNodeWithTag(WIZARD_PRIORITIES_SUMMARY_TAG).assertIsDisplayed()
        compose.onNodeWithText("Prioriteti: Max 50%, Izgled 38%, Izdržljivost 12%").assertExists()
        clickDescription("Povećaj: Max, procenat")
        compose.onNodeWithText("Prioriteti: Max 55%, Izgled 34%, Izdržljivost 11%").assertExists()
        compose.onNodeWithText("Zbir: 100%").assertExists()
        waitForDraft { step, payload -> step == WizardStep.PRIORITIES && payload.priorityEdits != null }

        killProcess()
        waitForText("Korak 2 od 9")
        compose.onNodeWithText("Prioriteti: Max 55%, Izgled 34%, Izdržljivost 11%").assertExists()

        next()
        waitForText("Korak 3 od 9")
        compose.onNodeWithText("Ovo nije medicinski savet").assertDoesNotExist()
        clickText("Imam povredu ili bol u laktovima")
        compose.onNodeWithTag(WIZARD_ELBOW_DISCLAIMER_TAG).performScrollTo().assertIsDisplayed()
        waitForText("Korak 3 od 10")

        next()
        waitForText("Korak 4 od 10")
        repeat(3) { clickDescription("Povećaj: Zgib, ponavljanja po seriji") }
        waitForDraft { step, payload ->
            step == WizardStep.TOLERATED && payload.tolerated.singleOrNull()?.repsPerSet == 3
        }

        killProcess()
        waitForText("Korak 4 od 10")
        compose.onNodeWithContentDescription("Zgib, ponavljanja po seriji: 3").assertExists()

        // Nazad kroz korake: odgovori su sačuvani.
        compose.onNodeWithTag(WIZARD_BACK_TAG).performClick()
        waitForText("Korak 3 od 10")
        compose.onNodeWithTag(WIZARD_ELBOW_DISCLAIMER_TAG).performScrollTo().assertIsDisplayed()
        waitForDraft { step, _ -> step == WizardStep.STATE }
        val saved = checkNotNull(draft())
        val payload = WizardPayloadCodec.decode(saved.payloadJson)
        assertEquals(55, payload.priorities.getValue(Goal.MAX))
        assertEquals(100, payload.priorities.values.sum())
        assertEquals(ExerciseCode.ZGIB, payload.tolerated.single().exercise)
    }

    @Test
    fun bezLaktaTolerisanoSePreskaceIDisclaimerNijeVidljiv() {
        show()
        waitForText("Korak 1 od 9")
        answer(0, 2)
        answer(1, 2)
        answer(2, 0)
        next()
        next()
        waitForText("Korak 3 od 9")
        compose.onAllNodesWithTag(WIZARD_ELBOW_DISCLAIMER_TAG).assertCountEquals(0)
        next()
        waitForText("Korak 4 od 9")
        compose.onNodeWithTag(wizardStepTag("equipment")).assertExists()
        compose.onNodeWithText("Ovaj korak stiže uskoro. Sve dosad uneto je sačuvano.").assertDoesNotExist()
        compose.onNodeWithTag(WIZARD_NEXT_TAG).assertIsEnabled()
        waitForDraft { step, _ -> step == WizardStep.EQUIPMENT }
    }

    private fun seed(
        step: WizardStep,
        payload: WizardPayload = WizardPayload(),
    ) {
        runBlocking {
            session
                .wizardDraftRepository { app.clock.now() }
                .save(step, WizardPayloadCodec.encode(payload))
        }
    }

    private fun assertNoHorizontalScroll() {
        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .assertCountEquals(0)
    }

    @Test
    fun opremaBuciceGumeIOslonciPrezivljavajuUbijanjeProcesa() {
        seed(WizardStep.EQUIPMENT)
        show()
        waitForText("Korak 4 od 9")
        compose.onNodeWithTag(wizardStepTag("equipment")).assertIsDisplayed()
        // Neispravan unos blokira dodavanje i piše zašto.
        compose.onNodeWithTag(WIZARD_DUMBBELL_INPUT_TAG).performScrollTo().performTextInput("abc")
        compose.onNodeWithText("Upiši broj u kg, npr. 7,5 (najviše dve decimale).").assertExists()
        compose.onNodeWithTag(WIZARD_DUMBBELL_ADD_TAG).performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag(WIZARD_DUMBBELL_INPUT_TAG).performTextClearance()
        compose.onNodeWithTag(WIZARD_DUMBBELL_INPUT_TAG).performTextInput("7,5")
        compose
            .onNodeWithTag(WIZARD_DUMBBELL_ADD_TAG)
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        compose.onNodeWithTag(WIZARD_BAND_INPUT_TAG).performScrollTo().performTextInput("crvena guma")
        compose
            .onNodeWithTag(WIZARD_BAND_ADD_TAG)
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        compose.onNodeWithTag(WIZARD_SUPPORT_ADD_TAG).performScrollTo().performClick()
        clickText("Niska šipka")
        waitForDraft { _, payload ->
            payload.equipment.dumbbells
                .singleOrNull()
                ?.loadGrams == 7500 &&
                payload.equipment.bands == listOf("crvena guma") &&
                payload.equipment.supportHeightsCm == listOf(30) &&
                payload.equipment.lowBarHeightCm == 100
        }

        killProcess()
        waitForText("Korak 4 od 9")
        compose.onNodeWithText("7,5 kg po bučici").performScrollTo().assertExists()
        compose.onNodeWithText("1. crvena guma").performScrollTo().assertExists()
        compose.onNodeWithText("Oslonac 30 cm").performScrollTo().assertExists()
        compose.onNodeWithContentDescription("Broj komada, 7,5 kg: 2").assertExists()
        assertNoHorizontalScroll()

        clickDescription("Ukloni bučice od 7,5 kg")
        waitForDraft { _, payload -> payload.equipment.dumbbells.isEmpty() }
        compose.onNodeWithText("7,5 kg po bučici").assertDoesNotExist()
        compose.onNodeWithTag(WIZARD_NEXT_TAG).assertIsEnabled()
    }

    @Test
    fun misicnaGrupaSePamtiTekPosleDaljeAIzborPrezivljavaUbijanje() {
        seed(WizardStep.MUSCLES)
        show()
        waitForText("Korak 5 od 9")
        compose.onNodeWithContentDescription("Gornji deo grudi: Visok prioritet").performScrollTo().assertIsSelected()
        compose.onNodeWithContentDescription("Srednje rame: Visok prioritet").performScrollTo().assertIsSelected()
        compose.onNodeWithContentDescription("Triceps: Ne ističem").performScrollTo().assertIsSelected()
        // Do potvrde se podrazumevani profil ne čuva.
        assertTrue(checkNotNull(draft()).let { WizardPayloadCodec.decode(it.payloadJson).muscles.targets == null })

        clickDescription("Triceps: Razvoj")
        waitForDraft { _, payload -> payload.muscles.targets?.size == 3 && !payload.muscles.confirmed }
        next()
        waitForText("Korak 6 od 9")
        waitForDraft { step, payload -> step == WizardStep.SCHEDULE && payload.muscles.confirmed }

        killProcess()
        waitForText("Korak 6 od 9")
        val saved = WizardPayloadCodec.decode(checkNotNull(draft()).payloadJson)
        assertEquals(3, saved.specializationTargets.size)
        compose.onNodeWithTag(WIZARD_BACK_TAG).performClick()
        waitForText("Korak 5 od 9")
        compose.onNodeWithContentDescription("Triceps: Razvoj").performScrollTo().assertIsSelected()
        assertNoHorizontalScroll()
    }

    @Test
    fun rasporedImaPregledIPrezivljavaUbijanje() {
        seed(WizardStep.SCHEDULE)
        show()
        waitForText("Korak 6 od 9")
        compose.onNodeWithContentDescription("Ponedeljak: Gornji deo").performScrollTo().assertIsSelected()
        compose.onNodeWithContentDescription("Ponedeljak: Gornji deo").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithContentDescription("Ponedeljak: Gornji deo").assertWidthIsAtLeast(48.dp)
        compose.onNodeWithTag(WIZARD_SCHEDULE_PREVIEW_TAG).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Gornji deo, slot 1: Ponedeljak (najteži rad)").assertExists()
        compose.onNodeWithText("Noge, slot 2: Petak").assertExists()

        clickDescription("Sreda: Gornji deo")
        waitForDraft { _, payload -> payload.resolvedSchedule.getValue(ScheduleDay.SRE) == ScheduleSlot.UPPER }
        compose.onNodeWithText("Gornji deo, slot 2: Sreda").assertExists()
        compose.onNodeWithTag(WIZARD_NEXT_TAG).assertIsEnabled()

        killProcess()
        waitForText("Korak 6 od 9")
        compose.onNodeWithContentDescription("Sreda: Gornji deo").performScrollTo().assertIsSelected()

        // Pet gornjih dana je greška koja blokira "Dalje".
        clickDescription("Utorak: Gornji deo")
        compose.onNodeWithTag(WIZARD_SCHEDULE_PROBLEMS_TAG).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Za gornji deo izaberi od 2 do 4 dana (sada: 5).").assertExists()
        compose.onNodeWithTag(WIZARD_NEXT_TAG).assertIsNotEnabled()
        clickText("Vrati podrazumevani raspored")
        compose.onNodeWithTag(WIZARD_NEXT_TAG).assertIsEnabled()
        waitForDraft { _, payload -> payload.resolvedSchedule == ScheduleCheck.default }
        assertNoHorizontalScroll()
    }

    @Test
    fun uLakatRezimuDvaGornjaDanaZaredomBlokirajuDalje() {
        seed(WizardStep.SCHEDULE, WizardPayload(state = StateAnswers(elbowInjury = true)))
        show()
        waitForText("Korak 7 od 10")
        compose
            .onNodeWithText("Zbog lakata dva dana gornjeg dela ne smeju da idu zaredom", substring = true)
            .assertExists()
        compose.onNodeWithTag(WIZARD_NEXT_TAG).assertIsEnabled()

        clickDescription("Sreda: Gornji deo")
        compose.onNodeWithTag(WIZARD_SCHEDULE_PROBLEMS_TAG).performScrollTo().assertIsDisplayed()
        compose
            .onNodeWithText("Zbog lakata gornji deo ne sme dva dana zaredom: Sreda i Četvrtak.", substring = true)
            .assertExists()
        compose.onNodeWithTag(WIZARD_NEXT_TAG).assertIsNotEnabled()

        // Nedelja pa ponedeljak se broji kao uzastopno.
        clickDescription("Sreda: Odmor")
        clickDescription("Nedelja: Gornji deo")
        compose
            .onNodeWithText("Zbog lakata gornji deo ne sme dva dana zaredom: Nedelja i Ponedeljak.", substring = true)
            .assertExists()
        compose.onNodeWithTag(WIZARD_NEXT_TAG).assertIsNotEnabled()
        clickDescription("Nedelja: Odmor")
        compose.onNodeWithTag(WIZARD_NEXT_TAG).assertIsEnabled()
    }

    @Test
    fun horizontIPocetakSuPopunjeniIPrezivljavajuUbijanje() {
        seed(WizardStep.HORIZON)
        show()
        waitForText("Korak 7 od 9")
        compose.onNodeWithText("26 nedelja (oko 6 meseci)").performScrollTo().assertIsSelected()
        compose.onNodeWithTag(WIZARD_START_DATE_TAG).performScrollTo().assertTextContains("23.11.2026.")
        compose.onNodeWithText("Početak: ponedeljak, 23. novembar 2026.").assertExists()
        compose.onNodeWithTag(WIZARD_NEXT_TAG).assertIsEnabled()

        clickText("52 nedelje (oko godinu dana)")
        compose.onNodeWithTag(WIZARD_START_DATE_TAG).performScrollTo().performTextClearance()
        compose.onNodeWithText("Upiši datum kao dan.mesec.godina, npr. 23.11.2026.").assertExists()
        compose.onNodeWithTag(WIZARD_NEXT_TAG).assertIsNotEnabled()
        compose.onNodeWithTag(WIZARD_START_DATE_TAG).performTextInput("1.11.2026")
        compose.onNodeWithText("Datum početka ne može biti u prošlosti.").assertExists()
        compose.onNodeWithTag(WIZARD_NEXT_TAG).assertIsNotEnabled()
        compose.onNodeWithTag(WIZARD_START_DATE_TAG).performTextClearance()
        compose.onNodeWithTag(WIZARD_START_DATE_TAG).performTextInput("2.12.2026")
        compose.onNodeWithText("Plan se najlakše prati kad počne u ponedeljak", substring = true).assertExists()
        waitForDraft { _, payload -> payload.horizon.weeks == 52 && payload.horizon.startDateText == "2.12.2026" }

        killProcess()
        waitForText("Korak 7 od 9")
        compose.onNodeWithText("52 nedelje (oko godinu dana)").performScrollTo().assertIsSelected()
        compose.onNodeWithTag(WIZARD_START_DATE_TAG).performScrollTo().assertTextContains("2.12.2026")
        compose.onNodeWithTag(WIZARD_NEXT_TAG).assertIsEnabled()
        assertNoHorizontalScroll()

        clickText("Vrati na sledeći ponedeljak")
        waitForDraft { _, payload -> payload.horizon.startDateText == null }
        compose.onNodeWithTag(WIZARD_START_DATE_TAG).performScrollTo().assertTextContains("23.11.2026.")
        // Stari nacrt bez odgovora na ciljeve traži proveru prethodnih koraka.
        next()
        waitForText("Korak 8 od 9")
        compose.onNodeWithText("Proveri ciljeve, datum početka i raspored u prethodnim koracima.").assertExists()
    }

    @Test
    fun podesavanjeCekaNaOdobrenjeObavestenja() = zavrsiPosleOdgovoraNaDozvolu(granted = true)

    @Test
    fun podesavanjeCekaNaOdbijanjeObavestenja() = zavrsiPosleOdgovoraNaDozvolu(granted = false)

    private fun zavrsiPosleOdgovoraNaDozvolu(granted: Boolean) {
        Shadows
            .shadowOf(ApplicationProvider.getApplicationContext<Application>())
            .denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val finished = mutableListOf<Boolean>()
        val owner = PermissionRegistryOwner()
        val dependencies = BackupDependencies(app, session)
        compose.setContent {
            CompositionLocalProvider(
                LocalActivityResultRegistryOwner provides owner,
                LocalViewModelStoreOwner provides session,
            ) {
                TgTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        WizardBackupStep(dependencies, busy = false, onFinish = { finished += it })
                    }
                }
            }
        }

        waitForText("Kasnije")
        clickText("Kasnije")
        clickText("Potvrdi za kasnije")
        compose.runOnIdle {
            assertTrue(finished.isEmpty())
            owner.respond(granted)
        }
        compose.runOnIdle { assertEquals(listOf(false), finished) }
    }

    @Test
    @Suppress("DEPRECATION")
    fun potvrdaPrezivljavaPrekidIOdbijenaObavestenjaDozvoljavajuZavrsetak() {
        val shadow = Shadows.shadowOf(ApplicationProvider.getApplicationContext<Application>())
        shadow.denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        seed(WizardStep.PROPOSAL, readyWizardPayload())
        show()
        waitForText("Predlog plana")
        next()
        waitForDraft { step, _ -> step == WizardStep.BACKUP }
        killProcess()
        waitForText("Sigurnosna kopija")
        clickText("Kasnije")
        clickText("Potvrdi za kasnije")
        compose.runOnIdle { assertTrue(!exited) }
        assertNotNull(draft())
        compose.runOnUiThread {
            val request = checkNotNull(Shadows.shadowOf(compose.activity).lastRequestedPermission)
            assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS), request.requestedPermissions.toList())
            compose.activity.onRequestPermissionsResult(
                request.requestCode,
                request.requestedPermissions,
                intArrayOf(PackageManager.PERMISSION_DENIED),
            )
        }
        compose.waitUntil(UI_WAIT_MS) {
            // Robolectric mora da obradi Android poruke koje nastavlja finishBackup.
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            exited
        }
        assertNull(draft())
        assertEquals(
            PackageManager.PERMISSION_DENIED,
            compose.activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS),
        )
        runBlocking {
            var trackingStarted = false
            val loader =
                TodayLoader(
                    reconciler = { session.stateReconciler },
                    reader = { session.todayReader },
                    clock = app.clock,
                    backup = { BackupFacts() },
                    onOnboarded = { trackingStarted = true },
                )
            val danas = withTimeout(UI_WAIT_MS) { loader.load() }
            assertTrue(BannerKind.BACKUP_OVERDUE in danas.action.banners)
            assertTrue(trackingStarted)
        }
    }

    private class PermissionRegistryOwner : ActivityResultRegistryOwner {
        private var permissionRequest: Int? = null
        override val activityResultRegistry =
            object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                    assertEquals(Manifest.permission.POST_NOTIFICATIONS, input)
                    permissionRequest = requestCode
                }
            }

        fun respond(granted: Boolean) {
            assertTrue(activityResultRegistry.dispatchResult(checkNotNull(permissionRequest), granted))
        }
    }

    @Test
    fun hashimotoJeSamoKontekstSaSavetomZaNeuredjenoStanje() {
        show()
        waitForText("Korak 1 od 9")
        answer(0, 3)
        answer(1, 3)
        answer(2, 3)
        next()
        next()
        waitForText("Korak 3 od 9")
        clickText("Imam Hashimoto")
        clickText("Nije uređena ili imam nove tegobe")
        compose.onNodeWithText("Odloži naporan trening i testove").performScrollTo().assertIsDisplayed()
        waitForDraft { _, payload -> payload.state.thyroidStatus == ThyroidStatus.UNREGULATED }
        val withHashimoto = WizardPayloadCodec.decode(checkNotNull(draft()).payloadJson)
        val without = withHashimoto.copy(state = withHashimoto.state.copy(hashimoto = false, thyroidStatus = null))
        assertEquals(without.priorities, withHashimoto.priorities)
        assertEquals(without.restrictions, withHashimoto.restrictions)
        assertEquals(without.toleratedVolumes, withHashimoto.toleratedVolumes)
        // Bez ikakvog smanjenja: korak ostaje običan i "Dalje" radi.
        compose.onNodeWithTag(WIZARD_NEXT_TAG).assertIsEnabled()
    }

    @Test
    fun nastavakIzSacuvanogNacrtaIgnorisePocetniKorakRute() {
        runBlocking {
            val payload = WizardPayload(state = StateAnswers(elbowInjury = true))
            session
                .wizardDraftRepository { app.clock.now() }
                .save(WizardStep.TOLERATED, WizardPayloadCodec.encode(payload))
        }
        show(initialStep = "goals")
        waitForText("Korak 4 od 10")
        compose.onNodeWithTag(wizardStepTag("tolerated")).assertIsDisplayed()
        // Svaka vežba ima dva brojača; plan ne dobija izmišljene vrednosti (sve počinje od 0).
        compose.onNodeWithContentDescription("Zgib, ponavljanja po seriji: 0").assertExists()
    }

    @Test
    fun ogranicenjeSkrivaVezbeOdTolerisaneDoze() {
        runBlocking {
            val payload =
                WizardPayload(state = StateAnswers(elbowInjury = true, limitations = setOf(Limitation.NO_DIPS)))
            session
                .wizardDraftRepository { app.clock.now() }
                .save(WizardStep.TOLERATED, WizardPayloadCodec.encode(payload))
        }
        show()
        waitForText("Korak 4 od 10")
        compose.onNodeWithText("Propadanje", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Sklek").assertExists()
        // Nijedan vodoravni skrol na 360dp sa fontScale 2.0.
        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .assertCountEquals(0)
        assertNull(checkNotNull(draft()).macrocycleId)
        assertTrue(!exited)
    }
}
