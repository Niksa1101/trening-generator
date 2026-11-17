package dev.trening.engine.rules

import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.SafetySymptom
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** `rules-2026.11-v1` (TECH 4.8): vrednosti iz PRD v2, registar i pinovan hes. */
class RuleConfigTest {
    private val v1 = RuleConfigs.V1

    @Test
    fun `heuristike PRD v2`() {
        // F16.2
        assertEquals(6.0, v1.readiness.sleepHoursYellowBelow)
        assertEquals(2, v1.readiness.energyYellowAtMost)
        assertEquals(4, v1.readiness.fatigueYellowAtLeast)
        assertEquals(4, v1.readiness.stressYellowAtLeast)
        assertEquals(0.15, v1.readiness.yellowMultiReductionMinFraction)
        assertEquals(0.25, v1.readiness.yellowMultiReductionMaxFraction)
        // F16.3: 2 od 3, pad 10%
        assertEquals(3, v1.trend.windowSessions)
        assertEquals(2, v1.trend.badSessionsInWindow)
        assertEquals(0.10, v1.trend.performanceDropFraction)
        // F19.3: +5% ili +1
        assertEquals(0.05, v1.trainingMax.revisionMaxIncreaseFraction)
        assertEquals(1, v1.trainingMax.revisionMaxIncreaseReps)
        // F18.1: 30-50%
        assertEquals(0.30, v1.deload.plannedReductionMinFraction)
        assertEquals(0.50, v1.deload.plannedReductionMaxFraction)
        assertEquals(2, v1.deload.transitionWeeksDefault)
        // F20.2, F20.3
        assertEquals(0.30, v1.specialization.inclineReductionMinFraction)
        assertEquals(0.50, v1.specialization.inclineReductionMaxFraction)
        with(v1.specialization.decline) {
            assertEquals(listOf(1, 2, 8, 15, 2, 4), listOf(setsMin, setsMax, repsMin, repsMax, rirMin, rirMax))
        }
        with(v1.specialization.lateralRaise) {
            assertEquals(
                listOf(1, 2, 12, 20, 3, 4, 60, 90, 2),
                listOf(setsMin, setsMax, repsMin, repsMax, rirMin, rirMax, restSecMin, restSecMax, exposuresPerWeek),
            )
        }
        // F20.3: skok opterecenja posle 2 izlozenosti na gornjoj granici; najvise 3 izlozenosti nedeljno (DB check 0-3)
        assertEquals(2, v1.specialization.progressionExposuresAtTop)
        assertEquals(3, v1.specialization.exposuresPerWeekMax)
        // F7.4, F7.8, F7.10
        assertEquals(0.15, v1.elbow.weeklyGrowthCapFraction)
        assertEquals(2, v1.elbow.minPhaseWeeks)
        assertEquals(3, v1.elbow.deloadAfterDevelopmentWeeks)
        assertEquals(14, v1.elbow.proposalMinDays)
        assertEquals(3, v1.elbow.proposalMinTrainings)
        // TECH 4.6
        assertEquals(3, v1.validator.maxFixpointPasses)
    }

    @Test
    fun `svaki simptom F17 je hard stop, hitni simptomi traze hitnu pomoc`() {
        assertEquals(SafetySymptom.entries.toSet(), v1.hardStop.map { it.symptom }.toSet())
        assertEquals(
            v1.hardStop.size,
            v1.hardStop
                .map { it.symptom }
                .toSet()
                .size,
        )
        SafetySymptom.entries.forEach { assertTrue(v1.hardStopActions(it).isNotEmpty(), it.code) }
        listOf(
            SafetySymptom.CHEST_PAIN,
            SafetySymptom.FAINTING,
            SafetySymptom.SEVERE_DYSPNEA,
            SafetySymptom.PALPITATIONS,
        ).forEach { assertTrue(SafetyAction.URGENT_CARE in v1.hardStopActions(it), it.code) }
        assertTrue(SafetyAction.SEEK_ASSESSMENT in v1.hardStopActions(SafetySymptom.TINGLING))
        assertEquals(emptyList<SafetyAction>(), v1.copy(hardStop = emptyList()).hardStopActions(SafetySymptom.NUMBNESS))
    }

    @Test
    fun `combinable je neuredjen par`() {
        assertTrue(v1.isCombinable(ReasonCode.PLANNED_DELOAD, ReasonCode.READINESS_YELLOW_MULTI))
        assertTrue(v1.isCombinable(ReasonCode.READINESS_YELLOW_MULTI, ReasonCode.PLANNED_DELOAD))
        assertTrue(v1.isCombinable(ReasonCode.TAPER, ReasonCode.READINESS_YELLOW_MULTI))
        // Isti signal se ne primenjuje dvaput (F21.1): reaktivni deload dolazi iz readiness trenda.
        assertFalse(v1.isCombinable(ReasonCode.REACTIVE_DELOAD, ReasonCode.READINESS_YELLOW_MULTI))
        assertFalse(v1.isCombinable(ReasonCode.INJURY_PHASE_CAP, ReasonCode.PLANNED_DELOAD))
    }

    @Test
    fun `registar`() {
        assertEquals(RuleConfigs.V1_ID, v1.id)
        assertEquals("rules-2026.11-v1", RuleConfigs.V1_ID)
        assertSame(v1, RuleConfigs.byId.getValue(RuleConfigs.V1_ID))
        assertSame(v1, RuleConfigs.get(RuleConfigs.V1_ID))
        assertSame(v1, RuleConfigs.current)
        val e = assertThrows<EngineException> { RuleConfigs.get("rules-1999-v0") }
        assertEquals("unknown_rule_config", e.code)
    }

    @Test
    fun `hes je SHA-256 kanonskog JSON-a i stabilan`() {
        assertEquals(V1_HASH, RuleConfigs.hash(v1))
        assertEquals(RuleConfigs.hash(v1), RuleConfigs.hash(v1.copy()))
        assertTrue(RuleConfigs.canonicalJson(v1).startsWith("{\"combinable\":[{\"first\":\"planned_deload\""))
        assertNotEquals(V1_HASH, RuleConfigs.hash(v1.copy(trend = v1.trend.copy(performanceDropFraction = 0.11))))
        // Round-trip kroz strogi JSON ne menja hes.
        val back =
            EngineJson.decodeFromString(
                RuleConfig.serializer(),
                EngineJson.encodeToString(RuleConfig.serializer(), v1),
            )
        assertEquals(v1, back)
        assertEquals(V1_HASH, RuleConfigs.hash(back))
    }

    private companion object {
        /** Menja se samo kad tiket doda polje u v1 pre prvog release-a (D126-engine, T009); posle toga nov id. */
        const val V1_HASH = "da0f49844d0c5dd193d595a7c1903f1ab2a34a5ee78e621df046a290f81f7e81"
    }
}
