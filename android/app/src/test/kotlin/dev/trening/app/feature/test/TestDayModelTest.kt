package dev.trening.app.feature.test

import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.data.repo.requiredTestCodes
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.Goal
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.trainingmax.TestRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Model dana test nedelje (T063): lista testova iz `resolveTests`, stanja, izvedene vrednosti, guma, lakat. */
class TestDayModelTest {
    private val monday = LocalDate.of(2026, 11, 16)
    private val now = Instant.parse("2026-11-16T08:00:00Z")

    private fun battery(
        status: TestBatteryStatus = TestBatteryStatus.PLANNED,
        kind: TestBatteryKind = TestBatteryKind.INITIAL,
    ) = TestBatteryEntity(
        id = 1,
        cycleId = 1,
        kind = kind,
        status = status,
        startDate = monday,
        endDate = monday.plusDays(6),
        lockedAt = if (status == TestBatteryStatus.LOCKED) now else null,
        createdAt = now,
    )

    private fun observation(
        code: TestCode,
        reps: Int? = null,
        level: Int? = null,
        rir: Int? = null,
        band: String? = null,
        protocol: TestProtocol = TestProtocol.MAX,
        status: TestResultStatus = TestResultStatus.OBSERVED,
    ) = TestObservationEntity(
        batteryId = 1,
        testCode = code,
        protocolCode = protocol.code,
        protocolVersion = 1,
        exerciseCode = ExerciseCode.ZGIB.code,
        method = protocol,
        resultStatus = status,
        observedReps = reps,
        observedLevel = level,
        reportedRir = rir,
        estimatedMax = if (reps != null && rir != null) reps + rir else null,
        bandLabel = band,
        conditionsHash = "k",
        observedAt = now,
        createdAt = now,
        updatedAt = now,
    )

    private fun input(
        day: Int = 0,
        goal: Goal = Goal.MAX,
        elbow: Boolean = false,
        observations: List<TestObservationEntity> = emptyList(),
        previous: List<TestRecord> = emptyList(),
        required: Set<TestCode>? = null,
        status: TestBatteryStatus = TestBatteryStatus.PLANNED,
        kind: TestBatteryKind = TestBatteryKind.INITIAL,
        schedule: Schedule? = SCHEDULE,
        dips: DipsPhase? = null,
    ) = TestDayInput(
        date = monday.plusDays(day.toLong()),
        battery = battery(status, kind),
        requiredCodes = required,
        goal = goal,
        nextGoal = null,
        elbowMode = elbow,
        elbowPhase = if (elbow) ElbowPhase.L1 else null,
        dipsPhase = dips,
        schedule = schedule,
        observations = observations,
        previous = previous,
        bodyMassG = null,
        config = RuleConfigs.current,
        zone = ZoneOffset.UTC,
    )

    /** Dani lakat varijante koji imaju testove (ostali su pregled cele nedelje). */
    private fun elbowTestDays(observations: List<TestObservationEntity> = emptyList()) =
        (0..6).map { buildTestDay(input(day = it, elbow = true, observations = observations)) }.filter { !it.reviewDay }

    private fun TestDayModel.card(code: TestCode) = cards.single { it.code == code }

    @Test
    fun `prvi dan normalne nedelje ima AZ, P i A bez unosa`() {
        val model = buildTestDay(input())
        assertEquals(listOf(TestCode.AZ, TestCode.P, TestCode.A), model.cards.map { it.code })
        assertTrue(model.cards.all { it.state == TestCardState.TODO })
        assertEquals(1, model.dayNumber)
        assertFalse(model.reviewDay)
        assertFalse(model.elbowMode)
        assertEquals(0, model.entered)
        assertTrue(model.required >= 3)
    }

    @Test
    fun `uneti test je gotov, a izvedene baze su oznacene kao izvedene`() {
        val model =
            buildTestDay(
                input(
                    day = 1,
                    observations = listOf(observation(TestCode.Z, reps = 20), observation(TestCode.AZ, reps = 6)),
                ),
            )
        val z = model.card(TestCode.Z)
        assertEquals(TestCardState.DONE, z.state)
        assertEquals(20, z.result?.reps)
        assertNull(z.result?.estimated)
        val derived = model.derived.associateBy { it.code }
        assertEquals(16, derived.getValue(TestCode.N).value)
        assertEquals(TestCode.Z, derived.getValue(TestCode.N).from)
        assertFalse(derived.getValue(TestCode.N).fromPrevious)
        assertTrue(TestCode.Z !in derived.keys)
        assertTrue(model.entered >= 1)
    }

    @Test
    fun `ispod minimuma bez gume trazi ponovni test sa gumom, sa gumom ne`() {
        val low = buildTestDay(input(day = 1, observations = listOf(observation(TestCode.Z, reps = 3))))
        val card = low.card(TestCode.Z)
        assertTrue(card.bandRetest)
        assertEquals(5, card.minimum)

        val withBand =
            buildTestDay(input(day = 1, observations = listOf(observation(TestCode.Z, reps = 6, band = "crvena"))))
        assertFalse(withBand.card(TestCode.Z).bandRetest)
        assertEquals("crvena", withBand.card(TestCode.Z).result?.bandLabel)

        val enough = buildTestDay(input(day = 1, observations = listOf(observation(TestCode.Z, reps = 5))))
        assertFalse(enough.card(TestCode.Z).bandRetest)
    }

    @Test
    fun `beep test je nivo bez RIR-a i bez minimuma`() {
        val model =
            buildTestDay(
                input(
                    day = 5,
                    goal = Goal.IZDRZLJIVOST,
                    observations = listOf(observation(TestCode.BEEP_Z, level = 7, protocol = TestProtocol.BEEP)),
                ),
            )
        val beep = model.card(TestCode.BEEP_Z)
        assertTrue(beep.isBeep)
        assertFalse(beep.needsRir)
        assertNull(beep.minimum)
        assertEquals(7, beep.result?.level)
        assertNull(beep.result?.estimated)
        assertEquals(TestCardState.DONE, beep.state)
    }

    @Test
    fun `lakat varijanta ima samo dozvoljene testove, RIR i bez izraza tehnicki otkaz`() {
        // Raspored: pon, sre, pet upper (nikad dva dana vuce zaredom), uto i cet noge.
        val first = buildTestDay(input(day = 0, elbow = true))
        assertTrue(first.elbowMode)
        assertNull(first.dayNumber)
        val all = elbowTestDays().flatMap { it.cards }
        val forbidden =
            setOf(TestCode.AZ, TestCode.Zs, TestCode.Ns, TestCode.P, TestCode.Ps, TestCode.BEEP_Z, TestCode.BEEP_P)
        assertTrue(all.none { it.code in forbidden })
        val pulls = all.filter { it.code in setOf(TestCode.Z, TestCode.A, TestCode.N) }
        assertEquals(3, pulls.size)
        pulls.forEach {
            assertEquals(TestProtocol.SUBMAKS_RIR, it.protocol)
            assertTrue(it.needsRir)
            assertEquals(2, it.targetRir)
        }
        all.forEach { assertFalse(it.instructions, it.instructions.lowercase().contains("tehničk")) }
        assertTrue(all.first { it.code == TestCode.Z }.instructions.contains("ne do otkaza"))
        // push i noge nisu submaksimalni po RIR-u
        assertFalse(all.first { it.code == TestCode.S }.needsRir)
    }

    @Test
    fun `lakat testovi koji se ne rade su samo oznaceni, a odlozen P ima razlog`() {
        val model = buildTestDay(input(elbow = true))
        assertTrue(model.notTested.toString(), model.notTested.containsAll(listOf(TestCode.AZ, TestCode.Zs)))
        assertTrue(model.deferred.any { it.code == TestCode.P })
        assertTrue(model.cards.none { it.code == TestCode.P })

        val deferred = buildTestDay(input(dips = DipsPhase.P1))
        val p = deferred.deferred.single { it.code == TestCode.P }
        assertEquals(TestCardState.DEFERRED, p.state)
        assertNotNull(p.note)
        assertTrue(deferred.cards.none { it.code == TestCode.P })
    }

    @Test
    fun `lakat submaksimalni rezultat daje procenu koja nije rekord`() {
        val saved = observation(TestCode.Z, reps = 10, rir = 2, protocol = TestProtocol.SUBMAKS_RIR)
        val z =
            elbowTestDays(listOf(saved))
                .flatMap { it.cards }
                .single { it.code == TestCode.Z }
        assertEquals(TestCardState.DONE, z.state)
        assertEquals(10, z.result?.reps)
        assertEquals(2, z.result?.rir)
        assertEquals(12, z.result?.estimated)
    }

    @Test
    fun `dan bez testova je pregled cele nedelje`() {
        val model = buildTestDay(input(day = 6))
        assertTrue(model.reviewDay)
        assertTrue(model.cards.size >= 7)
        assertTrue(model.cards.any { it.code == TestCode.Z })
    }

    @Test
    fun `zakljucana baterija ne dozvoljava izmenu`() {
        assertTrue(buildTestDay(input(status = TestBatteryStatus.LOCKED)).locked)
        assertTrue(buildTestDay(input(status = TestBatteryStatus.CANCELLED)).locked)
        assertFalse(buildTestDay(input(status = TestBatteryStatus.IN_PROGRESS)).locked)
        assertFalse(buildTestDay(input()).locked)
    }

    @Test
    fun `lista potrebnih kodova sakriva test koji nije potreban`() {
        val model = buildTestDay(input(required = setOf(TestCode.AZ, TestCode.A)))
        assertEquals(listOf(TestCode.AZ, TestCode.A), model.cards.map { it.code })
    }

    @Test
    fun `preuzet rezultat prethodnog testa se ne ponavlja`() {
        val previous =
            listOf(
                TestRecord(
                    testCode = TestCode.AZ,
                    protocol = TestProtocol.MAX,
                    status = TestResultStatus.OBSERVED,
                    date = monday.minusDays(60),
                    observedReps = 8,
                ),
            )
        val model = buildTestDay(input(previous = previous))
        assertEquals(TestCardState.REUSED, model.card(TestCode.AZ).state)
        assertEquals(TestCardState.TODO, model.card(TestCode.A).state)
    }

    @Test
    fun `izgled koristi kalibraciju sa RIR-om`() {
        val calibrated = (0..6).flatMap { buildTestDay(input(day = it, goal = Goal.IZGLED)).cards }
        assertTrue(calibrated.any { it.protocol == TestProtocol.KALIBRACIJA && it.needsRir })
    }

    @Test
    fun `lakat bez upper dana je greska rasporeda`() {
        val noUpper = ScheduleDay.entries.associateWith { ScheduleSlot.ODMOR }
        assertThrows(EngineException::class.java) {
            buildTestDay(input(elbow = true, schedule = noUpper))
        }
    }

    @Test
    fun `parsiranje potrebnih kodova je blago`() {
        fun codes(json: String) = battery().copy(requiredCodesJson = json).requiredTestCodes()
        assertEquals(setOf(TestCode.Z, TestCode.A), codes("""["Z","A","nepoznat"]"""))
        assertEquals(setOf(TestCode.Z), codes("""[{"testCode":"Z"}]"""))
        assertNull(codes("[]"))
        assertNull(codes("nije json"))
        assertNull(codes("{}"))
    }

    private companion object {
        val SCHEDULE: Schedule =
            mapOf(
                ScheduleDay.PON to ScheduleSlot.UPPER,
                ScheduleDay.UTO to ScheduleSlot.NOGE,
                ScheduleDay.SRE to ScheduleSlot.UPPER,
                ScheduleDay.CET to ScheduleSlot.NOGE,
                ScheduleDay.PET to ScheduleSlot.UPPER,
                ScheduleDay.SUB to ScheduleSlot.ODMOR,
                ScheduleDay.NED to ScheduleSlot.ODMOR,
            )
    }
}
