package dev.trening.app.feature.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.SessionContainer
import dev.trening.data.db.TreningDatabase
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.repo.RetentionResult
import dev.trening.data.repo.RetentionRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.Instant

/** Lažna retencija: broji prolaze i govori koliko je dana "obrisala". */
private class FakeRetention(
    var daysDeleted: Int = 0,
) : RetentionRunner {
    var prunes = 0
    var vacuums = 0

    override suspend fun pruneRevisions(
        now: Instant,
        retention: Duration,
    ): RetentionResult {
        prunes++
        return RetentionResult(versionsPruned = if (daysDeleted > 0) 1 else 0, daysDeleted = daysDeleted)
    }

    override fun vacuum(): Boolean {
        vacuums++
        return true
    }
}

/** Retencija i `VACUUM` uz backup (DB 7.1): retencija samo u otvorenoj sesiji, `VACUUM` samo na punjaču. */
@RunWith(RobolectricTestRunner::class)
class BackupMaintenanceTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val now: Instant = Instant.parse("2026-12-20T10:00:00Z")
    private lateinit var db: TreningDatabase
    private lateinit var preferences: AppPreferences
    private lateinit var sessions: FakeSessionAccess
    private val retention = FakeRetention()
    private var charging = false

    @Before
    fun setUp() {
        db = inMemoryDatabase(context)
        preferences = AppPreferences(InMemoryPreferencesStore())
        sessions = FakeSessionAccess(SessionContainer(db))
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun maintenance() =
        BackupMaintenance(
            sessions = sessions,
            preferences = preferences,
            isCharging = { charging },
            io = Dispatchers.Unconfined,
            retentionOf = { retention },
        )

    @Test
    fun `prvi prolaz radi retenciju, pamti vreme i trazi VACUUM kad je nesto obrisano`() {
        retention.daysDeleted = 3

        val ran = runBlocking { maintenance().runIfDue(now) }

        assertTrue(ran)
        assertEquals(1, retention.prunes)
        runBlocking {
            assertEquals(now.toEpochMilli(), preferences.retentionLastRunAt.first())
            assertTrue(preferences.vacuumPending.first())
        }
        // Nema punjaca: VACUUM jos nije radio.
        assertEquals(0, retention.vacuums)
    }

    @Test
    fun `bez brisanja nema ni VACUUM-a`() {
        charging = true

        runBlocking { maintenance().runIfDue(now) }

        assertFalse(runBlocking { preferences.vacuumPending.first() })
        assertEquals(0, retention.vacuums)
    }

    @Test
    fun `VACUUM se izvrsava tek na punjacu i tada skida zastavicu`() {
        retention.daysDeleted = 2
        runBlocking { maintenance().runIfDue(now) }
        val later = now.plus(Duration.ofDays(7))

        // Bez punjaca: retencija radi, VACUUM ceka.
        runBlocking { maintenance().runIfDue(later) }
        assertTrue(runBlocking { preferences.vacuumPending.first() })
        assertEquals(0, retention.vacuums)

        charging = true
        retention.daysDeleted = 0
        val ran = runBlocking { maintenance().runIfDue(later.plus(Duration.ofHours(1))) }

        assertTrue(ran)
        assertEquals(1, retention.vacuums)
        assertFalse(runBlocking { preferences.vacuumPending.first() })
    }

    @Test
    fun `zatvorena sesija ne menja nista i retencija ostaje na redu`() {
        sessions.session = null

        val ran = runBlocking { maintenance().runIfDue(now) }

        assertFalse(ran)
        assertEquals(0, retention.prunes)
        assertNull(runBlocking { preferences.retentionLastRunAt.first() })
        assertTrue(runBlocking { maintenance().due(now) })
    }

    @Test
    fun `bez dospele retencije i bez VACUUM-a se sesija ni ne trazi`() {
        runBlocking { preferences.setRetentionLastRunAt(now.minus(Duration.ofDays(1)).toEpochMilli()) }

        val ran = runBlocking { maintenance().runIfDue(now) }

        assertFalse(ran)
        assertEquals(0, sessions.calls)
        assertFalse(runBlocking { maintenance().due(now) })
    }

    @Test
    fun `VACUUM koji ceka dospeva i pre sledece nedelje`() {
        runBlocking {
            preferences.setRetentionLastRunAt(now.toEpochMilli())
            preferences.setVacuumPending(true)
        }
        assertTrue(runBlocking { maintenance().due(now) })
        charging = true

        assertTrue(runBlocking { maintenance().runIfDue(now) })
        assertEquals(0, retention.prunes)
        assertFalse(runBlocking { preferences.vacuumPending.first() })
    }

    @Test
    fun `greska retencije ne ruši i ne pomera vreme prolaza`() {
        val failing =
            object : RetentionRunner {
                override suspend fun pruneRevisions(
                    now: Instant,
                    retention: Duration,
                ): RetentionResult = error("baza nedostupna")

                override fun vacuum() = false
            }
        val maintenance =
            BackupMaintenance(sessions, preferences, { charging }, Dispatchers.Unconfined) { failing }

        val ran = runBlocking { maintenance.runIfDue(now) }

        assertFalse(ran)
        assertNull(runBlocking { preferences.retentionLastRunAt.first() })
    }
}
