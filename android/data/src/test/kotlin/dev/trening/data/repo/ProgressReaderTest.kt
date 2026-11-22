package dev.trening.data.repo

import dev.trening.data.db.InjuryTestFixtures
import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.ToleratedReferenceEntity
import dev.trening.data.progress.AccessoryChangeKind
import dev.trening.data.progress.Trend
import dev.trening.data.repo.ProgressWorld.BlockSpec
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.model.ToleratedSource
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
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class ProgressReaderTest {
    private lateinit var db: TreningDatabase
    private lateinit var reader: ProgressReader
    private val today: LocalDate = LocalDate.parse("2026-12-20")

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        reader = ProgressReader(db)
    }

    @After
    fun tearDown() = db.close()

    private fun read() = runBlocking { reader.read(today) }

    @Test
    fun `prazna baza daje prazan prikaz`() {
        val snapshot = read()
        assertTrue(snapshot.isEmpty)
    }

    // --- testovi i rekordi (F19.1, F19.2) ---

    @Test
    fun `rekord je najbolja posmatrana vrednost, procena nikad`() {
        val world = ProgressWorld(db)
        world.lockedBattery({ observation(it, reps = 10, rir = 3) }, start = LocalDate.parse("2026-11-16"))
        world.lockedBattery(
            { observation(it, reps = 12, rir = 5) },
            kind = TestBatteryKind.RETEST,
            start = LocalDate.parse("2026-12-14"),
        )
        val series = read().tests.single()
        assertEquals(listOf(10, 12), series.points.map { it.value })
        assertEquals(listOf(13, 17), series.points.map { it.estimatedMax })
        assertEquals(12, series.record)
        assertEquals(10, series.change?.from)
        assertEquals(12, series.change?.to)
        assertEquals(Trend.UP, series.change?.trend)
    }

    @Test
    fun `procena veca od posmatrane vrednosti ne postaje rekord ni kad je jedini zapis`() {
        val world = ProgressWorld(db)
        world.lockedBattery({ observation(it, reps = 8, rir = 5) })
        val series = read().tests.single()
        assertEquals(8, series.record)
        assertEquals(13, series.points.single().estimatedMax)
        assertNull(series.change)
    }

    @Test
    fun `razliciti protokoli, uslovi i beep intervali nikad ne cine jednu seriju`() {
        val world = ProgressWorld(db)
        world.lockedBattery({ observation(it, TestCode.Z, reps = 10) })
        world.lockedBattery({ observation(it, TestCode.Z, reps = 30, conditions = "cond-2") })
        world.lockedBattery(
            { observation(it, TestCode.B, reps = 25, method = TestProtocol.MAX_60S, protocolCode = "max_60s") },
        )
        world.lockedBattery({ observation(it, TestCode.BEEP_Z, reps = null, level = 9, method = TestProtocol.BEEP) })
        world.lockedBattery({ observation(it, TestCode.BEEP_S, reps = null, level = 14, method = TestProtocol.BEEP) })
        world.lockedBattery({ observation(it, TestCode.BEEP_P, reps = null, level = 6, method = TestProtocol.BEEP) })
        val tests = read().tests
        assertEquals(6, tests.size)
        val z = tests.filter { it.testCode == TestCode.Z }
        assertEquals(setOf(10, 30), z.map { it.record }.toSet())
        assertEquals(
            mapOf(TestCode.BEEP_Z to 60, TestCode.BEEP_S to 30, TestCode.BEEP_P to 45),
            tests.filter { it.isLevel }.associate {
                it.testCode to
                    it.beepIntervalSec
            },
        )
        assertTrue(tests.filter { it.isLevel }.all { it.record != null && it.points.single().estimatedMax == null })
        assertEquals(TestProtocol.MAX_60S, tests.single { it.testCode == TestCode.B }.method)
    }

    @Test
    fun `zapis bez poznatih uslova nema rekord ni poredjenje`() {
        val world = ProgressWorld(db)
        world.lockedBattery({ observation(it, reps = 10, conditions = "-") })
        world.lockedBattery({ observation(it, reps = 14, conditions = "-") })
        val series = read().tests.single()
        assertFalse(series.conditions.known)
        assertEquals(listOf(10, 14), series.points.map { it.value })
        assertNull(series.record)
        assertNull(series.change)
    }

    @Test
    fun `nova referenca zapocinje novi segment rekorda`() {
        val world = ProgressWorld(db)
        world.lockedBattery({ observation(it, reps = 20) })
        world.lockedBattery({ observation(it, reps = 12, comparability = TestComparability.NEW_REFERENCE) })
        val series = read().tests.single()
        assertEquals(12, series.record)
        assertNull(series.change)
        assertTrue(series.points.last().startsNewReference)
    }

    @Test
    fun `odlozen test se broji ali nema vrednost, a nezakljucana baterija se ne prikazuje`() {
        val world = ProgressWorld(db)
        world.lockedBattery({ observation(it, reps = 10) })
        world.lockedBattery({ observation(it, reps = null, status = TestResultStatus.DEFERRED) })
        world.lockedBattery({ observation(it, reps = 99) }, status = TestBatteryStatus.IN_PROGRESS)
        val series = read().tests.single()
        assertEquals(1, series.omitted)
        assertEquals(listOf(10), series.points.map { it.value })
        assertEquals(10, series.record)
    }

    @Test
    fun `training max je odvojen od rezultata i uzima samo potvrdjene revizije`() {
        val world = ProgressWorld(db)
        val rule = world.base.ruleConfig
        runBlocking {
            val tests = db.testDao()
            tests.insertTrainingMaxRevision(
                MacrocycleFixtures.trainingMax(
                    rule,
                    TestCode.Z,
                    18,
                    DecisionStatus.CONFIRMED,
                    LocalDate.parse("2026-11-16"),
                ),
            )
            tests.insertTrainingMaxRevision(
                MacrocycleFixtures.trainingMax(
                    rule,
                    TestCode.Z,
                    21,
                    DecisionStatus.CONFIRMED,
                    LocalDate.parse("2026-12-14"),
                ),
            )
            tests.insertTrainingMaxRevision(
                MacrocycleFixtures.trainingMax(rule, TestCode.Z, 40, DecisionStatus.PROPOSED),
            )
        }
        val snapshot = read()
        val max = snapshot.trainingMaxes.single()
        assertEquals(listOf(18, 21), max.points.map { it.value })
        assertEquals(21, max.current.value)
        assertTrue(snapshot.tests.isEmpty())
    }

    // --- volumen i gustina: baseline / adjusted / actual (F5.4, F16.3, AT22) ---

    private fun volumeWorld(): ProgressWorld {
        val world = ProgressWorld(db)
        val monday = world.week1Start
        val baseline =
            arrayOf(
                BlockSpec("zgib", sets = 4, reps = 5, restSec = 120),
                BlockSpec("sklek", sets = 3, reps = 10, restSec = 60),
            )
        val day = world.planDay(monday, *baseline)
        world.activate()
        // Dnevna korekcija: umor, jedna serija zgiba manje; snapshot je prilagođeni plan.
        val adjusted =
            listOf(
                BlockSpec("zgib", sets = 3, reps = 5, restSec = 120),
                BlockSpec("sklek", sets = 3, reps = 10, restSec = 60),
            )
        world.session(monday, day, SessionStatus.COMPLETED, adjusted, done = mapOf(0 to 3, 1 to 3))
        return world
    }

    @Test
    fun `AT22 baseline, adjusted i actual se razlikuju, korekcija nije neuspeh`() {
        volumeWorld()
        val week =
            read()
                .volume
                .single()
                .weeks
                .single()
        assertEquals(4, week.baseline.getValue(Pattern.VUCA).sets)
        assertEquals(3, week.adjusted.getValue(Pattern.VUCA).sets)
        assertEquals(3, week.actual.getValue(Pattern.VUCA).sets)
        assertEquals(3, week.actual.getValue(Pattern.POTISAK).sets)
        assertEquals(7, week.baselineSets)
        assertEquals(6, week.adjustedSets)
        assertEquals(6, week.actualSets)
        assertTrue(week.planChanged)
        assertFalse(week.inProgress)
        // Ostvarenost se meri prema važećem (prilagođenom) planu: 100%, ne 85% prvobitnog.
        assertEquals(100, week.actualOfAdjustedPct)
        assertEquals(85, week.actualOfBaselinePct)
        assertEquals(1, week.sessions.completed)
        // Doze: ponavljanja i gustina (planirana pauza po seriji) po porodici.
        assertEquals(20, week.baseline.getValue(Pattern.VUCA).reps)
        assertEquals(15, week.adjusted.getValue(Pattern.VUCA).reps)
        assertEquals(360, week.baseline.getValue(Pattern.VUCA).restSec)
        assertEquals(90, week.baseline.getValue(Pattern.VUCA).avgRestSec)
        assertEquals(40, week.baseline.getValue(Pattern.POTISAK).avgRestSec)
    }

    @Test
    fun `nedelja koja traje ne racuna ostvarenost, buduca se ne prikazuje`() {
        volumeWorld()
        val duringWeek = runBlocking { reader.read(LocalDate.parse("2026-11-18")) }
        val week =
            duringWeek.volume
                .single()
                .weeks
                .single()
        assertTrue(week.inProgress)
        assertNull(week.actualOfAdjustedPct)
        val before = runBlocking { reader.read(LocalDate.parse("2026-11-10")) }
        assertTrue(
            before.volume
                .single()
                .weeks
                .isEmpty(),
        )
    }

    @Test
    fun `urađeno manje od prilagodjenog je prikazano neutralno kao procenat prilagodjenog`() {
        val world = ProgressWorld(db)
        val day = world.planDay(world.week1Start, BlockSpec("zgib", sets = 4, reps = 5))
        world.activate()
        world.session(
            world.week1Start,
            day,
            SessionStatus.PARTIAL,
            listOf(BlockSpec("zgib", sets = 4, reps = 5)),
            done = mapOf(0 to 2),
        )
        val week =
            read()
                .volume
                .single()
                .weeks
                .single()
        assertFalse(week.planChanged)
        assertEquals(50, week.actualOfAdjustedPct)
        assertEquals(1, week.sessions.partial)
    }

    // --- bol i tolerisano opterećenje (F16.3, F22) ---

    @Test
    fun `bol po nedeljama poredi samo uzastopne nedelje sa unosima`() {
        runBlocking {
            val parents = InjuryTestFixtures.insertParents(db)
            val injury = db.injuryDao()
            injury.insertPainLog(InjuryTestFixtures.painLog(LocalDate.parse("2026-11-17"), score = 5))
            injury.insertPainLog(InjuryTestFixtures.painLog(LocalDate.parse("2026-11-24"), score = 3))
            injury.insertPainLog(InjuryTestFixtures.painLog(LocalDate.parse("2026-12-15"), score = 2))
            assertTrue(parents.ruleConfig > 0)
        }
        val pain = read().pain.single()
        assertEquals(BodyRegion.ELBOW, pain.region)
        assertEquals(listOf(5, 3, 2), pain.weeks.map { it.worst })
        // Poslednje dve nedelje sa unosima nisu uzastopne: nema tvrdnje o promeni (nedostatak unosa nije oporavak).
        assertNull(pain.change)
        assertEquals(2, pain.latest.score)
    }

    @Test
    fun `tolerisana referenca prikazuje istoriju i vazeci red`() {
        runBlocking {
            db.profileDao().insertToleratedReference(
                ToleratedReferenceEntity(
                    exerciseCode = "zgib",
                    repsPerSet = 5,
                    source = ToleratedSource.WIZARD,
                    observedOn = LocalDate.parse("2026-11-16"),
                    currentMarker = null,
                    supersededAt = MacrocycleFixtures.NOW,
                    createdAt = MacrocycleFixtures.NOW,
                ),
            )
            db.profileDao().insertToleratedReference(
                ToleratedReferenceEntity(
                    exerciseCode = "zgib",
                    repsPerSet = 6,
                    source = ToleratedSource.SESSION,
                    observedOn = LocalDate.parse("2026-12-01"),
                    createdAt = MacrocycleFixtures.NOW,
                ),
            )
        }
        val series = read().tolerated.single()
        assertEquals(listOf(5, 6), series.points.map { it.repsPerSet })
        assertEquals(listOf(false, true), series.points.map { it.current })
    }

    // --- pomoćne vežbe i prioriteti ---

    @Test
    fun `pomocne vezbe se prate po uslovima, a stagnacija trazi tri uporediva izvodjenja`() {
        val world = ProgressWorld(db)
        val dates = listOf("2026-11-16", "2026-11-18", "2026-11-20").map(LocalDate::parse)
        val spec = BlockSpec("pike_sklek", sets = 3, reps = 12, role = ItemRole.ACCESSORY, loadG = 4000, rir = 2)
        for (date in dates) {
            val day = world.planDay(date, spec)
            world.session(date, day, SessionStatus.COMPLETED, listOf(spec), done = mapOf(0 to 3))
        }
        val accessory = read().accessories.single()
        assertEquals(3, accessory.points.size)
        assertEquals(4000, accessory.points.last().loadG)
        assertEquals(36, accessory.points.last().totalReps)
        assertEquals(2.0, accessory.points.last().avgRir ?: -1.0, 0.0)
        assertTrue(accessory.stagnant)
        assertEquals(AccessoryChangeKind.NONE, accessory.change?.kind)
    }

    @Test
    fun `prioriteti broje razvojne nedelje sa odradjenim treningom po cilju`() {
        volumeWorld()
        val priorities = read().priorities
        val max = priorities.single { it.goal == dev.trening.engine.model.Goal.MAX }
        assertEquals(6, max.plannedWeeks)
        assertEquals(1, max.trainedWeeks)
        assertEquals(50, max.targetPct)
    }
}
