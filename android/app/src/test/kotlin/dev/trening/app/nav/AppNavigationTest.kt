package dev.trening.app.nav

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
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.backup.Backup
import dev.trening.app.feature.backup.Restore
import dev.trening.app.feature.checkin.CheckIn
import dev.trening.app.feature.checkin.PostWorkout
import dev.trening.app.feature.danas.Danas
import dev.trening.app.feature.evaluacija.Evaluacija
import dev.trening.app.feature.kljuc.KljucNevazi
import dev.trening.app.feature.lakat.Lakat
import dev.trening.app.feature.lakat.PrijaviProblem
import dev.trening.app.feature.napredak.Napredak
import dev.trening.app.feature.plan.Plan
import dev.trening.app.feature.plan.PlanCycle
import dev.trening.app.feature.plan.PlanDay
import dev.trening.app.feature.plan.PlanWeek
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
import dev.trening.app.feature.podesavanja.ZvukIVibracija
import dev.trening.app.feature.test.TestDan
import dev.trening.app.feature.trening.Trening
import dev.trening.app.feature.wizard.Wizard
import dev.trening.app.time.FakeAppClock
import dev.trening.app.ui.placeholderTag
import dev.trening.designsystem.theme.TgTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
            Case(PrijaviProblem, "PrijaviProblem", false),
            Case(Evaluacija(cycleId = 7), "Evaluacija", false),
            Case(KljucNevazi, "KljucNevazi", false),
        )

    private fun setShell(fontScale: Float = 1f) {
        val app = AppContainer(ApplicationProvider.getApplicationContext(), clock = FakeAppClock())
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TgTheme {
                    navController = rememberNavController()
                    AppShell(app = app, session = SessionContainer(), navController = navController)
                }
            }
        }
    }

    private fun navigate(route: AppRoute) {
        composeRule.runOnUiThread { navController.navigate(route) }
        composeRule.waitForIdle()
    }

    private fun bottomBarShown(): Boolean =
        composeRule.onAllNodes(hasTestTag(bottomBarTabTag(TopLevelTab.DANAS))).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun startJeDanasSaDonjomTrakom() {
        setShell()
        composeRule.onNodeWithTag(placeholderTag("Danas")).assertIsDisplayed()
        composeRule.onNodeWithTag(bottomBarTabTag(TopLevelTab.DANAS)).assertIsSelected()
    }

    @Test
    fun svakaRutaImaPlaceholder() {
        setShell()
        cases.forEach { case ->
            navigate(case.route)
            composeRule.onNodeWithTag(placeholderTag(case.name)).assertExists()
            if (case.bottomBar != null) {
                assertEquals("donja traka na ${case.name}", case.bottomBar, bottomBarShown())
            }
        }
    }

    @Test
    fun argumentiRuteStizuDoEkrana() {
        setShell()
        navigate(PlanWeek(cycleId = 7, index = 2))
        composeRule.onNodeWithText("cycleId: 7, index: 2").assertExists()
        navigate(PlanDay(day))
        composeRule.onNodeWithText("date: 2026-11-16").assertExists()
        assertEquals(day, PlanDay(day).localDate)
        navigate(Evaluacija(cycleId = 42))
        composeRule.onNodeWithText("cycleId: 42").assertExists()
    }

    @Test
    fun dijalogNeSkrivaDonjuTrakuEkranaIspod() {
        setShell()
        navigate(CheckIn)
        composeRule.onNodeWithTag(placeholderTag("CheckIn")).assertExists()
        assertEquals(true, bottomBarShown())
        navigate(Trening(day))
        navigate(PostWorkout(day))
        composeRule.onNodeWithTag(placeholderTag("PostWorkout")).assertExists()
        assertFalse(bottomBarShown())
    }

    @Test
    fun dugmeNazadVracaNaPrethodniEkran() {
        setShell()
        navigate(Trening(day))
        composeRule.onNodeWithText("Nazad").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(placeholderTag("Danas")).assertIsDisplayed()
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
            composeRule.onNodeWithTag(placeholderTag(placeholder)).assertIsDisplayed()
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
        composeRule.onNodeWithTag(placeholderTag("PlanCycle")).assertIsDisplayed()
    }

    @Test
    fun natpisiDonjeTrakeSuCeliNaNormalnomFontu() {
        setShell()
        assertLabelsFullyVisible()
    }

    @Test
    fun natpisiDonjeTrakeSuCeliNaFontScale2() {
        setShell(fontScale = 2f)
        assertLabelsFullyVisible()
    }

    private fun assertLabelsFullyVisible() {
        val labels =
            mapOf(
                TopLevelTab.DANAS to "Danas",
                TopLevelTab.PLAN to "Plan",
                TopLevelTab.NAPREDAK to "Napredak",
                TopLevelTab.PODESAVANJA to "Podešavanja",
            )
        labels.forEach { (tab, label) ->
            val node =
                composeRule.onNode(
                    hasText(label) and hasAnyAncestor(hasTestTag(bottomBarTabTag(tab))),
                    useUnmergedTree = true,
                )
            node.assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            node
                .fetchSemanticsNode()
                .config[SemanticsActions.GetTextLayoutResult]
                .action
                ?.invoke(layouts)
            val layout = layouts.single()
            assertFalse("natpis '$label' je odsecen", layout.hasVisualOverflow)
            assertEquals("natpis '$label' je u jednom redu", 1, layout.lineCount)
        }
    }
}
