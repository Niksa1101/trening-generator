package dev.trening.app.feature.checkin

import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.trening.TreningFixture
import dev.trening.app.feature.trening.TreningRepository
import dev.trening.app.time.FakeAppClock
import dev.trening.data.db.SetPerformance
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.InjuryStateEntity
import dev.trening.data.repo.CheckInAnswers
import dev.trening.data.repo.CheckInOutcome
import dev.trening.data.repo.CheckInRepository
import dev.trening.data.repo.CheckInResult
import dev.trening.data.repo.PainAnswer
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DataSource
import dev.trening.engine.model.DayType
import dev.trening.engine.model.InjuryActivationSource
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.SessionStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class CheckInRepositoryTest {
    private lateinit var database: TreningDatabase
    private lateinit var repository: CheckInRepository
    private lateinit var ids: TreningFixture.Ids
    private val date = TreningFixture.date
    private val now = Instant.parse("2026-11-16T07:30:00Z")
    private var keyCounter = 0

    @Before
    fun setUp() {
        database = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
        repository = CheckInRepository(database)
        ids = runBlocking { TreningFixture.insert(database) }
    }

    @After
    fun tearDown() = database.close()

    private val good =
        CheckInAnswers(sleepMin = 480, sleepQuality = 5, energy = 5, fatigue = 1, stress = 1)

    private fun submit(
        answers: CheckInAnswers,
        key: String = "k${keyCounter++}",
    ): CheckInOutcome = runBlocking { repository.submit(date, answers, key, now) }

    private fun saved(outcome: CheckInOutcome): CheckInResult = (outcome as CheckInOutcome.Saved).result

    private val sessions get() = database.sessionDao()
    private val plans get() = database.planDao()

    private fun session() = runBlocking { checkNotNull(sessions.sessionOn(date)) }

    private fun snapshot() = runBlocking { checkNotNull(sessions.snapshotOfSession(session().id)) }

    private fun planSets(): Int =
        runBlocking { checkNotNull(plans.currentPlanDayTree(ids.cycle, date)) }
            .blocks
            .sumOf { it.block.sets ?: 0 }

    private fun snapshotSets(): Int = snapshot().blocks.sumOf { it.block.sets ?: 0 }

    @Test
    fun `AT09 jedna losa noc uz dobar ostatak ne menja ciklus ni dozu`() {
        val result = saved(submit(good.copy(sleepMin = 300)))
        assertEquals(ReadinessStatus.YELLOW, result.status)
        assertTrue(result.changes.isEmpty())
        val session = session()
        assertEquals(SessionStatus.READY, session.status)
        assertEquals(ReadinessStatus.YELLOW, session.readinessStatus)
        assertEquals(planSets(), snapshotSets())
        assertTrue(runBlocking { sessions.adjustmentsOfSession(session.id) }.isEmpty())
        val cycle = runBlocking { database.cycleDao().activeCycle() }
        assertEquals(CycleStatus.TRAINING, cycle?.status)
        assertNull(runBlocking { plans.openProposal(session.cycleId) })
    }

    @Test
    fun `vise signala daje malu objasnjenu korekciju u snapshotu i izmene sa razlogom`() {
        val originalSets = planSets()
        val result = saved(submit(good.copy(sleepMin = 300, energy = 2, fatigue = 4)))
        assertEquals(ReadinessStatus.YELLOW, result.status)
        val change = result.changes.single { it.reason == ReasonCode.READINESS_YELLOW_MULTI }
        assertTrue(checkNotNull(change.args["sets"]).toInt() > 0)
        val session = session()
        assertEquals(SessionStatus.ADJUSTED, session.status)
        assertTrue(snapshotSets() < planSets())
        val rows = runBlocking { sessions.adjustmentsOfSession(session.id) }
        assertTrue(rows.isNotEmpty())
        assertTrue(rows.all { it.reasonCode == ReasonCode.READINESS_YELLOW_MULTI })
        // Izmena je vezana za dan snapshot-a, ne za odobren plan.
        val snapshotDay = checkNotNull(runBlocking { sessions.snapshotDay(session.id) })
        assertTrue(rows.all { it.planDayId == snapshotDay.id })
        // Odobren plan ostaje netaknut.
        assertEquals(originalSets, planSets())
    }

    @Test
    fun `ponovljen upis sa istim kljucem je idempotentan`() {
        val first = saved(submit(good.copy(energy = 2, fatigue = 4, sleepMin = 300), key = "same"))
        val snapshotId = checkNotNull(runBlocking { sessions.snapshotDay(session().id) }).id
        val second = saved(submit(good.copy(energy = 5, fatigue = 1, sleepMin = 480), key = "same"))
        assertEquals(first.status, second.status)
        assertEquals(snapshotId, checkNotNull(runBlocking { sessions.snapshotDay(session().id) }).id)
        assertEquals(1, runBlocking { database.auditDao().stateTransitionsFor(AuditEntity.SESSION, session().id) }.size)
        assertEquals(1, runBlocking { sessions.readinessBetween(date, date) }.size)
        assertEquals(SessionStatus.ADJUSTED, session().status)
    }

    @Test
    fun `ponovljena provera pre pocetka zamenjuje snapshot i izmene`() {
        submit(good.copy(sleepMin = 300, energy = 2, fatigue = 4))
        val firstSnapshot = checkNotNull(runBlocking { sessions.snapshotDay(session().id) }).id
        assertEquals(SessionStatus.ADJUSTED, session().status)
        val result = saved(submit(good))
        assertEquals(ReadinessStatus.GREEN, result.status)
        assertEquals(SessionStatus.READY, session().status)
        val secondSnapshot = checkNotNull(runBlocking { sessions.snapshotDay(session().id) }).id
        assertNotEquals(firstSnapshot, secondSnapshot)
        assertEquals(planSets(), snapshotSets())
        assertTrue(runBlocking { sessions.adjustmentsOfSession(session().id) }.isEmpty())
        assertEquals(1, runBlocking { sessions.readinessBetween(date, date) }.size)
    }

    @Test
    fun `posle pocetka treninga provera se ne menja`() {
        submit(good)
        val session = session()
        val treningRepository = TreningRepository(SessionContainer(database), FakeAppClock())
        runBlocking {
            val day = checkNotNull(treningRepository.load(date))
            val item =
                day.blocks
                    .first()
                    .items
                    .first()
            treningRepository.record(day, item.id, 0, SetPerformance())
        }
        assertEquals(SessionStatus.IN_PROGRESS, session().status)
        val snapshotId = checkNotNull(runBlocking { sessions.snapshotDay(session.id) }).id
        val outcome = submit(good.copy(sleepMin = 200, energy = 1, fatigue = 5))
        assertTrue(outcome is CheckInOutcome.Locked)
        assertEquals(ReadinessStatus.GREEN, checkNotNull(runBlocking { repository.result(date) }).status)
        assertEquals(snapshotId, checkNotNull(runBlocking { sessions.snapshotDay(session.id) }).id)
        val reduce = runBlocking { repository.reduceFurther(date, "late", now) }
        assertTrue(reduce is CheckInOutcome.Locked)
    }

    @Test
    fun `dodatno smanjenje radi, cuva izmene provere i nikad ne prelazi plan`() {
        submit(good.copy(sleepMin = 300, energy = 2, fatigue = 4))
        val before = snapshotSets()
        val keptReasons = runBlocking { sessions.adjustmentsOfSession(session().id) }.map { it.reasonCode }.toSet()
        val result = saved(runBlocking { repository.reduceFurther(date, "r1", now) })
        assertEquals(SessionStatus.ADJUSTED, session().status)
        assertTrue(snapshotSets() < before)
        assertTrue(snapshotSets() <= planSets())
        val reasons = runBlocking { sessions.adjustmentsOfSession(session().id) }.map { it.reasonCode }.toSet()
        assertTrue(reasons.containsAll(keptReasons))
        assertTrue(ReasonCode.USER_REDUCE in reasons)
        assertTrue(result.changes.any { it.reason == ReasonCode.USER_REDUCE })
        val rows = runBlocking { sessions.adjustmentsOfSession(session().id) }
        assertTrue(rows.filter { it.reasonCode == ReasonCode.USER_REDUCE }.all { it.source == ChangeSource.USER })
        // Isti ključ ponovo: bez novog smanjenja.
        val again = snapshotSets()
        runBlocking { repository.reduceFurther(date, "r1", now) }
        assertEquals(again, snapshotSets())
        // Ponavljanje na kraju staje: nikad ne raste i ne baca grešku.
        var steps = 0
        while (checkNotNull(runBlocking { repository.result(date) }).canReduceFurther && steps < MAX_REDUCTIONS) {
            val level = snapshotSets()
            runBlocking { repository.reduceFurther(date, "more${steps++}", now) }
            assertTrue(snapshotSets() <= level)
            assertTrue(snapshotSets() <= planSets())
        }
        assertTrue("smanjenje mora da stane", steps < MAX_REDUCTIONS)
        assertFalse(checkNotNull(runBlocking { repository.result(date) }).canReduceFurther)
    }

    @Test
    fun `novi simptom i neuobicajen umor daju crveno bez rada u snapshotu`() {
        val symptom = saved(submit(good.copy(symptoms = listOf(SafetySymptom.SHARP_PAIN))))
        assertEquals(ReadinessStatus.RED, symptom.status)
        assertTrue(ReasonCode.SAFETY_STOP in symptom.reasons)
        assertTrue(snapshot().blocks.all { b -> b.items.isEmpty() } || snapshot().blocks.isEmpty())
        assertEquals(0, snapshotSets())
        val fatigue = saved(submit(good.copy(unusualFatigue = true)))
        assertEquals(ReadinessStatus.RED, fatigue.status)
        assertEquals(0, snapshotSets())
        // Ispravka na zeleno vraca plan (provera je bila pre pocetka).
        assertEquals(ReadinessStatus.GREEN, saved(submit(good)).status)
        assertEquals(planSets(), snapshotSets())
    }

    @Test
    fun `ekran Trening cita crveni snapshot bez rada i pamti ocenu`() {
        submit(good.copy(symptoms = listOf(SafetySymptom.NUMBNESS)))
        val day = runBlocking { checkNotNull(TreningRepository(SessionContainer(database), FakeAppClock()).load(date)) }
        assertEquals(ReadinessStatus.RED, day.readiness)
        assertTrue(day.fromSnapshot)
        assertEquals(0, day.progress.total)
    }

    @Test
    fun `bol se upisuje po prirodnom kljucu, ispravka menja red a izostavljen red nestaje`() {
        submit(
            good.copy(
                pain =
                    listOf(
                        PainAnswer(BodyRegion.SHOULDER, PainLocation.OPSTE, 3),
                        PainAnswer(BodyRegion.ELBOW, PainLocation.SPOLJA, 2),
                    ),
            ),
        )
        val injuries = database.injuryDao()
        val first = runBlocking { injuries.painLogsForDate(date) }
        assertEquals(2, first.size)
        assertTrue(first.all { it.moment == PainMoment.PRE_TRENINGA && it.readinessLogId != null })
        assertTrue(first.all { it.sessionId == session().id })
        submit(good.copy(pain = listOf(PainAnswer(BodyRegion.SHOULDER, PainLocation.OPSTE, 1))))
        val second = runBlocking { injuries.painLogsForDate(date) }
        assertEquals(1, second.size)
        assertEquals(1, second.single().score)
        assertEquals(first.single { it.region == BodyRegion.SHOULDER }.id, second.single().id)
        // Bol pogorsava stanje: lokalni bol je nezavisna kontrola.
        val painful = good.copy(pain = listOf(PainAnswer(BodyRegion.SHOULDER, PainLocation.OPSTE, 3)))
        assertEquals(ReadinessStatus.YELLOW, saved(submit(painful)).status)
    }

    @Test
    fun `aktivna povreda bez unosa bola daje nepotpuno i trazi regiju`() {
        runBlocking {
            database.injuryDao().insertInjuryState(
                InjuryStateEntity(
                    region = BodyRegion.ELBOW,
                    activationSource = InjuryActivationSource.REPORT_PROBLEM,
                    activatedOn = date,
                    activatedAt = now,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
        val setup = runBlocking { repository.setup(date) }
        assertTrue(setup.pain.filter { it.required }.all { it.region == BodyRegion.ELBOW })
        assertEquals(2, setup.pain.count { it.required })
        val missing = saved(submit(good))
        assertEquals(ReadinessStatus.MISSING, missing.status)
        assertEquals(listOf(BodyRegion.ELBOW), missing.missingRegions)
        val answered =
            saved(
                submit(
                    good.copy(
                        pain =
                            listOf(
                                PainAnswer(BodyRegion.ELBOW, PainLocation.SPOLJA, 0),
                                PainAnswer(BodyRegion.ELBOW, PainLocation.UNUTRA, 0),
                            ),
                    ),
                ),
            )
        assertTrue(answered.missingRegions.isEmpty())
        assertNotEquals(ReadinessStatus.MISSING, answered.status)
    }

    @Test
    fun `dan odmora cuva samo proveru i bol bez sesije`() {
        val rest = TreningFixture.restDate
        val outcome = runBlocking { repository.submit(rest, good, "rest", now) }
        assertEquals(ReadinessStatus.GREEN, saved(outcome).status)
        assertNull(runBlocking { sessions.sessionOn(rest) })
        assertEquals(1, runBlocking { sessions.readinessBetween(rest, rest) }.size)
    }

    @Test
    fun `jutarnji puls se cuva kao rucni unos, a bez njega ostaje prazan`() {
        submit(good.copy(morningHrBpm = 58))
        val log = checkNotNull(runBlocking { sessions.readinessOn(date) })
        assertEquals(58, log.morningHrBpm)
        assertEquals(DataSource.MANUAL, log.hrSource)
        assertEquals(100, log.inputCompletenessPct)
        submit(good)
        assertNull(checkNotNull(runBlocking { sessions.readinessOn(date) }).morningHrBpm)
    }

    @Test
    fun `ponovno racunanje posle revizije vraca snapshot iz sacuvane provere`() {
        submit(good.copy(sleepMin = 300, energy = 2, fatigue = 4))
        val session = session()
        // DB 5.4 korak 7: sesija se vraca na planned bez snapshot-a, a check-in ostaje.
        runBlocking {
            sessions.deleteAdjustmentsOfSession(session.id)
            sessions.deleteSnapshot(session.id)
            val planDay = checkNotNull(plans.currentPlanDay(ids.cycle, date))
            check(sessions.resetOpenSession(session.id, session.version, planDay.id, now) == 1)
        }
        assertEquals(SessionStatus.PLANNED, session().status)
        assertNull(runBlocking { sessions.snapshotDay(session.id) })
        assertTrue(runBlocking { repository.reapplyStored(date, now) })
        assertEquals(SessionStatus.ADJUSTED, session().status)
        assertTrue(snapshotSets() < planSets())
        // Drugi poziv nema sta da radi.
        assertFalse(runBlocking { repository.reapplyStored(date, now) })
    }

    @Test
    fun `bez provere trening ide putem missing bez izmena`() {
        val treningRepository = TreningRepository(SessionContainer(database), FakeAppClock())
        runBlocking {
            val day = checkNotNull(treningRepository.load(date))
            treningRepository.record(
                day,
                day.blocks
                    .first()
                    .items
                    .first()
                    .id,
                0,
                SetPerformance(),
            )
        }
        val session = session()
        assertEquals(ReadinessStatus.MISSING, session.readinessStatus)
        assertEquals(SessionStatus.IN_PROGRESS, session.status)
        assertNull(runBlocking { sessions.readinessOn(date) })
        assertEquals(planSets(), snapshotSets())
    }

    @Test
    fun `setup nudi regije po tipu dana i Hashimoto samo kad je u profilu`() {
        val setup = runBlocking { repository.setup(date) }
        assertEquals(DayType.UPPER, setup.dayType)
        assertEquals(
            listOf(BodyRegion.ELBOW, BodyRegion.ELBOW, BodyRegion.SHOULDER, BodyRegion.WRIST),
            setup.pain.map { it.region },
        )
        assertTrue(setup.pain.none { it.required })
        assertNull(setup.hashimoto)
        assertNull(setup.existing)
        submit(good)
        assertNotNull(runBlocking { repository.setup(date) }.existing)
    }

    private companion object {
        const val MAX_REDUCTIONS = 60
    }
}
