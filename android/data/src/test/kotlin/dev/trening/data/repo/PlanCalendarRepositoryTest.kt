package dev.trening.data.repo

import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.PlanFixtures
import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.SessionStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** `PlanRepository.observeCalendar` (D235-plan: opseg, status, preklapanje, prazno) i `cycleIdOn` (D240-plan). */
@RunWith(RobolectricTestRunner::class)
class PlanCalendarRepositoryTest {
    private lateinit var db: TreningDatabase
    private lateinit var repository: PlanRepository
    private lateinit var world: TodayFixtures.World
    private val today = TodayFixtures.TODAY

    @Before
    fun prepare() {
        db = TestDatabases.inMemory()
        repository = PlanRepository(db)
        world = TodayFixtures.insert(db)
        TodayFixtures.addDay(db, world, today.plusDays(1), DayType.ODMOR)
        TodayFixtures.addDay(db, world, today.plusDays(2), DayType.UPPER)
        TodayFixtures.addDay(db, world, today.plusDays(10), DayType.UPPER)
    }

    @After
    fun close() = db.close()

    private fun calendar(
        cycleIds: List<Long>,
        from: LocalDate = today,
        to: LocalDate = today.plusDays(5),
    ): List<CalendarDaySummary> = runBlocking { repository.observeCalendar(cycleIds, from, to).first() }

    @Test
    fun `vraca samo vazece dane u opsegu, po datumu`() {
        val days = calendar(listOf(world.base.cycle))
        assertEquals(listOf(today, today.plusDays(1), today.plusDays(2)), days.map { it.date })
        assertTrue(days.all { it.cycleId == world.base.cycle })
        assertEquals(DayType.ODMOR, days[1].day.dayType)
    }

    @Test
    fun `status dolazi iz sesije, a dan bez sesije je planiran`() {
        TodayFixtures.session(db, world, today, SessionStatus.COMPLETED)
        val days = calendar(listOf(world.base.cycle)).associateBy { it.date }
        assertEquals(SessionStatus.COMPLETED, days.getValue(today).status)
        assertEquals(SessionStatus.PLANNED, days.getValue(today.plusDays(2)).status)
    }

    @Test
    fun `kod preklapanja ciklusa vazi veci cycleId`() {
        val overlap = today.plusDays(2)
        val second = insertSecondCycle(overlap)
        val days = calendar(listOf(second, world.base.cycle)).associateBy { it.date }
        assertEquals(second, days.getValue(overlap).cycleId)
        assertEquals("Drugi ciklus", days.getValue(overlap).day.title)
        assertEquals(world.base.cycle, days.getValue(today).cycleId)
        // Bez drugog ciklusa u spisku isti datum pripada prvom.
        assertEquals(world.base.cycle, calendar(listOf(world.base.cycle)).single { it.date == overlap }.cycleId)
    }

    @Test
    fun `prazan spisak ciklusa ili obrnut opseg daju prazan rezultat`() {
        assertEquals(emptyList<CalendarDaySummary>(), calendar(emptyList()))
        assertEquals(emptyList<CalendarDaySummary>(), calendar(listOf(world.base.cycle), today.plusDays(3), today))
        assertEquals(
            emptyList<CalendarDaySummary>(),
            calendar(listOf(world.base.cycle), today.plusDays(20), today.plusDays(30)),
        )
    }

    @Test
    fun `cycleIdOn nalazi ciklus datuma, kod preklapanja veci, a bez plana null`() {
        val overlap = today.plusDays(2)
        val second = insertSecondCycle(overlap)
        runBlocking {
            assertEquals(world.base.cycle, repository.cycleIdOn(today))
            assertEquals(second, repository.cycleIdOn(overlap))
            assertEquals(null, repository.cycleIdOn(today.plusDays(30)))
        }
    }

    private fun insertSecondCycle(date: LocalDate): Long =
        runBlocking {
            val cycleId =
                db.cycleDao().insertCycle(
                    MacrocycleFixtures.cycle(world.base.macrocycle, world.revision, 2, CycleStatus.COMPLETED),
                )
            val base = PlanFixtures.Cycle(world.base.ruleConfig, world.base.macrocycle, cycleId)
            val plan = db.planDao()
            val version = plan.insertPlanVersion(PlanFixtures.newVersion(base, status = DecisionStatus.CONFIRMED))
            val week = plan.insertPlanWeek(PlanFixtures.newWeek(version, cycleId, 1).copy(startDate = date))
            plan.insertPlanDay(
                TodayFixtures.day(version, week, cycleId, date, DayType.UPPER).copy(title = "Drugi ciklus"),
            )
            plan.activateDaysOfVersion(version)
            cycleId
        }
}
