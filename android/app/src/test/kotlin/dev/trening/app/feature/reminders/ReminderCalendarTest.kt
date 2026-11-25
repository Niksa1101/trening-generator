package dev.trening.app.feature.reminders

import androidx.test.core.app.ApplicationProvider
import dev.trening.app.feature.danas.DanasFixture
import dev.trening.data.db.TreningDatabase
import dev.trening.data.repo.ReminderCalendarReader
import dev.trening.engine.model.DayType
import dev.trening.engine.model.SessionStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReminderCalendarTest {
    @Test
    fun `calendar uses training days and the prior completed upper day in elbow mode`() =
        runBlocking {
            val db = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
            try {
                val fixture = DanasFixture(db)
                val upper = DanasFixture.today
                val legs = upper.plusDays(1)
                val rest = upper.plusDays(2)
                val test = upper.plusDays(3)
                val nextUpper = upper.plusDays(4)
                fixture.world()
                fixture.addDay(legs, DayType.NOGE)
                fixture.addDay(rest, DayType.ODMOR)
                fixture.addDay(test, DayType.TEST)
                fixture.addDay(nextUpper, DayType.UPPER)
                fixture.session(SessionStatus.COMPLETED)
                val reader = ReminderCalendarReader(db)

                assertTrue(reader.read(legs, nextUpper).elbowUpperDates.isEmpty())
                fixture.injury()
                val calendar = reader.read(legs, nextUpper)

                assertEquals(listOf(legs, nextUpper), calendar.trainingDates)
                assertEquals(listOf(upper, nextUpper), calendar.elbowUpperDates)
            } finally {
                db.close()
            }
        }
}
