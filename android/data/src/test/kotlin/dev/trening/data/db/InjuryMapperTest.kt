package dev.trening.data.db

import dev.trening.data.db.converter.UnknownEnumCodeException
import dev.trening.data.db.mapper.AccessoryDimension
import dev.trening.data.db.mapper.AccessoryEntityContext
import dev.trening.data.db.mapper.PhaseEvidence
import dev.trening.data.db.mapper.SafetySymptoms
import dev.trening.data.db.mapper.changedDimensions
import dev.trening.data.db.mapper.isSingleDimensionJump
import dev.trening.data.db.mapper.symptoms
import dev.trening.data.db.mapper.toDecisionEntity
import dev.trening.data.db.mapper.toElbowPhases
import dev.trening.data.db.mapper.toEngine
import dev.trening.data.db.mapper.toEntity
import dev.trening.data.db.mapper.toHistoryEntry
import dev.trening.data.db.mapper.toProposal
import dev.trening.engine.elbow.PainLogEntry
import dev.trening.engine.elbow.PhaseProposal
import dev.trening.engine.elbow.WorstTraining
import dev.trening.engine.model.AccessoryState
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.Side
import dev.trening.engine.model.SpecPriority
import dev.trening.engine.specialization.AccessoryProgress
import dev.trening.engine.specialization.SpecializationTarget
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

/** Mapperi oblasti povrede, round-trip kroz pravu (in-memory) bazu (T033). */
@RunWith(RobolectricTestRunner::class)
class InjuryMapperTest {
    private lateinit var db: TreningDatabase
    private lateinit var parents: InjuryTestFixtures.Parents

    private val dao get() = db.injuryDao()
    private val fx = InjuryTestFixtures
    private val now = InjuryTestFixtures.NOW

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        parents = fx.insertParents(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private val proposal =
        PhaseProposal(
            kind = PhaseKind.L,
            from = "L0",
            to = "L1",
            decision = PhaseDecisionKind.NAPRED,
            evidence = listOf("11", "12", "14"),
            worst = WorstTraining(planDayId = "pd-7", date = "2026-11-10", during = 2, nextDay = 1),
            windowStart = "2026-11-03",
            trainings = 3,
        )

    @Test
    fun `predlog faze prolazi kroz bazu i vraca se isti`() =
        runBlocking<Unit> {
            val injury = dao.insertInjuryState(fx.injuryState())
            val entity =
                proposal.toDecisionEntity(
                    injuryStateId = injury,
                    ruleConfigId = parents.ruleConfig,
                    engineVersion = InjuryTestFixtures.ENGINE_VERSION,
                    basedOnVersion = 1,
                    proposedAt = now,
                    completeness = "complete",
                )
            val id = dao.insertPhaseDecision(entity)
            val stored = checkNotNull(dao.phaseDecision(id))
            assertEquals(DecisionStatus.PROPOSED, stored.status)
            assertEquals(1, stored.openMarker)
            assertEquals(proposal, stored.toProposal())
            val evidence = PhaseEvidence.fromJson(stored.evidenceJson)
            assertEquals(listOf("11", "12", "14"), evidence.painLogIds)
            assertEquals("complete", evidence.completeness)
            assertNull(evidence.reason)
            // JSON ima sva polja iz DB 3.7.
            for (key in listOf("painLogIds", "worst", "windowStart", "trainings")) {
                assertTrue(key, "\"$key\"" in stored.evidenceJson)
            }
        }

    @Test
    fun `potvrdjena odluka postaje istorija faza za engine, predlog ne`() =
        runBlocking<Unit> {
            val injury = dao.insertInjuryState(fx.injuryState())
            val confirmedL =
                fx.phaseDecision(
                    injury,
                    parents.ruleConfig,
                    status = DecisionStatus.CONFIRMED,
                    decidedAt = now,
                    decidedBy = ChangeSource.USER,
                    effectiveFrom = LocalDate.parse("2026-11-17"),
                )
            val confirmedP = confirmedL.copy(phaseKind = PhaseKind.P, fromPhase = "P0", toPhase = "P1")
            val lId = dao.insertPhaseDecision(confirmedL)
            val pId = dao.insertPhaseDecision(confirmedP)
            assertEquals(
                PhaseHistoryEntry.Elbow(ElbowPhase.L1, "2026-11-17"),
                checkNotNull(dao.phaseDecision(lId)).toHistoryEntry(),
            )
            assertEquals(
                PhaseHistoryEntry.Dips(DipsPhase.P1, "2026-11-17"),
                checkNotNull(dao.phaseDecision(pId)).toHistoryEntry(),
            )
            val open = proposal.toDecisionEntity(injury, parents.ruleConfig, "2.0.0", 1, now)
            assertThrows(IllegalStateException::class.java) { open.toHistoryEntry() }
            assertThrows(IllegalArgumentException::class.java) {
                confirmedL.copy(effectiveFrom = null).toHistoryEntry()
            }
        }

    @Test
    fun `pocetna odluka nije predlog`() {
        val initial =
            fx.phaseDecision(1, 1, from = null, to = "L0", decision = PhaseDecisionKind.POCETNA)
        assertThrows(IllegalArgumentException::class.java) { initial.toProposal() }
    }

    @Test
    fun `faze epizode, nepotvrdjena faza je pocetna`() {
        assertEquals(ElbowPhases(ElbowPhase.L0, DipsPhase.P0), fx.injuryState().toElbowPhases())
        val state = fx.injuryState().copy(currentLPhase = ElbowPhase.L3, currentPPhase = DipsPhase.P2)
        assertEquals(ElbowPhases(ElbowPhase.L3, DipsPhase.P2), state.toElbowPhases())
    }

    @Test
    fun `unos bola engine - red - engine`() =
        runBlocking<Unit> {
            val entry =
                PainLogEntry(
                    id = "0",
                    planDayId = "pd-7",
                    date = "2026-11-10",
                    moment = PainMoment.SUTRADAN,
                    arm = Side.LEVI,
                    side = PainLocation.UNUTRA,
                    score = 4,
                    exerciseCode = ExerciseCode.DECLINE_SKLEK,
                )
            val entity = entry.toEntity(region = BodyRegion.ELBOW, now = now)
            val id = dao.insertPainLog(entity)
            val stored = checkNotNull(dao.painLog(id))
            assertEquals("decline_sklek", stored.exerciseCode)
            assertEquals(entry.copy(id = id.toString()), stored.toEngine("pd-7"))
            // Red -> engine -> red čuva ključ, ocenu i vežbu.
            val back = stored.toEngine("pd-7").toEntity(BodyRegion.ELBOW, now)
            assertEquals(stored.copy(sessionId = null), back.copy(id = stored.id))
        }

    @Test
    fun `nepoznata vezba u bolu postaje null, ne obara citanje`() =
        runBlocking<Unit> {
            val id = dao.insertPainLog(fx.painLog().copy(exerciseCode = "nepostojeca_vezba"))
            assertNull(checkNotNull(dao.painLog(id)).toEngine("pd-1").exerciseCode)
        }

    @Test
    fun `simptomi sigurnosnog dogadjaja`() {
        val json =
            SafetySymptoms.encode(
                listOf(SafetySymptom.NUMBNESS, SafetySymptom.SHARP_PAIN, SafetySymptom.NUMBNESS),
            )
        assertEquals("[\"numbness\",\"sharp_pain\"]", json)
        assertEquals(listOf(SafetySymptom.NUMBNESS, SafetySymptom.SHARP_PAIN), SafetySymptoms.decode(json))
        assertThrows(IllegalArgumentException::class.java) { SafetySymptoms.encode(emptyList()) }
        assertThrows(UnknownEnumCodeException::class.java) { SafetySymptoms.decode("[\"nepoznat\"]") }
        runBlocking {
            val id = dao.insertSafetyEvent(fx.safetyEvent(symptomsJson = json))
            assertEquals(
                listOf(SafetySymptom.NUMBNESS, SafetySymptom.SHARP_PAIN),
                checkNotNull(dao.safetyEvent(id)).symptoms(),
            )
        }
    }

    @Test
    fun `specijalizacija engine - red - engine`() =
        runBlocking<Unit> {
            val target = SpecializationTarget(muscle = MuscleGroup.DELT_SIDE, priority = SpecPriority.HIGH)
            val id = dao.insertSpecializationTarget(target.toEntity(ChangeSource.ENGINE, now, note = "podrazumevano"))
            val stored = checkNotNull(dao.specializationTarget(id))
            assertEquals(target, stored.toEngine())
            assertEquals(ChangeSource.ENGINE, stored.source)
            assertEquals(1, stored.activeMarker)
            assertEquals(listOf(target), dao.activeSpecializationTargets().map { it.toEngine() })
        }

    @Test
    fun `accessory engine - red - engine`() =
        runBlocking<Unit> {
            val progress =
                AccessoryProgress(
                    exercise = ExerciseCode.ODRUCENJE_BUCICAMA,
                    state = AccessoryState.PROGRESSING,
                    sets = 3,
                    reps = 12,
                    loadG = 7_500,
                )
            val context =
                AccessoryEntityContext(
                    repMin = 8,
                    targetRirMin = 1,
                    targetRirMax = 3,
                    exposuresPerWeek = 2,
                    reasonCode = ReasonCode.INITIAL_PLAN,
                    source = ChangeSource.ENGINE,
                    effectiveFrom = LocalDate.parse("2026-11-16"),
                    engineVersion = "2.0.0",
                    ruleConfigId = parents.ruleConfig,
                    proposedAt = now,
                    unilateral = true,
                    restSec = 75,
                    tempo = "2-0-1",
                )
            val id = dao.insertAccessoryProgress(progress.toEntity(context))
            val stored = checkNotNull(dao.accessoryProgress(id))
            assertEquals(
                progress.copy(targetReps = 8, variantCode = "std", unilateral = true, tempo = "2-0-1"),
                stored.toEngine(),
            )
            val proposed = progress.copy(targetReps = 10, variantCode = "sporije", tempo = "3-0-1")
            val proposedRow = proposed.toEntity(context)
            assertEquals(10, proposedRow.repMin)
            assertEquals(12, proposedRow.repMax)
            assertEquals("sporije", proposedRow.variantCode)
            assertEquals("3-0-1", proposedRow.tempo)
            assertEquals("odrucenje_bucicama", stored.exerciseCode)
            assertEquals(8, stored.repMin)
            assertEquals(12, stored.repMax)
            assertTrue(stored.unilateral)
            assertEquals(75, stored.restSec)
            assertEquals(1, stored.openMarker)
            // Bez serija ili ponavljanja nema reda.
            assertThrows(IllegalArgumentException::class.java) { progress.copy(sets = null).toEntity(context) }
            assertThrows(IllegalArgumentException::class.java) { progress.copy(reps = null).toEntity(context) }
        }

    @Test
    fun `skok progresije menja samo jednu dimenziju`() {
        val rc = parents.ruleConfig
        val base = fx.accessory(rc, loadG = 5_000, sets = 3)
        assertTrue(base.changedDimensions(base).isEmpty())
        assertEquals(setOf(AccessoryDimension.LOAD), base.copy(loadG = 6_000).changedDimensions(base))
        assertEquals(setOf(AccessoryDimension.SETS), base.copy(sets = 4).changedDimensions(base))
        assertEquals(
            setOf(AccessoryDimension.SUPPORT_HEIGHT),
            base.copy(supportHeightCm = 30).changedDimensions(base),
        )
        assertTrue(base.copy(sets = 4).isSingleDimensionJump(base))
        assertFalse(base.copy(sets = 4, loadG = 6_000).isSingleDimensionJump(base))
    }
}
