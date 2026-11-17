package dev.trening.data.db.mapper

import dev.trening.data.db.MacrocycleFixtures
import dev.trening.data.db.converter.CommonConverters
import dev.trening.data.db.converter.MacrocycleConverters
import dev.trening.data.db.converter.UnknownEnumCodeException
import dev.trening.data.db.entity.EntityMarkers
import dev.trening.data.db.mapper.NO_CONDITIONS_HASH
import dev.trening.data.db.mapper.decodePlannedCycles
import dev.trening.data.db.mapper.priorities
import dev.trening.data.db.mapper.toCycleEntity
import dev.trening.data.db.mapper.toObservationEntity
import dev.trening.data.db.mapper.toPlannedCycle
import dev.trening.data.db.mapper.toPlannedCyclesJson
import dev.trening.data.db.mapper.toRevisionEntity
import dev.trening.data.db.mapper.toTestRecord
import dev.trening.data.db.mapper.toTrainingMaxMap
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.model.TmReason
import dev.trening.engine.periodization.MacrocyclePlan
import dev.trening.engine.periodization.PlannedCycle
import dev.trening.engine.trainingmax.TestRecord
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.LocalDate

class MacrocycleMappersTest {
    private val now = MacrocycleFixtures.NOW
    private val start = MacrocycleFixtures.START

    private val cycles =
        listOf(
            PlannedCycle(
                ordinal = 1,
                goal = Goal.MAX,
                templateVersion = "letnji_v1",
                startDate = start,
                endDate = start.plusWeeks(9).minusDays(1),
                developmentWeeks = 6,
                transitionWeeks = 1,
                elbowDeloadWeeks = 0,
                provisional = false,
            ),
            PlannedCycle(
                ordinal = 2,
                goal = Goal.IZGLED,
                templateVersion = "zimski_maxxing_v2",
                startDate = start.plusWeeks(8),
                endDate = start.plusWeeks(17),
                developmentWeeks = 7,
                transitionWeeks = 2,
                elbowDeloadWeeks = 1,
                provisional = true,
            ),
        )

    private val stamp =
        EngineStamp(
            engineVersion = "engine-test",
            legacyRulesVersion = "legacy-test",
            ruleConfigId = "rules-test",
            ruleConfigHash = "cfg-hash",
            evaluationDate = start,
            inputsHash = "inputs-hash",
        )

    @Test
    fun `planned_cycles_json je potpun round-trip`() {
        val json = cycles.toPlannedCyclesJson()
        assertEquals(cycles, decodePlannedCycles(json))
        assertEquals(emptyList<PlannedCycle>(), decodePlannedCycles("[]"))
    }

    @Test
    fun `okvirni ciklus u cycle red i nazad kroz reviziju`() {
        val plan =
            MacrocyclePlan(
                cycles = cycles,
                totalWeeks = 17,
                stamp = stamp,
                priorities = mapOf(Goal.MAX to 50, Goal.IZDRZLJIVOST to 30, Goal.IZGLED to 20),
            )
        val revision =
            plan.toRevisionEntity(
                macrocycleId = 1,
                revisionNo = 1,
                reasonCode = ReasonCode.INITIAL_PLAN,
                source = ChangeSource.ENGINE,
                ruleConfigId = 5,
                horizonWeeks = 26,
                explanation = "Objašnjenje.",
                inputsJson = "{\"a\":1}",
                basedOnVersion = 3,
                proposedAt = now,
            )
        assertEquals(DecisionStatus.PROPOSED, revision.status)
        assertEquals(EntityMarkers.ONE, revision.openMarker)
        assertEquals(cycles.last().endDate, revision.plannedEndDate)
        assertEquals("engine-test", revision.engineVersion)
        assertEquals("inputs-hash", revision.inputsHash)
        assertEquals(mapOf(Goal.MAX to 50, Goal.IZDRZLJIVOST to 30, Goal.IZGLED to 20), revision.priorities())
        assertEquals("{}", revision.deficitJson)

        for (planned in cycles) {
            val entity = planned.toCycleEntity(macrocycleId = 1, macrocycleRevisionId = 2, createdAt = now)
            assertEquals(planned.ordinal, entity.sequenceNo)
            assertEquals(planned.goal, entity.goal)
            assertEquals(planned.templateVersion, entity.templateVersion)
            assertEquals(planned.developmentWeeks, entity.developmentWeeks)
            assertEquals(planned.startDate, entity.plannedStartDate)
            assertEquals(planned.endDate, entity.plannedEndDate)
            assertEquals(CycleStatus.PROPOSED, entity.status)
            assertNull(entity.activeMarker)
            assertEquals(EntityMarkers.ONE, entity.planMarker)
            // Polja bez kolone (prelaz, lakat deload, provisional) se vraćaju iz revizije.
            assertEquals(planned, entity.toPlannedCycle(revision))
        }
        assertEquals(TemplateId.ZIMSKI, cycles[1].toCycleEntity(1, 2, now).templateId)
        assertEquals(TemplateId.LETNJI, cycles[0].toCycleEntity(1, 2, now).templateId)
        assertNull(cycles[0].toCycleEntity(1, 2, now).toPlannedCycle(revision.copy(plannedCyclesJson = "[]")))
    }

    @Test
    fun `ciklus u odbacenom statusu nema plan_marker`() {
        val discarded = cycles[0].toCycleEntity(1, 2, now, status = CycleStatus.DISCARDED)
        assertNull(discarded.planMarker)
        assertNull(discarded.activeMarker)
    }

    @Test
    fun `test zapis u posmatranje i nazad`() {
        val record =
            TestRecord(
                testCode = TestCode.Z,
                protocol = TestProtocol.SUBMAKS_RIR,
                status = TestResultStatus.OBSERVED,
                date = LocalDate.of(2026, 11, 18),
                observedReps = 20,
                reportedRir = 3,
                conditionsKey = "z|v1|sklek|tempo",
            )
        val entity =
            record.toObservationEntity(
                batteryId = 4,
                protocolCode = "submaks_rir_v1",
                protocolVersion = 1,
                exerciseCode = "sklek",
                createdAt = now,
                observedAt = now,
            )
        assertEquals(23, entity.estimatedMax)
        assertEquals(TestProtocol.SUBMAKS_RIR, entity.method)
        assertEquals(TestComparability.UNKNOWN, entity.comparability)
        assertEquals(record, entity.toTestRecord(record.date))

        val beep =
            TestRecord(TestCode.BEEP_Z, TestProtocol.BEEP, TestResultStatus.OBSERVED, record.date, observedLevel = 9)
        val beepEntity = beep.toObservationEntity(4, "beep_v1", 1, "sklek", now)
        assertNull(beepEntity.estimatedMax)
        assertEquals(NO_CONDITIONS_HASH, beepEntity.conditionsHash)
        assertEquals(beep, beepEntity.toTestRecord(record.date))
    }

    @Test
    fun `training max u mapu po bazi`() {
        val rule = 1L
        val list =
            listOf(
                MacrocycleFixtures.trainingMax(rule, TestCode.Z, 20, DecisionStatus.CONFIRMED),
                MacrocycleFixtures.trainingMax(rule, TestCode.N, 16, DecisionStatus.CONFIRMED),
            )
        assertEquals(mapOf(TestCode.Z to 20, TestCode.N to 16), list.toTrainingMaxMap())
    }

    @Test
    fun `konverteri pisu kod i odbijaju nepoznat`() {
        val converters = MacrocycleConverters()
        val common = CommonConverters()
        assertEquals("assessment_required", converters.cycleStatusToText(CycleStatus.ASSESSMENT_REQUIRED))
        assertEquals(CycleStatus.DISCARDED, converters.textToCycleStatus("discarded"))
        assertNull(converters.cycleStatusToText(null))
        assertNull(converters.textToCycleStatus(null))
        assertEquals(
            MacrocycleStatus.REVIEW,
            converters.textToMacrocycleStatus(converters.macrocycleStatusToText(MacrocycleStatus.REVIEW)),
        )
        assertEquals(TestCode.BEEP_P, common.textToTestCode(common.testCodeToText(TestCode.BEEP_P)))
        assertEquals(TmReason.INJURY_CONSERVATIVE, converters.textToTmReason("injury_conservative"))
        assertEquals(ReasonCode.INITIAL_PLAN, common.textToReasonCode("initial_plan"))
        assertEquals(TestBatteryKind.PARTIAL_RETEST, converters.textToTestBatteryKind("partial_retest"))
        assertEquals(TestBatteryStatus.CANCELLED, converters.textToTestBatteryStatus("cancelled"))
        val error = assertThrows(UnknownEnumCodeException::class.java) { converters.textToCycleStatus("nepoznato") }
        assertEquals("nepoznato", error.code)
        assertThrows(UnknownEnumCodeException::class.java) { common.textToGoal("min") }
    }

    @Test
    fun `markeri iz statusa prate DB 1_6`() {
        for (status in CycleStatus.entries) {
            val expectedActive =
                status !in
                    setOf(CycleStatus.PROPOSED, CycleStatus.COMPLETED, CycleStatus.ABORTED, CycleStatus.DISCARDED)
            assertEquals(expectedActive, EntityMarkers.activeCycle(status) == 1, status.code)
            assertEquals(status != CycleStatus.DISCARDED, EntityMarkers.planCycle(status) == 1, status.code)
        }
        for (status in MacrocycleStatus.entries) {
            val expectedActive =
                status in setOf(MacrocycleStatus.DRAFT, MacrocycleStatus.ACTIVE, MacrocycleStatus.REVIEW)
            assertEquals(expectedActive, EntityMarkers.activeMacrocycle(status) == 1, status.code)
        }
        for (status in DecisionStatus.entries) {
            assertEquals(status == DecisionStatus.PROPOSED, EntityMarkers.openProposal(status) == 1, status.code)
        }
    }
}
