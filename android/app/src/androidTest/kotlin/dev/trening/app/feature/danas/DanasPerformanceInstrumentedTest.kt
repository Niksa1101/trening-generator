package dev.trening.app.feature.danas

import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.time.AppClock
import dev.trening.data.db.TreningDatabase
import dev.trening.data.security.DatabaseOpener
import dev.trening.data.security.OpenResult
import dev.trening.designsystem.theme.TgTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/**
 * PRD 2 / 7: "Danas" se otvara za manje od 1 s posle otključavanja. Baza je prava SQLCipher datoteka sa podacima
 * za oko 52 nedelje (4 ciklusa, ~455 dana plana, treninzi, check-in-ovi, bol); meri se otvaranje baze, prvo učitavanje
 * (prelazi po datumu + čitanje + odluka) i prikaz glavne akcije. Rezultat ide u logcat (`DanasPerf`).
 */
@RunWith(AndroidJUnit4::class)
class DanasPerformanceInstrumentedTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "danas-perf-${UUID.randomUUID()}.db"
    private val opener = DatabaseOpener(context, name)
    private var database: TreningDatabase? = null

    private val clock =
        object : AppClock {
            override fun now(): Instant = Instant.parse("2026-11-16T08:00:00Z")

            override fun zone(): ZoneId = AppClock.DEFAULT_ZONE
        }

    @Before
    fun setUp() {
        val created = open().also { Danas52Weeks.insert(it) }
        created.close()
    }

    @After
    fun tearDown() {
        database?.close()
        context.deleteDatabase(name)
    }

    private fun open(): TreningDatabase {
        val key = ByteArray(KEY_SIZE) { (it * KEY_STEP + 7).toByte() }
        val result = opener.open(key)
        assertTrue("baza se mora otvoriti, a dobijeno $result", result is OpenResult.Success)
        return (result as OpenResult.Success).value.also { database = it }
    }

    @Test
    fun danasSeOtvaraZaManjeOdSekundeSa52NedeljePodataka() {
        val app = AppContainer(context, clock = clock)

        // Zaključan ekran je već komponovan (Compose i tema su zagrejani), pa se meri samo ono što dolazi posle otključavanja.
        var unlocked by mutableStateOf(false)
        var dependencies: DanasDependencies? = null
        compose.setContent {
            TgTheme {
                val ready = dependencies
                if (unlocked &&
                    ready != null
                ) {
                    DanasScreen(dependencies = ready, title = "Danas")
                } else {
                    Text("Zaključano")
                }
            }
        }
        compose.waitForIdle()

        val start = System.nanoTime()
        val db = open()
        val openedAt = System.nanoTime()
        dependencies = DanasDependencies(app, SessionContainer(db))
        unlocked = true
        compose.waitUntil(WAIT_MS) {
            compose.onAllNodes(hasTestTag(DANAS_ACTION_TAG)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag(DANAS_ACTION_TAG).assertExists()
        val renderedAt = System.nanoTime()

        val openMs = (openedAt - start) / NANOS_PER_MS
        val renderMs = (renderedAt - openedAt) / NANOS_PER_MS
        val totalMs = (renderedAt - start) / NANOS_PER_MS

        // Toplo: ponovno učitavanje iste slike (ekran se vraća u fokus).
        val warm =
            List(WARM_RUNS) {
                val t = System.nanoTime()
                runBlocking { checkNotNull(dependencies).loader.load() }
                (System.nanoTime() - t) / NANOS_PER_MS
            }
        val firstCycleDays = runBlocking { db.planDao().daysOfVersion(1).size }

        val summary =
            "open=${openMs}ms render=${renderMs}ms total=${totalMs}ms warmLoads=$warm planDaysCycle1=$firstCycleDays"
        Log.i(TAG, summary)
        InstrumentationRegistry.getInstrumentation().sendStatus(
            0,
            Bundle().apply { putString("danas_perf", summary) },
        )

        assertEquals(DANAS_PLAN_DAYS_CYCLE_1, firstCycleDays)
        assertTrue("Danas posle otključavanja traje $totalMs ms (cilj < 1000 ms): $summary", totalMs < LIMIT_MS)
    }

    private companion object {
        const val TAG = "DanasPerf"
        const val KEY_SIZE = 32
        const val KEY_STEP = 31
        const val WAIT_MS = 10_000L
        const val LIMIT_MS = 1_000L
        const val NANOS_PER_MS = 1_000_000L
        const val WARM_RUNS = 5
        const val DANAS_PLAN_DAYS_CYCLE_1 = Danas52Weeks.WEEKS_PAST_CYCLE * 7
    }
}
