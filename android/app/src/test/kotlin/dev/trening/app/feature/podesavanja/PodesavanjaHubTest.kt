package dev.trening.app.feature.podesavanja

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.backup.BACKUP_SCREEN_TAG
import dev.trening.app.feature.backup.RESTORE_SCREEN_TAG
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.AppShell
import dev.trening.app.time.FakeAppClock
import dev.trening.app.ui.placeholderTag
import dev.trening.data.db.TreningDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Hub Podešavanja (T056): svaki podekran je dostupan, a redovi su veliki i sa tekstom na `fontScale` 2.0. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PodesavanjaHubTest {
    @get:Rule
    val compose = createComposeRule()
    private lateinit var database: TreningDatabase
    private lateinit var controller: NavHostController

    /** Podekrani koji još čekaju implementaciju koriste tag zajedničkog placeholdera. */
    private val placeholders = setOf("MisicneGrupe")

    @Before
    fun prepare() {
        database = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
        val app = AppContainer(ApplicationProvider.getApplicationContext(), FakeAppClock())
        val session = SessionContainer(database)
        compose.showAtFontScale2 {
            controller = rememberNavController()
            AppShell(app, session, navController = controller)
        }
        navigate(Podesavanja)
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    private fun navigate(route: AppRoute) {
        compose.runOnUiThread { controller.navigate(route) }
        compose.waitForIdle()
    }

    private fun screenTag(routeName: String): String =
        when {
            routeName == "Restore" -> RESTORE_SCREEN_TAG
            routeName == "Backup" -> BACKUP_SCREEN_TAG
            routeName in placeholders -> placeholderTag(routeName)
            else -> podesavanjaScreenTag(routeName)
        }

    @Test
    fun hubNavodiPodekraneIzTech55ITreningIzF11() {
        val names = podesavanjaHubGroups.flatMap { group -> group.entries.map { it.routeName } }.toSet()
        assertEquals(
            setOf(
                "Backup",
                "Restore",
                "Bezbednost",
                "ZvukIVibracija",
                "Raspored",
                "Oprema",
                "Prioriteti",
                "StanjeIOgranicenja",
                "TolerisanaDoza",
                "RehabPrehab",
                "MisicneGrupe",
                "Podsetnici",
                "Napredno",
                "Podaci",
                "OAplikaciji",
            ),
            names,
        )
        assertEquals(names.size, podesavanjaHubGroups.sumOf { it.entries.size })
    }

    @Test
    fun svakiPodekranJeDostupanSaHubaIVracaSeNazad() {
        for (entry in podesavanjaHubGroups.flatMap { it.entries }) {
            compose.onNodeWithTag(podesavanjaScreenTag("Podesavanja")).assertIsDisplayed()
            compose.onNodeWithTag(podesavanjaHubItemTag(entry.routeName)).performScrollTo().performClick()
            compose.waitForIdle()
            compose.onNodeWithTag(screenTag(entry.routeName)).assertIsDisplayed()
            if (entry.routeName == "Podsetnici") {
                val labels = listOf("Provera spremnosti", "Jutarnji unos bola", "Podsetnik za backup")
                compose.waitUntil(5_000) {
                    compose.onAllNodesWithText(labels.first()).fetchSemanticsNodes().isNotEmpty()
                }
                labels.forEach { label -> compose.onNodeWithText(label).performScrollTo().assertIsDisplayed() }
            }
            compose.runOnUiThread { controller.popBackStack() }
            compose.waitForIdle()
        }
    }

    @Test
    fun redoviHubaSuNajmanje56dpSaTekstomNaFontScale2() {
        for (entry in podesavanjaHubGroups.flatMap { it.entries }) {
            compose
                .onNodeWithTag(podesavanjaHubItemTag(entry.routeName))
                .performScrollTo()
                .assertIsDisplayed()
                .assertHeightIsAtLeast(56.dp)
        }
        compose.assertNoHorizontalScroll()
    }
}
