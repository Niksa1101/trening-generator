package dev.trening.app.nav

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.backup.BACKUP_SCREEN_TAG
import dev.trening.app.feature.backup.Backup
import dev.trening.app.feature.backup.RESTORE_SCREEN_TAG
import dev.trening.app.feature.backup.Restore
import dev.trening.app.feature.checkin.CHECKIN_SCREEN_TAG
import dev.trening.app.feature.checkin.CheckIn
import dev.trening.app.feature.checkin.POSTWORKOUT_SCREEN_TAG
import dev.trening.app.feature.checkin.PostWorkout
import dev.trening.app.feature.danas.DANAS_SCREEN_TAG
import dev.trening.app.feature.danas.Danas
import dev.trening.app.feature.evaluacija.EVALUATION_SCREEN_TAG
import dev.trening.app.feature.evaluacija.Evaluacija
import dev.trening.app.feature.kljuc.KljucNevazi
import dev.trening.app.feature.lakat.LAKAT_PAIN_SCREEN_TAG
import dev.trening.app.feature.lakat.LAKAT_SCREEN_TAG
import dev.trening.app.feature.lakat.Lakat
import dev.trening.app.feature.lakat.LakatBol
import dev.trening.app.feature.lakat.PrijaviProblem
import dev.trening.app.feature.napredak.NAPREDAK_SCREEN_TAG
import dev.trening.app.feature.napredak.Napredak
import dev.trening.app.feature.plan.Plan
import dev.trening.app.feature.plan.PlanCiklusi
import dev.trening.app.feature.plan.PlanCycle
import dev.trening.app.feature.plan.PlanDay
import dev.trening.app.feature.plan.PlanWeek
import dev.trening.app.feature.plan.planScreenTag
import dev.trening.app.feature.podesavanja.Bezbednost
import dev.trening.app.feature.podesavanja.MisicneGrupe
import dev.trening.app.feature.podesavanja.Napredno
import dev.trening.app.feature.podesavanja.OAplikaciji
import dev.trening.app.feature.podesavanja.Oprema
import dev.trening.app.feature.podesavanja.Podaci
import dev.trening.app.feature.podesavanja.Podesavanja
import dev.trening.app.feature.podesavanja.Podsetnici
import dev.trening.app.feature.podesavanja.Prioriteti
import dev.trening.app.feature.podesavanja.Raspored
import dev.trening.app.feature.podesavanja.RehabPrehab
import dev.trening.app.feature.podesavanja.StanjeIOgranicenja
import dev.trening.app.feature.podesavanja.TolerisanaDoza
import dev.trening.app.feature.podesavanja.ZvukIVibracija
import dev.trening.app.feature.podesavanja.podesavanjaScreenTag
import dev.trening.app.feature.problem.PROBLEM_SCREEN_TAG
import dev.trening.app.feature.test.TEST_DAN_SCREEN_TAG
import dev.trening.app.feature.test.TestDan
import dev.trening.app.feature.trening.TRENING_SCREEN_TAG
import dev.trening.app.feature.trening.Trening
import dev.trening.app.feature.wizard.WIZARD_SCREEN_TAG
import dev.trening.app.feature.wizard.Wizard
import dev.trening.app.time.FakeAppClock
import dev.trening.app.ui.placeholderTag
import dev.trening.data.db.TreningDatabase
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.PainMoment
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** Sve rute iz TECH 5.5 imaju placeholder; donja traka je uvek sa tekstom (i na fontScale 2.0). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var navController: NavHostController
    private var database: TreningDatabase? = null

    @After
    fun closeDatabase() {
        database?.close()
    }

    /** `labelMedium` (sp) iz teme: osnova za proveru veličine natpisa donje trake. */
    private var labelFontSp = 0f
    private var baseDensity = 1f

    private val day = LocalDate.of(2026, 11, 16)

    /** Ruta, ime placeholder-a i da li se vidi donja traka (`null` = dijalog, traka zavisi od ekrana ispod). */
    private data class Case(
        val route: AppRoute,
        val name: String,
        val bottomBar: Boolean?,
    )

    private val cases =
        listOf(
            Case(Danas, "Danas", true),
            Case(Plan, "Plan", true),
            Case(PlanCiklusi, "PlanCiklusi", true),
            Case(PlanCycle(id = 7), "PlanCycle", true),
            Case(PlanWeek(cycleId = 7, index = 2), "PlanWeek", true),
            Case(PlanDay(day), "PlanDay", true),
            Case(Napredak, "Napredak", true),
            Case(Podesavanja, "Podesavanja", true),
            Case(Backup, "Backup", true),
            Case(Restore, "Restore", true),
            Case(Bezbednost, "Bezbednost", true),
            Case(ZvukIVibracija, "ZvukIVibracija", true),
            Case(Raspored, "Raspored", true),
            Case(Oprema, "Oprema", true),
            Case(Prioriteti, "Prioriteti", true),
            Case(StanjeIOgranicenja, "StanjeIOgranicenja", true),
            Case(TolerisanaDoza, "TolerisanaDoza", true),
            Case(RehabPrehab, "RehabPrehab", true),
            Case(MisicneGrupe, "MisicneGrupe", true),
            Case(Podsetnici, "Podsetnici", true),
            Case(Napredno, "Napredno", true),
            Case(Podaci, "Podaci", true),
            Case(OAplikaciji, "OAplikaciji", true),
            Case(Wizard(step = "goals"), "Wizard", false),
            Case(WizardGraph, "Wizard", false),
            Case(CheckIn, "CheckIn", null),
            Case(PostWorkout(day), "PostWorkout", null),
            Case(Trening(day), "Trening", false),
            Case(TestDan(day), "TestDan", false),
            Case(Lakat, "Lakat", false),
            Case(LakatBol(day, PainMoment.SUTRADAN), "LakatBol", null),
            Case(PrijaviProblem, "PrijaviProblem", false),
            Case(Evaluacija(cycleId = 7), "Evaluacija", false),
            Case(KljucNevazi, "KljucNevazi", false),
        )

    private fun setShell(fontScale: Float = 1f) {
        val app = AppContainer(ApplicationProvider.getApplicationContext(), clock = FakeAppClock())
        val db = TreningDatabase.inMemoryBuilder(app.appContext).build()
        database = db
        val session = SessionContainer(db)
        composeRule.setContent {
            val density = LocalDensity.current
            baseDensity = density.density
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TgTheme {
                    labelFontSp = MaterialTheme.typography.labelMedium.fontSize.value
                    navController = rememberNavController()
                    AppShell(app = app, session = session, navController = navController)
                }
            }
        }
    }

    private fun navigate(route: AppRoute) {
        composeRule.runOnUiThread { navController.navigate(route) }
        composeRule.waitForIdle()
    }

    private fun screenTag(name: String): String =
        when (name) {
            "Plan", "PlanCiklusi", "PlanCycle", "PlanWeek", "PlanDay" -> planScreenTag(name)
            "Podesavanja", "Bezbednost", "ZvukIVibracija", "Podaci", "OAplikaciji",
            "Raspored", "Oprema", "Prioriteti", "StanjeIOgranicenja", "TolerisanaDoza", "RehabPrehab", "Napredno",
            "Podsetnici", "MisicneGrupe",
            -> podesavanjaScreenTag(name)
            "Trening" -> TRENING_SCREEN_TAG
            "TestDan" -> TEST_DAN_SCREEN_TAG
            "Restore" -> RESTORE_SCREEN_TAG
            "Backup" -> BACKUP_SCREEN_TAG
            "Wizard" -> WIZARD_SCREEN_TAG
            "Danas" -> DANAS_SCREEN_TAG
            "CheckIn" -> CHECKIN_SCREEN_TAG
            "PostWorkout" -> POSTWORKOUT_SCREEN_TAG
            "Napredak" -> NAPREDAK_SCREEN_TAG
            "PrijaviProblem" -> PROBLEM_SCREEN_TAG
            "Evaluacija" -> EVALUATION_SCREEN_TAG
            "Lakat" -> LAKAT_SCREEN_TAG
            "LakatBol" -> LAKAT_PAIN_SCREEN_TAG
            else -> placeholderTag(name)
        }

    private fun bottomBarShown(): Boolean =
        composeRule.onAllNodes(hasTestTag(bottomBarTabTag(TopLevelTab.DANAS))).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun startJeDanasSaDonjomTrakom() {
        setShell()
        composeRule.onNodeWithTag(DANAS_SCREEN_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(bottomBarTabTag(TopLevelTab.DANAS)).assertIsSelected()
    }

    @Test
    fun svakaRutaImaEkran() {
        setShell()
        cases.forEach { case ->
            navigate(case.route)
            composeRule.onNodeWithTag(screenTag(case.name)).assertExists()
            if (case.bottomBar != null) {
                assertEquals("donja traka na ${case.name}", case.bottomBar, bottomBarShown())
            }
        }
    }

    @Test
    fun argumentiRuteStizuDoEkrana() {
        setShell()
        navigate(PlanWeek(cycleId = 7, index = 2))
        assertEquals(PlanWeek(cycleId = 7, index = 2), navController.currentBackStackEntry?.toRoute<PlanWeek>())
        navigate(PlanDay(day))
        assertEquals(PlanDay(day), navController.currentBackStackEntry?.toRoute<PlanDay>())
        assertEquals(day, PlanDay(day).localDate)
        navigate(Evaluacija(cycleId = 42))
        assertEquals(Evaluacija(cycleId = 42), navController.currentBackStackEntry?.toRoute<Evaluacija>())
    }

    @Test
    fun dijalogNeSkrivaDonjuTrakuEkranaIspod() {
        setShell()
        navigate(CheckIn)
        composeRule.onNodeWithTag(CHECKIN_SCREEN_TAG).assertExists()
        assertEquals(true, bottomBarShown())
        navigate(Trening(day))
        navigate(PostWorkout(day))
        composeRule.onNodeWithTag(POSTWORKOUT_SCREEN_TAG).assertExists()
        assertFalse(bottomBarShown())
    }

    @Test
    fun dugmeNazadVracaNaPrethodniEkran() {
        setShell()
        navigate(Trening(day))
        composeRule.onNodeWithText("Nazad").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(DANAS_SCREEN_TAG).assertIsDisplayed()
    }

    @Test
    fun nazadNaPrvomEkranuVracaFalseIOstavljaDanas() {
        setShell()
        val navigator = AppNavigator(navController)
        var result = true
        composeRule.runOnUiThread { result = navigator.back() }
        composeRule.waitForIdle()
        assertFalse(result)
        composeRule.onNodeWithTag(DANAS_SCREEN_TAG).assertIsDisplayed()
    }

    @Test
    fun nazadNaWizarduBezPrethodnogEkranaVracaFalse() {
        setShell()
        val navigator = AppNavigator(navController)
        composeRule.runOnUiThread {
            navController.navigate(Wizard(step = "goals")) {
                popUpTo(DanasGraph) { inclusive = true }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(WIZARD_SCREEN_TAG).assertIsDisplayed()
        var result = true
        composeRule.runOnUiThread { result = navigator.back() }
        composeRule.waitForIdle()
        assertFalse(result)
        composeRule.onNodeWithTag(WIZARD_SCREEN_TAG).assertIsDisplayed()
    }

    @Test
    fun nazadSaDubljegEkranaVracaTrueIPrethodniEkran() {
        setShell()
        val navigator = AppNavigator(navController)
        navigate(Trening(day))
        var result = false
        composeRule.runOnUiThread { result = navigator.back() }
        composeRule.waitForIdle()
        assertTrue(result)
        composeRule.onNodeWithTag(DANAS_SCREEN_TAG).assertIsDisplayed()
    }

    @Test
    fun taboviOtvarajuSvojGrafIPamteIzbor() {
        setShell()
        val expected =
            mapOf(
                TopLevelTab.PLAN to "Plan",
                TopLevelTab.NAPREDAK to "Napredak",
                TopLevelTab.PODESAVANJA to "Podesavanja",
                TopLevelTab.DANAS to "Danas",
            )
        expected.forEach { (tab, placeholder) ->
            composeRule.onNodeWithTag(bottomBarTabTag(tab)).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(screenTag(placeholder)).assertIsDisplayed()
            composeRule.onNodeWithTag(bottomBarTabTag(tab)).assertIsSelected()
            TopLevelTab.entries.filter { it != tab }.forEach {
                composeRule.onNodeWithTag(bottomBarTabTag(it)).assertIsNotSelected()
            }
        }
        // Plan pamti dubinu: povratak na tab vraca poslednji ekran u njemu
        composeRule.onNodeWithTag(bottomBarTabTag(TopLevelTab.PLAN)).performClick()
        navigate(PlanCycle(id = 3))
        composeRule.onNodeWithTag(bottomBarTabTag(TopLevelTab.DANAS)).performClick()
        composeRule.onNodeWithTag(bottomBarTabTag(TopLevelTab.PLAN)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(planScreenTag("PlanCycle")).assertIsDisplayed()
    }

    /** D236: ekran otvoren pravo sa Danas (pre prvog prelaska na tab) ne sme da se "zalepi" za tab Danas. */
    @Test
    fun tabDanasVracaNaDanasSaEkranaOtvorenogPravoSaDanas() {
        setShell()
        navigate(PlanDay(day))
        composeRule.onNodeWithTag(bottomBarTabTag(TopLevelTab.PLAN)).assertIsSelected()
        tapTab(TopLevelTab.DANAS)
        composeRule.onNodeWithTag(DANAS_SCREEN_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(bottomBarTabTag(TopLevelTab.DANAS)).assertIsSelected()
        // Tab Plan i dalje pamti taj ekran.
        tapTab(TopLevelTab.PLAN)
        composeRule.onNodeWithTag(planScreenTag("PlanDay")).assertIsDisplayed()
        tapTab(TopLevelTab.DANAS)
        composeRule.onNodeWithTag(DANAS_SCREEN_TAG).assertIsDisplayed()
    }

    @Test
    fun tabDanasVracaNaDanasIKadSeIzmedjuOtvoriDrugiTab() {
        setShell()
        navigate(Backup)
        tapTab(TopLevelTab.NAPREDAK)
        tapTab(TopLevelTab.DANAS)
        composeRule.onNodeWithTag(DANAS_SCREEN_TAG).assertIsDisplayed()
        tapTab(TopLevelTab.PODESAVANJA)
        composeRule.onNodeWithTag(BACKUP_SCREEN_TAG).assertIsDisplayed()
    }

    private fun tapTab(tab: TopLevelTab) {
        composeRule.onNodeWithTag(bottomBarTabTag(tab)).performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun natpisiDonjeTrakeSuCeliNaNormalnomFontu() {
        setShell()
        assertLabelsFullyVisible(1f)
    }

    @Test
    fun natpisiDonjeTrakeSuCeliNaFontScale2() {
        setShell(fontScale = 2f)
        assertLabelsFullyVisible(2f)
    }

    private fun assertLabelsFullyVisible(fontScale: Float) {
        val labels =
            mapOf(
                TopLevelTab.DANAS to "Danas",
                TopLevelTab.PLAN to "Plan",
                TopLevelTab.NAPREDAK to "Napredak",
                TopLevelTab.PODESAVANJA to "Podešavanja",
            )
        // veličina natpisa na fontScale 1.0 u pikselima: ispod toga natpis nikad ne sme da padne
        val normalPx = labelFontSp * baseDensity
        labels.forEach { (tab, label) ->
            val node =
                composeRule.onNode(
                    hasText(label) and hasAnyAncestor(hasTestTag(bottomBarTabTag(tab))),
                    useUnmergedTree = true,
                )
            node.assertIsDisplayed()
            val semantics = node.fetchSemanticsNode()
            val layouts = mutableListOf<TextLayoutResult>()
            semantics.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            val layout = layouts.single()
            assertEquals("natpis '$label' je u jednom redu", 1, layout.lineCount)
            assertFalse("natpis '$label' prelazi visinu", layout.didOverflowHeight)
            assertFalse("natpis '$label' prelazi širinu taba", layout.didOverflowWidth)
            // stvarna veličina (posle auto-size): nikad sitnija od normalne, a raste sa fontom
            val actualPx =
                with(layout.layoutInput.density) {
                    layout.layoutInput.style.fontSize
                        .toPx()
                }
            assertTrue("natpis '$label' je sitniji od normalnog: $actualPx < $normalPx", actualPx >= normalPx - 0.5f)
            if (fontScale == 1f) {
                assertEquals("natpis '$label' na 1.0 je normalan", normalPx, actualPx, 0.5f)
            }
            // natpis stoji unutar taba i unutar širine ekrana
            val tab = composeRule.onNodeWithTag(bottomBarTabTag(tab)).fetchSemanticsNode().boundsInRoot
            val bounds = semantics.boundsInRoot
            assertTrue(
                "natpis '$label' izlazi iz taba: $bounds u $tab",
                bounds.left >= tab.left - 1f && bounds.right <= tab.right + 1f,
            )
        }
    }
}
