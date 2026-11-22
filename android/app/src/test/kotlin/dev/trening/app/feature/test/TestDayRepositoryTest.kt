package dev.trening.app.feature.test

import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.SessionContainer
import dev.trening.app.time.FakeAppClock
import dev.trening.data.db.TreningDatabase
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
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

@RunWith(RobolectricTestRunner::class)
class TestDayRepositoryTest {
    private lateinit var database: TreningDatabase
    private lateinit var repository: TestDayRepository
    private val day = TestDanFixture.monday.plusDays(5)

    @Before
    fun setUp() {
        database = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
        repository = TestDayRepository(SessionContainer(database), FakeAppClock())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `beep nivo ide u bateriju koja pokriva datum i ispravka je ponovni upis`() =
        runBlocking {
            val battery = TestDanFixture.insert(database)
            assertEquals(SaveOutcome.SAVED, repository.recordBeep(day, TestCode.BEEP_Z, 7))
            assertEquals(SaveOutcome.SAVED, repository.recordBeep(day, TestCode.BEEP_Z, 9))
            val rows = database.testDao().observationsOf(battery)
            assertEquals(1, rows.size)
            assertEquals(9, rows.single().observedLevel)
            assertNull(rows.single().estimatedMax)
        }

    @Test
    fun `beep van test nedelje, za obican test ili u zakljucanu bateriju nista ne upisuje`() =
        runBlocking {
            assertEquals(SaveOutcome.NO_BATTERY, repository.recordBeep(day, TestCode.BEEP_Z, 7))
            val battery = TestDanFixture.insert(database, status = TestBatteryStatus.LOCKED)
            assertEquals(SaveOutcome.INVALID, repository.recordBeep(day, TestCode.Z, 7))
            assertEquals(SaveOutcome.LOCKED, repository.recordBeep(day, TestCode.BEEP_Z, 7))
            assertEquals(SaveOutcome.NO_BATTERY, repository.recordBeep(day.plusDays(30), TestCode.BEEP_Z, 7))
            assertTrue(database.testDao().observationsOf(battery).isEmpty())
        }

    @Test
    fun `masa van opsega se odbija`() =
        runBlocking {
            assertFalse(repository.saveBodyMass(day, 10_000))
            assertFalse(repository.saveBodyMass(day, 300_000))
            assertTrue(repository.saveBodyMass(day, 80_000))
            assertEquals(80_000, database.profileDao().bodyMetric(day)?.massG)
        }

    @Test
    fun `parsiranje mase`() {
        assertEquals(82_500, parseKg("82,5"))
        assertEquals(82_500, parseKg(" 82.5 "))
        assertNull(parseKg("abc"))
        assertNull(parseKg("0"))
        assertEquals("82,5", formatKg(82_500))
    }
}
