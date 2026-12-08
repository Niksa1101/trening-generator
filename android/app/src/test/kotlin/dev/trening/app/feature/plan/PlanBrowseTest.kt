package dev.trening.app.feature.plan

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.AppShell
import dev.trening.data.db.TreningDatabase
import dev.trening.designsystem.theme.TgTheme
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

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlanBrowseTest {
    @get:Rule
    val compose = createComposeRule()
    private lateinit var database: TreningDatabase
    private var cycleId = 0L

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
    fun sacuvanaNedeljaSedamDanaISlojeviPlanaSaFontom2() {
        show(PlanCycle(cycleId))
        waitForText("Nedelja 1 · Trening")
        compose.onNodeWithText("Nedelja 1 · Trening").performScrollTo().performClick()
        waitForText("Ponedeljak, 16. novembar")
        compose.onNodeWithText("Ponedeljak, 16. novembar").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Delimično završen"),
        )
        compose.onNodeWithText("Performanse · L3 · P1", substring = true).assertExists()
        compose.onNodeWithText("Nedelja, 22. novembar").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Ponedeljak, 16. novembar").performScrollTo().performClick()
        waitForText("Početni plan")
        for (label in listOf("Početni plan", "Prilagođeni plan")) {
            compose.onNodeWithText(label).performScrollTo().assertIsDisplayed()
        }
        openBaseline()
        for (dose in listOf("2 × 12", "2 × 10", "Urađeno: 7 (1 od 2)")) {
            compose.onNodeWithText(dose, substring = true).assertExists()
        }
        compose
            .onAllNodes(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange),
            ).assertCountEquals(0)
        assertEquals(1, runBlocking { database.planDao().planVersionsOfCycle(cycleId).size })
        assertEquals(
            1,
            runBlocking {
                database.sessionDao().sessionsInRange(cycleId, PlanScreenFixture.date, PlanScreenFixture.date).size
            },
        )
    }

    @Test
    fun sacuvaniMaxxingIFormulaSaGumomZamenomIIzmenom() {
        show(PlanDay(PlanScreenFixture.date.toString(), cycleId))
        waitForText("MAXXING")
        openBaseline()
        val notations =
            listOf(
                "3 × (4 + 5s TH + 3 + 5s TH + 2)",
                "3 × (4 + 5s BH + 3 + 5s BH + 2)",
                "Penalty set:",
                "Krug 1–5: 9 / 8 / 8 / 7 / 6",
            )
        for (notation in notations) {
            compose.onNodeWithText(notation, substring = true).performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithText("2 × 10", substring = true).performScrollTo().performClick()
        val details = hasAnyAncestor(hasTestTag(PLAN_ITEM_DETAILS_TAG))
        for (text in listOf(
            "⌈50% × TM S 20⌉ = 10",
            "Guma plava",
            "Umesto propadanja, zadrži položaj.",
            "Smanjeno po tvom izboru.",
            "Pre Ponavljanja 12",
            "Posle Ponavljanja 10",
        )) {
            compose.onNode(details and hasText(text)).assertExists()
        }
    }

    /** Početni plan je na ekranu dana sklopljen (D240-plan). */
    private fun openBaseline() {
        compose.onNodeWithText("Prikaži početni plan").performScrollTo().performClick()
    }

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
}
