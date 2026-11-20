package dev.trening.data.db

import dev.trening.data.db.mapper.toGeneratedDay
import dev.trening.data.db.mapper.toGeneratedWeek
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.GeneratedPlan
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Dan iz parity `GeneratedPlan`-a prolazi kroz mapere, entitete i bazu i vraća se nepromenjen. */
@RunWith(RobolectricTestRunner::class)
class PlanRoundTripTest {
    private lateinit var db: TreningDatabase

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun roundTrip(name: String) =
        runBlocking {
            val expected: GeneratedPlan = ParityPlans.load(name)
            val base = PlanFixtures.insertCycle(db)
            val plan = db.planDao()
            val version = plan.insertPlanVersion(PlanFixtures.newVersion(base, status = DecisionStatus.PROPOSED))
            val dayIds = plan.insertGeneratedPlan(expected, version, base.cycle)
            assertEquals(expected.days.size, dayIds.size)

            val weeks = plan.planWeeks(version)
            assertEquals(expected.weeks, weeks.map { it.toGeneratedWeek() })
            val kindByIndex = weeks.associate { it.weekIndex to it.weekKind }
            val back =
                dayIds.map { id ->
                    checkNotNull(
                        plan.planDayTree(id),
                    ).toGeneratedDay(kindByIndex.getValue(checkNotNull(plan.planDay(id)).weekIndex))
                }
            for ((i, day) in expected.days.withIndex()) assertEquals("$name dan $i ${day.date}", day, back[i])
            assertTrue(expected.days.any { d -> d.blocks.any { it.items.isNotEmpty() } })
        }

    @Test
    fun `beast normalan ciklus`() = roundTrip("cycle-beast-normal-default-small")

    @Test
    fun `letnji normalan ciklus`() = roundTrip("cycle-letnji-normal-default-small")

    @Test
    fun `zimski normalan ciklus`() = roundTrip("cycle-zimski-normal-default-small")

    @Test
    fun `zimski lakat L4P4`() = roundTrip("cycle-zimski-elbow-L4P4-default-small")

    @Test
    fun `beast sa izostavljenim danom`() = roundTrip("cycle-beast-normal-omitted_day-small")

    @Test
    fun `letnji lakat L2P1 sa dva upper dana`() = roundTrip("cycle-letnji-elbow-L2P1-two_upper-small")
}
