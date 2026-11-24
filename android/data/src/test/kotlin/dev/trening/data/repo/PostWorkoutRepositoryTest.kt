package dev.trening.data.repo

import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.PainLogEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.Side
import dev.trening.engine.model.SkipReason
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Unos posle treninga (T076, PRD F5.5, F16.1): šta se pita, šta se upisuje i da je upis idempotentan. */
@RunWith(RobolectricTestRunner::class)
class PostWorkoutRepositoryTest {
    private lateinit var db: TreningDatabase
    private lateinit var w: RevisionWorld
    private lateinit var repo: PostWorkoutRepository
    private val sessions get() = db.sessionDao()
    private val date = LocalDate.parse("2026-11-30")
    private val day = date.toString()

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        w = RevisionWorld(db)
        val checkIns = CheckInRepository(db)
        val reactive = ReactiveDeloadRepository(db, w.repo, checkIns) { "x" }
        repo = PostWorkoutRepository(db, checkIns, reactive)
    }

    @After
    fun tearDown() = db.close()

    /** Završena sesija: sve serije urađene, osim poslednje serije poslednje stavke ([leaveOne]). */
    private fun finishedSession(
        status: SessionStatus = SessionStatus.PARTIAL,
        leaveOne: Boolean = true,
    ): Long {
        val id = w.session(day, status)
        runBlocking {
            val tree = checkNotNull(sessions.snapshotOfSession(id))
            val tolerances = SessionTolerances(db)
            val planned =
                tree.blocks.sortedBy { it.block.position }.flatMap { block ->
                    block.items.sortedBy { it.position }.flatMap { item ->
                        tolerances.setIndexes(block, item).map { item to it }
                    }
                }
            val toLog = if (leaveOne) planned.dropLast(1) else planned
            toLog.forEach { (item, index) ->
                sessions.insertSetLog(
                    SetLogEntity(
                        planItemId = item.id,
                        sessionId = id,
                        setIndex = index,
                        done = true,
                        loggedAt = w.now,
                        updatedAt = w.now,
                    ),
                )
            }
        }
        return id
    }

    private fun setup(): PostWorkoutSetup = runBlocking { repo.setup(date) }

    private fun save(answers: PostWorkoutAnswers): PostWorkoutOutcome =
        runBlocking { repo.save(date, answers, w.now, date) }

    private fun answers(
        setup: PostWorkoutSetup,
        rpe: Int = 7,
        pain: List<PostPain> = emptyList(),
        reason: SkipReason? = SkipReason.TIME,
    ) = PostWorkoutAnswers(
        sessionRpe = rpe,
        durationMin = 55,
        rir = setup.rirQuestions.associate { it.planItemId to 2 },
        emomTechniqueOk = true.takeIf { setup.hasEmom },
        pain = pain,
        skipReason = reason.takeIf { setup.unrecordedSets > 0 },
    )

    @Test
    fun `postavka kaze koje glavne vezbe se pitaju za RIR i koliko je serija nezabelezeno`() {
        finishedSession()
        val setup = setup()

        assertTrue(setup.open)
        assertEquals(SessionStatus.PARTIAL, setup.sessionStatus)
        assertTrue(setup.rirQuestions.isNotEmpty())
        assertTrue(setup.rirQuestions.size <= 4)
        assertEquals(setup.rirQuestions.map { it.exerciseCode }.distinct(), setup.rirQuestions.map { it.exerciseCode })
        assertEquals(1, setup.unrecordedSets)
        assertNull(setup.saved)
        assertTrue(setup.pain.any { it.region == BodyRegion.ELBOW && it.location == PainLocation.SPOLJA })
    }

    @Test
    fun `upis cuva RPE, trajanje, RIR na poslednjoj seriji, bol i razlog preskakanja`() {
        val id = finishedSession()
        val setup = setup()
        val pain = listOf(PostPain(BodyRegion.ELBOW, PainLocation.SPOLJA, 3, Side.LEVI))

        val outcome = save(answers(setup, rpe = 8, pain = pain))

        assertTrue(outcome is PostWorkoutOutcome.Saved)
        runBlocking {
            val session = checkNotNull(sessions.session(id))
            assertEquals(8, session.sessionRpe)
            assertEquals(55, session.durationMin)
            assertEquals(SessionStatus.PARTIAL, session.status)
            val logs = sessions.setLogsOfSession(id)
            val references = logs.filter { it.isRirReference }
            assertEquals(setup.rirQuestions.size, references.size)
            assertTrue(references.all { it.rir == 2 })
            assertEquals(
                setup.rirQuestions.map { it.planItemId to it.setIndex }.toSet(),
                references
                    .map {
                        it.planItemId to
                            it.setIndex
                    }.toSet(),
            )
            val skipped = logs.filter { !it.done }
            assertEquals(1, skipped.size)
            assertEquals(SkipReason.TIME, skipped.single().skipReason)
            val posle = sessions.postTrainingPainOn(date)
            assertEquals(1, posle.size)
            assertEquals(Side.LEVI, posle.single().side)
            assertEquals(3, posle.single().score)
            assertEquals(id, posle.single().sessionId)
        }
        val reread = setup()
        assertEquals(0, reread.unrecordedSets)
        assertEquals(8, reread.saved?.sessionRpe)
        assertEquals(pain.map { it.score }, reread.saved?.pain?.map { it.score })
    }

    @Test
    fun `porast bola lakta je los signal i kad bol ramena opada`() {
        val id = finishedSession()
        val shoulder = PostPain(BodyRegion.SHOULDER, PainLocation.OPSTE, 3)
        val elbow = PostPain(BodyRegion.ELBOW, PainLocation.SPOLJA, 3, Side.LEVI)
        save(answers(setup(), pain = listOf(shoulder, elbow, elbow.copy(side = Side.DESNI, score = 1))))

        runBlocking {
            val tolerances = SessionTolerances(db)
            val session = checkNotNull(sessions.session(id))
            assertTrue(tolerances.evidence(session).toTolerance().toleratedWell)

            val before = listOf(shoulder.copy(score = 4), elbow.copy(score = 0))
            for (pain in before) {
                db.injuryDao().insertPainLog(
                    PainLogEntity(
                        referenceDate = date,
                        moment = PainMoment.PRE_TRENINGA,
                        region = pain.region,
                        side = Side.OBE,
                        location = pain.location,
                        score = pain.score,
                        loggedAt = w.now,
                        updatedAt = w.now,
                    ),
                )
            }

            assertFalse(tolerances.evidence(session).toTolerance().toleratedWell)
        }
    }

    @Test
    fun `dvostruko cuvanje je idempotentno i ispravka uklanja bol koji vise ne postoji`() {
        val id = finishedSession()
        val setup = setup()
        val pain = listOf(PostPain(BodyRegion.ELBOW, PainLocation.UNUTRA, 2))
        val first = answers(setup, pain = pain)
        save(first)
        val versionAfterFirst = runBlocking { checkNotNull(sessions.session(id)).version }
        val logsAfterFirst = runBlocking { sessions.setLogsOfSession(id) }

        save(first)

        runBlocking {
            assertEquals(versionAfterFirst, checkNotNull(sessions.session(id)).version)
            assertEquals(logsAfterFirst, sessions.setLogsOfSession(id))
            assertEquals(1, sessions.postTrainingPainOn(date).size)
        }
        save(answers(setup(), pain = emptyList()))
        runBlocking { assertTrue(sessions.postTrainingPainOn(date).isEmpty()) }
    }

    @Test
    fun `razlog preskakanja je obavezan kad ima nezabelezenih serija`() {
        finishedSession()
        val setup = setup()

        assertThrows(
            IllegalArgumentException::class.java,
        ) { save(answers(setup, reason = null).copy(skipReason = null)) }
    }

    @Test
    fun `kompletna sesija ne trazi razlog i EMOM odgovor se upisuje samo kad postoji EMOM`() {
        val id = finishedSession(SessionStatus.COMPLETED, leaveOne = false)
        val setup = setup()
        assertEquals(0, setup.unrecordedSets)

        val outcome = save(answers(setup, rpe = 6))

        assertTrue(outcome is PostWorkoutOutcome.Saved)
        runBlocking {
            val logs = sessions.setLogsOfSession(id)
            assertTrue(logs.none { !it.done })
            if (setup.hasEmom) {
                assertTrue(logs.any { it.techniqueOk == true })
            } else {
                assertTrue(
                    logs.all {
                        it.techniqueOk ==
                            null
                    },
                )
            }
        }
    }

    @Test
    fun `sesija koja nije zavrsena se ne menja`() {
        w.session(day, SessionStatus.READY)
        val setup = setup()

        val outcome =
            save(PostWorkoutAnswers(sessionRpe = 7, pain = listOf(PostPain(BodyRegion.ELBOW, PainLocation.SPOLJA, 5))))

        assertFalse(setup.open)
        assertTrue(outcome is PostWorkoutOutcome.NotFinished)
        runBlocking {
            assertNull(sessions.sessionOn(date)?.sessionRpe)
            assertTrue(sessions.postTrainingPainOn(date).isEmpty())
        }
    }

    @Test
    fun `van opsega se odbija`() {
        finishedSession()

        assertThrows(IllegalArgumentException::class.java) { save(PostWorkoutAnswers(sessionRpe = 11)) }
        assertThrows(IllegalArgumentException::class.java) { save(PostWorkoutAnswers(sessionRpe = 5, durationMin = 0)) }
        assertThrows(IllegalArgumentException::class.java) {
            save(PostWorkoutAnswers(sessionRpe = 5, pain = listOf(PostPain(BodyRegion.ELBOW, PainLocation.SPOLJA, 11))))
        }
    }
}
