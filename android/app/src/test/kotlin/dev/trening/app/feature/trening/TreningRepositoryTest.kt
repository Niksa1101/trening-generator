package dev.trening.app.feature.trening

import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.SessionContainer
import dev.trening.app.time.AppClock
import dev.trening.app.time.FakeAppClock
import dev.trening.data.db.SetPerformance
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.tx.TransitionKeys
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.PlanVersionKind
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RehabKind
import dev.trening.engine.model.SessionEndReason
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SkipReason
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class TreningRepositoryTest {
    private lateinit var database: TreningDatabase
    private lateinit var clock: FakeAppClock
    private lateinit var repository: TreningRepository
    private val date = TreningFixture.date

    @Before
    fun setUp() {
        database = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
        clock = FakeAppClock()
        repository = TreningRepository(SessionContainer(database), clock)
        runBlocking { TreningFixture.insert(database) }
    }

    @After
    fun tearDown() = database.close()

    private fun load() = runBlocking { checkNotNull(repository.load(date)) }

    private fun item(
        day: DayModel,
        key: ItemKey,
    ) = checkNotNull(day.item(key))

    private fun record(
        key: ItemKey,
        index: Int,
        performance: SetPerformance = SetPerformance(),
    ): RecordOutcome =
        runBlocking {
            val day = load()
            repository.record(day, item(day, key).id, index, performance)
        }

    private fun status() = runBlocking { database.sessionDao().sessionOn(date)?.status }

    @Test
    fun `dan bez sesije se prikazuje iz plana po redosledu sa ciljevima`() {
        val day = load()
        assertEquals(SessionStatus.PLANNED, day.status)
        assertEquals(false, day.fromSnapshot)
        assertNull(day.sessionId)
        assertEquals(TreningFixture.REQUIRED_SETS, day.progress.total)
        assertEquals(0, day.progress.done)
        val blocks = day.blocks.map { it.position }
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6), blocks)
        val pullups = item(day, TreningFixture.pullups)
        assertEquals("Zgib", pullups.name)
        assertEquals(2, pullups.targetRir)
        assertEquals(listOf("5", "5", "5"), pullups.squares.map { it.label })
        assertEquals("plava", item(day, TreningFixture.pushups).band)
        assertEquals(TreningFixture.pushups, day.blocks[0].items[1].key)
        // TH/BH: 2 serije x 2 dela u dve grupe; EMOM: tri kruga iz seme; penalty se brojeci, ne kvadraticima.
        assertEquals(listOf(2, 2), item(day, TreningFixture.holds).groups.map { it.size })
        assertEquals(listOf("9", "8", "7"), item(day, TreningFixture.emom).squares.map { it.label })
        assertTrue(item(day, TreningFixture.penalty).penalty)
        assertEquals(listOf("30s", "30s"), item(day, TreningFixture.wallSit).squares.map { it.label })
        assertEquals(RehabKind.REHAB, day.blocks[TreningFixture.REHAB_BLOCK].rehab?.kind)
    }

    @Test
    fun `prvi tap pravi sesiju i snapshot, ponovljeni tap je isti red`() {
        val first = record(TreningFixture.pullups, 0)
        val again = record(TreningFixture.pullups, 0)
        assertEquals(first.log.id, again.log.id)
        val sessions = database.sessionDao()
        val session = runBlocking { checkNotNull(sessions.sessionOn(date)) }
        assertEquals(SessionStatus.IN_PROGRESS, session.status)
        assertEquals(1, runBlocking { sessions.setLogsOfSession(session.id) }.size)
        val day = load()
        assertEquals(true, day.fromSnapshot)
        assertEquals(1, day.progress.done)
        assertEquals(SquareStatus.DONE, item(day, TreningFixture.pullups).squares[0].status)
        // Posle snapshot-a se upisuje preko ID-ja snapshot stavke; plan stavka vise nije u prikazu.
        assertNotNull(runBlocking { sessions.snapshotDay(session.id) })
        record(TreningFixture.pullups, 1)
        assertEquals(2, load().progress.done)
    }

    @Test
    fun `izmena stvarnog broja menja isti red i ne pomera status`() {
        record(TreningFixture.pullups, 0)
        record(TreningFixture.pullups, 0, SetPerformance(actualReps = 3))
        val log = runBlocking { database.sessionDao().setLogsOfSession(checkNotNull(load().sessionId)) }.single()
        assertEquals(3, log.actualReps)
        assertEquals(5, log.targetReps)
        assertEquals("3", item(load(), TreningFixture.pullups).squares[0].label)
    }

    @Test
    fun `poslednja potrebna serija automatski zatvara dan kao zavrsen, penalty se ne racuna`() {
        val all = requiredSets()
        assertEquals(TreningFixture.REQUIRED_SETS, all.size)
        all.dropLast(1).forEach { (key, index) -> assertEquals(false, record(key, index).dayCompleted) }
        assertEquals(SessionStatus.IN_PROGRESS, status())
        val (lastKey, lastIndex) = all.last()
        assertTrue("zadnja serija zatvara dan", record(lastKey, lastIndex).dayCompleted)
        val session = runBlocking { checkNotNull(database.sessionDao().sessionOn(date)) }
        assertEquals(SessionStatus.COMPLETED, session.status)
        assertEquals(SessionEndReason.NORMAL, session.endReason)
        assertNotNull(session.endedAt)
        val day = load()
        assertEquals(TreningFixture.REQUIRED_SETS, day.progress.done)
        assertTrue(day.closed)
        // Kaznena stavka je ostala neodradjena, a dan je ipak zavrsen.
        assertEquals(0, item(day, TreningFixture.penalty).doneCount)
        // Prelaz i audit: tacno jedan `in_progress` i jedan `completed`, po jedan red po prelazu.
        val transitions = runBlocking { database.auditDao().stateTransitionsFor(AuditEntity.SESSION, session.id) }
        assertEquals(listOf("in_progress", "completed"), transitions.map { it.toState })
    }

    @Test
    fun `zastarelo automatsko zatvaranje moze da se ponovi posle novog upisa`() {
        val all = requiredSets()
        all.dropLast(1).forEach { (key, index) -> record(key, index) }
        val before = load()
        val sessionId = checkNotNull(before.sessionId)
        var clockReads = 0
        val racingClock =
            object : AppClock by clock {
                override fun now(): Instant {
                    if (++clockReads == 2) {
                        // Drugi upis promeni verziju posle čitanja napretka, pre pokušaja prelaza.
                        database.openHelper.writableDatabase.execSQL(
                            "UPDATE session SET version = version + 1 WHERE id = ?",
                            arrayOf(sessionId),
                        )
                    }
                    return clock.now()
                }
            }
        repository = TreningRepository(SessionContainer(database), racingClock)

        val (key, index) = all.last()
        assertEquals(false, record(key, index).dayCompleted)
        val open = load()
        assertEquals(SessionStatus.IN_PROGRESS, open.status)
        assertEquals(before.sessionVersion + 1, open.sessionVersion)
        assertTrue(record(key, index).dayCompleted)
        assertEquals(SessionStatus.COMPLETED, status())

        val transitions = runBlocking { database.auditDao().stateTransitionsFor(AuditEntity.SESSION, sessionId) }
        val attempts = transitions.filter { it.command == "Session.complete" }
        val complete = State(SessionStatus.COMPLETED.code)
        assertEquals(listOf(CommandStatus.REJECTED_STALE, CommandStatus.APPLIED), attempts.map { it.status })
        assertEquals(
            listOf(before.sessionVersion, open.sessionVersion).map {
                TransitionKeys.automatic(Machine.SESSION, sessionId, complete, date, it)
            },
            attempts.map { it.idempotencyKey },
        )
    }

    @Test
    fun `planirana sesija bez snapshota prikazuje vazecu reviziju za prvi tap`() {
        runBlocking {
            val plan = database.planDao()
            val old = checkNotNull(plan.currentPlanDayOn(date))
            val now = clock.now()
            val session =
                SessionEntity(
                    cycleId = old.cycleId,
                    localDate = date,
                    planDayId = old.id,
                    createdAt = now,
                    updatedAt = now,
                )
            val sessionId = database.sessionDao().insertSession(session)
            val baseline = checkNotNull(plan.planVersion(old.planVersionId))
            val revised =
                plan.insertPlanVersion(
                    baseline.copy(
                        id = 0,
                        revisionNo = 2,
                        kind = PlanVersionKind.REVISION,
                        status = DecisionStatus.PROPOSED,
                        parentVersionId = baseline.id,
                        openMarker = 1,
                        reasonCode = ReasonCode.USER_REDUCE,
                        decidedAt = null,
                        decidedBy = null,
                        version = 1,
                    ),
                )
            val week = plan.insertPlanWeek(plan.planWeeks(baseline.id).single().copy(id = 0, planVersionId = revised))
            val newDay = old.copy(id = 0, planVersionId = revised, planWeekId = week, currentMarker = null)
            val day = plan.insertPlanDay(newDay)
            val oldBlock = plan.blocksOfDay(old.id).first()
            val block = plan.insertPlanBlock(oldBlock.copy(id = 0, planDayId = day))
            val revisedItem =
                plan.insertPlanItem(plan.itemsOfBlock(oldBlock.id).first().copy(id = 0, planBlockId = block, reps = 4))
            plan.supersedeCurrentDays(old.cycleId, date, now, revised)
            plan.activateDaysOfVersion(revised)
            plan.confirmPlanVersion(revised, 1, now, ChangeSource.USER)

            val model = checkNotNull(repository.load(date))
            assertEquals(sessionId, model.sessionId)
            assertEquals(day, model.planDayId)
            assertEquals(revisedItem, item(model, TreningFixture.pullups).id)
            assertEquals(4, repository.record(model, revisedItem, 0, SetPerformance()).log.targetReps)
            assertEquals(day, database.sessionDao().snapshotDay(sessionId)?.sourcePlanDayId)
        }
    }

    private fun requiredSets(): List<Pair<ItemKey, Int>> =
        listOf(
            TreningFixture.pullups to 3,
            TreningFixture.pushups to 3,
            TreningFixture.holds to 4,
            TreningFixture.mainPenalty to 3,
            TreningFixture.emom to 3,
            TreningFixture.abs to 2,
            TreningFixture.wallSit to 2,
        ).flatMap { (key, count) -> List(count) { key to it } }

    @Test
    fun `zatvoren dan odbija dalji upis serije`() {
        for (index in 0 until 3) record(TreningFixture.pullups, index)
        runBlocking {
            val day = load()
            repository.finish(day, "key-finish")
        }
        assertEquals(SessionStatus.PARTIAL, status())
        val failure =
            runCatching { record(TreningFixture.pushups, 0) }.exceptionOrNull()
        assertTrue("očekivano IllegalArgumentException, dobijeno $failure", failure is IllegalArgumentException)
        assertEquals(3, load().progress.done)
    }

    @Test
    fun `zavrsetak bez svih serija je delimican i idempotentan po kljucu`() {
        record(TreningFixture.pullups, 0)
        val day = load()
        assertEquals(CommandResult.APPLIED, runBlocking { repository.finish(day, "key-finish") })
        assertEquals(CommandResult.APPLIED, runBlocking { repository.finish(day, "key-finish") })
        val session = runBlocking { checkNotNull(database.sessionDao().sessionOn(date)) }
        assertEquals(SessionStatus.PARTIAL, session.status)
        assertEquals(3, session.version)
        assertEquals(
            listOf("in_progress", "partial"),
            runBlocking { database.auditDao().stateTransitionsFor(AuditEntity.SESSION, session.id) }.map { it.toState },
        )
    }

    @Test
    fun `preskakanje bez razloga nije moguce, sa razlogom pravi preskocen dan`() {
        val day = load()
        assertEquals(CommandResult.REASON_REQUIRED, runBlocking { repository.skipDay(day, null, "key-a") })
        assertNull(runBlocking { database.sessionDao().sessionOn(date) })
        assertEquals(CommandResult.APPLIED, runBlocking { repository.skipDay(day, SkipReason.TIME, "key-b") })
        val session = runBlocking { checkNotNull(database.sessionDao().sessionOn(date)) }
        assertEquals(SessionStatus.SKIPPED, session.status)
        assertEquals(SkipReason.TIME, session.skipReason)
        val skipped = load()
        assertTrue(skipped.closed)
        assertEquals(SkipReason.TIME, skipped.skipReason)
        assertEquals(false, skipped.fromSnapshot)
        // Ponovljen zahtev sa istim kljucem (stari prikaz) je isti ishod, bez drugog reda.
        assertEquals(CommandResult.APPLIED, runBlocking { repository.skipDay(day, SkipReason.TIME, "key-b") })
        assertEquals(1, runBlocking { database.auditDao().stateTransitionsFor(AuditEntity.SESSION, session.id) }.size)
    }

    @Test
    fun `dan sa cekiranom serijom se ne moze preskociti`() {
        record(TreningFixture.pullups, 0)
        val day = load()
        assertEquals(CommandResult.NOT_ALLOWED, runBlocking { repository.skipDay(day, SkipReason.FATIGUE, "key") })
        assertEquals(SessionStatus.IN_PROGRESS, status())
    }

    @Test
    fun `preskocene serije imaju razlog, ne pokrecu trening i dan ostaje preskocivo`() {
        val day = load()
        val pullups = item(day, TreningFixture.pullups)
        runBlocking { repository.skipSets(day, pullups.id, listOf(0, 1, 2), SkipReason.EQUIPMENT) }
        assertEquals(SessionStatus.PLANNED, status())
        val after = load()
        val squares = item(after, TreningFixture.pullups).squares
        assertEquals(List(3) { SquareStatus.SKIPPED }, squares.map { it.status })
        assertEquals(List(3) { SkipReason.EQUIPMENT }, squares.map { it.skipReason })
        assertEquals(0, after.progress.done)
        assertEquals(CommandResult.APPLIED, runBlocking { repository.skipDay(after, SkipReason.OTHER, "key") })
        assertEquals(SessionStatus.SKIPPED, status())
    }

    @Test
    fun `rehab je upsert po datumu i vrsti, doza je neobavezna`() {
        runBlocking {
            repository.logRehab(date, RehabKind.REHAB, done = true, minutes = null, doseNote = null)
            clock.advance(Duration.ofMinutes(5))
            repository.logRehab(date, RehabKind.REHAB, done = true, minutes = 12, doseNote = "  2 x 8 sa gumom ")
            repository.logRehab(date, RehabKind.PREHAB, done = true, minutes = 500, doseNote = "")
        }
        val logs = runBlocking { database.sessionDao().rehabLogsOn(date) }
        assertEquals(2, logs.size)
        val rehab = logs.first { it.kind == RehabKind.REHAB }
        assertEquals(12, rehab.minutes)
        assertEquals("2 x 8 sa gumom", rehab.doseNote)
        val prehab = logs.first { it.kind == RehabKind.PREHAB }
        assertNull(prehab.minutes)
        assertNull(prehab.doseNote)
        assertEquals(true, load().blocks[TreningFixture.REHAB_BLOCK].rehab?.done)
    }

    @Test
    fun `dan bez plana se ne ucitava`() {
        assertNull(runBlocking { repository.load(date.plusDays(30)) })
    }

    @Test
    fun `novi repozitorijum posle gubitka procesa vidi isto stanje`() {
        record(TreningFixture.pullups, 0)
        record(TreningFixture.holds, 2, SetPerformance(actualReps = 6))
        val before = load()
        val recreated = runBlocking { checkNotNull(TreningRepository(SessionContainer(database), clock).load(date)) }
        assertEquals(before, recreated)
        assertEquals(SessionStatus.IN_PROGRESS, recreated.status)
        assertEquals(2, recreated.progress.done)
    }
}
