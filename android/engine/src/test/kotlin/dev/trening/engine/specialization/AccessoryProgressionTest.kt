package dev.trening.engine.specialization

import dev.trening.engine.model.AccessoryState
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.SpecPriority
import dev.trening.engine.model.WeekDraft
import dev.trening.engine.model.WeekKind
import dev.trening.engine.rules.RuleConfigs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class AccessoryProgressionTest {
    private val config = RuleConfigs.current
    private val exercise = ExerciseCode.ODRUCENJE_BUCICAMA
    private val monday = LocalDate.of(2026, 11, 16)
    private val thursday = monday.plusDays(3)
    private val saturday = monday.plusDays(5)
    private val current =
        AccessoryProgress(exercise, AccessoryState.HOLDING, sets = 2, reps = 20, loadG = 3000, targetReps = 20)
    private val atTop = listOf(exposure(day = -7), exposure(day = -4))
    private val progression =
        AccessoryProgressionInput(
            exercise,
            current,
            atTop,
            availableLoadsG = listOf(5000, 3000, 3500, 3500),
            setsAllowed = 2,
        )

    @Test
    fun `AT17 propose smallest available step after two comparable exposures`() {
        val result = evaluateAccessoryProgression(progression, config)
        assertEquals(ReasonCode.ACCESSORY_LOAD_UP, result.reason)
        assertTrue(result.requiresConfirmation)
        assertEquals(AccessoryState.PROGRESSING, result.next.state)
        assertEquals(3500, result.next.loadG)
        assertEquals(2, result.next.sets)
        assertEquals(12, result.next.targetReps)
        assertNull(result.next.supportHeightCm)
        assertEquals(result, evaluateAccessoryProgression(progression, config))
    }

    @Test
    fun `height is the only load dimension for decline`() {
        val decline = ExerciseCode.DECLINE_SKLEK
        val prior =
            AccessoryProgress(
                decline,
                AccessoryState.HOLDING,
                sets = 1,
                reps = 15,
                supportHeightCm = 20,
                targetReps = 15,
            )
        val history =
            atTop.map {
                it.copy(supportHeightCm = 20, loadG = null, repsBySet = listOf(15), rirBySet = listOf(3))
            }
        val input =
            progression.copy(
                exercise = decline,
                current = prior,
                exposures = history,
                availableSupportHeightsCm = listOf(30, 20, 25),
            )
        val result = evaluateAccessoryProgression(input, config)
        assertEquals(25, result.next.supportHeightCm)
        assertNull(result.next.loadG)
        assertEquals(1, result.next.sets)
        assertEquals(8, result.next.targetReps)
    }

    @Test
    fun `absent response or mismatch in reps RIR and variant prevents progression`() {
        val variants =
            listOf(
                atTop.last().copy(toleratedNextDay = null),
                atTop.last().copy(repsBySet = listOf(21, 20)),
                atTop.last().copy(goodTechnique = false),
                atTop.last().copy(rirBySet = listOf(2, 4)),
                atTop.last().copy(repsBySet = listOf(19, 20)),
                atTop.last().copy(tempo = "sporije"),
                atTop.last().copy(variantCode = "drugi_hvat"),
                atTop.last().copy(band = "slabija"),
                atTop.last().copy(unilateral = true),
                atTop.last().copy(loadG = 3500),
                atTop.last().copy(date = atTop.first().date),
            )
        for (variant in variants) {
            val result =
                evaluateAccessoryProgression(progression.copy(exposures = listOf(atTop.first(), variant)), config)
            assertEquals(current, result.next)
            assertFalse(result.requiresConfirmation)
        }
        val adverse = progression.copy(exposures = listOf(atTop.first(), atTop.last().copy(toleratedNextDay = false)))
        val paused = evaluateAccessoryProgression(adverse, config)
        assertEquals(AccessoryState.PAUSED, paused.next.state)
        assertEquals(ReasonCode.ACCESSORY_REDUCE, paused.reason)
        val thresholds = config.specialization.copy(progressionExposuresAtTop = 3)
        assertEquals(current, evaluateAccessoryProgression(progression, config.copy(specialization = thresholds)).next)
    }

    @Test
    fun `reps increase within range and a set is proposed only with extra budget and no weight step`() {
        val submax =
            progression.copy(
                current = current.copy(targetReps = 14),
                exposures = atTop.map { it.copy(repsBySet = listOf(14, 14)) },
            )
        val reps = evaluateAccessoryProgression(submax, config)
        assertEquals(ReasonCode.ACCESSORY_REPS_UP, reps.reason)
        assertEquals(15, reps.next.targetReps)
        assertEquals(current.loadG, reps.next.loadG)
        assertEquals(current.sets, reps.next.sets)

        val oneSet = current.copy(sets = 1)
        val limited =
            progression.copy(
                current = oneSet,
                availableLoadsG = listOf(3000),
                exposures = atTop.map { it.copy(repsBySet = listOf(20), rirBySet = listOf(3)) },
            )
        val sets = evaluateAccessoryProgression(limited, config)
        assertEquals(ReasonCode.ACCESSORY_SET_UP, sets.reason)
        assertEquals(2, sets.next.sets)
        assertEquals(3000, sets.next.loadG)
        assertEquals(12, sets.next.targetReps)
        assertEquals(oneSet, evaluateAccessoryProgression(limited.copy(setsAllowed = 1), config).next)
        assertEquals(
            current,
            evaluateAccessoryProgression(progression.copy(rejectedSteps = listOf(3500)), config).next,
        )
    }

    @Test
    fun `calibration uses a measured technique RIR and next-day response at actual available load`() {
        val observation = exposure(-4).copy(repsBySet = listOf(12), rirBySet = listOf(4))
        val uncalibrated = progression.copy(current = null, exposures = emptyList())
        val result = evaluateAccessoryProgression(uncalibrated, config)
        assertEquals(AccessoryState.CALIBRATING, result.next.state)
        assertNull(result.next.loadG)

        val evidence =
            listOf(
                observation.copy(loadG = 500, date = monday.minusDays(10)),
                observation.copy(loadG = 3000, toleratedNextDay = false),
                observation.copy(loadG = 3500),
                observation.copy(loadG = 5000),
            )
        val calibrated = evaluateAccessoryProgression(uncalibrated.copy(exposures = evidence), config)
        assertEquals(3500, calibrated.next.loadG)
        assertEquals(12, calibrated.next.targetReps)
        assertEquals(1, calibrated.next.sets)
        assertTrue(calibrated.requiresConfirmation)

        val oldEquipmentGone = progression.copy(availableLoadsG = listOf(5000), exposures = emptyList())
        val reset = evaluateAccessoryProgression(oldEquipmentGone, config)
        assertEquals(AccessoryState.CALIBRATING, reset.next.state)
        assertNull(reset.next.loadG)
    }

    @Test
    fun `recovery stays conservative symptoms stop work and normal cycle transition preserves prescription`() {
        for (phase in listOf(RecoveryPhaseType.PLANNED_DELOAD, RecoveryPhaseType.TAPER)) {
            val deload = evaluateAccessoryProgression(progression.copy(recovery = phase), config)
            assertEquals(AccessoryState.REDUCED, deload.next.state)
            assertEquals(1, deload.next.sets)
            assertEquals(12, deload.next.targetReps)
            assertFalse(deload.requiresConfirmation)
        }
        val symptomatic = evaluateAccessoryProgression(progression.copy(provokingSymptoms = true), config)
        assertEquals(AccessoryState.PAUSED, symptomatic.next.state)
        assertEquals(0, symptomatic.next.sets)
        assertEquals(ReasonCode.ACCESSORY_REDUCE, symptomatic.reason)
        assertEquals(3000, symptomatic.next.loadG)
        assertEquals(
            ReasonCode.SPEC_NO_EQUIPMENT,
            evaluateAccessoryProgression(progression.copy(availableLoadsG = emptyList()), config).reason,
        )
        assertEquals(
            ReasonCode.SPEC_NO_BUDGET,
            evaluateAccessoryProgression(progression.copy(setsAllowed = 0), config).reason,
        )
        assertEquals(current, evaluateAccessoryProgression(progression.copy(exposures = emptyList()), config).next)
    }

    @Test
    fun `deload and taper pause a single set and training resumes at the minimum dose`() {
        val decline = ExerciseCode.DECLINE_SKLEK
        val lateralInput = progression.copy(current = current.copy(sets = 1), exposures = emptyList())
        val declineInput =
            AccessoryProgressionInput(
                decline,
                AccessoryProgress(decline, AccessoryState.HOLDING, sets = 1, supportHeightCm = 20),
                availableSupportHeightsCm = listOf(20),
                setsAllowed = 1,
            )
        val cases =
            listOf(lateralInput to config.specialization.lateralRaise, declineInput to config.specialization.decline)
        for ((input, range) in cases) {
            for (phase in listOf(RecoveryPhaseType.PLANNED_DELOAD, RecoveryPhaseType.TAPER)) {
                val paused = evaluateAccessoryProgression(input.copy(recovery = phase), config)
                assertEquals(AccessoryState.PAUSED, paused.next.state)
                assertEquals(0, paused.next.sets)
                assertEquals(ReasonCode.ACCESSORY_REDUCE, paused.reason)

                val resumed = evaluateAccessoryProgression(input.copy(current = paused.next), config)
                assertEquals(AccessoryState.HOLDING, resumed.next.state)
                assertEquals(range.setsMin, resumed.next.sets)
                assertEquals(paused.next.loadG, resumed.next.loadG)
                assertEquals(paused.next.supportHeightCm, resumed.next.supportHeightCm)
                assertFalse(resumed.requiresConfirmation)
            }
        }
    }

    @Test
    fun `weekly placements follow main work and third Saturday needs comparable tolerance within configured limit`() {
        val confirmed = current.copy(sets = 1, targetReps = 12)
        val history = atTop.map { it.copy(repsBySet = listOf(12), rirBySet = listOf(3)) }
        val draft = week()
        val proposed = applySpecialization(draft, specialization(confirmed, history = history), config)
        assertEquals(listOf(monday, thursday, saturday), addedDates(proposed))
        for (day in proposed.draft.days) {
            val block = day.blocks.last()
            assertEquals(1, block.position)
            assertEquals(1, block.sets)
            assertEquals(90, block.restSec)
            assertEquals(3000, block.items.single().loadG)
            assertEquals(12, block.items.single().reps)
            assertEquals(20, block.items.single().repRangeMax)
            assertEquals(4, block.items.single().targetRir)
            assertNull(block.items.single().baseCode)
        }
        val survey = specialization(confirmed, history = history.take(1))
        assertEquals(listOf(monday, thursday), addedDates(applySpecialization(draft, survey, config)))
        val lowerCap = config.copy(specialization = config.specialization.copy(exposuresPerWeekMax = 1))
        assertEquals(
            listOf(monday),
            addedDates(applySpecialization(draft, specialization(confirmed, history = history), lowerCap)),
        )
        val recovery = draft.copy(weekKind = WeekKind.TAPER)
        assertEquals(
            recovery,
            applySpecialization(recovery, specialization(confirmed, history = history), config).draft,
        )
        val newCycle = specialization(confirmed, goal = Goal.MAX)
        val sameLoad = applySpecialization(draft, newCycle, config)
        assertEquals(
            3000,
            sameLoad.draft.days
                .first()
                .blocks
                .last()
                .items
                .single()
                .loadG,
        )
    }

    @Test
    fun `AT18 the week omits unavailable or unbudgeted lateral raise and removes any provoking accessory`() {
        val draft = week()
        val equipmentMissing = specialization(current).copy(equipment = emptyList())
        val noEquipment = applySpecialization(draft, equipmentMissing, config)
        assertEquals(ReasonCode.SPEC_NO_EQUIPMENT, noEquipment.modifications.single().reason)
        assertEquals(draft, noEquipment.draft)
        val noBudget = specialization(current, budget = emptyMap())
        assertEquals(
            ReasonCode.SPEC_NO_BUDGET,
            applySpecialization(draft, noBudget, config).modifications.single().reason,
        )
        val noPrescription = specialization(current.copy(state = AccessoryState.CALIBRATING))
        assertEquals(
            ReasonCode.ACCESSORY_OMITTED,
            applySpecialization(draft, noPrescription, config).modifications.single().reason,
        )

        val existing = applySpecialization(draft, specialization(current), config).draft
        val symptom = specialization(current).copy(lateralRaise = LateralRaiseWeekInput(provokingSymptoms = true))
        val removed = applySpecialization(existing, symptom, config)
        assertEquals(draft, removed.draft)
        assertTrue(removed.modifications.all { it.reason == ReasonCode.ACCESSORY_REDUCE })
    }

    @Test
    fun `the week omits a lateral raise prescription below the minimum dose as a reduction`() {
        val draft = week()
        for (state in listOf(AccessoryState.REDUCED, AccessoryState.PAUSED)) {
            val outcome = applySpecialization(draft, specialization(current.copy(sets = 0, state = state)), config)
            assertEquals(draft, outcome.draft)
            assertEquals(ReasonCode.ACCESSORY_REDUCE, outcome.modifications.single().reason)
        }
    }

    private fun addedDates(outcome: SpecializationOutcome) =
        outcome.modifications.filter { it.reason == ReasonCode.SPEC_LATERAL_RAISE }.map { it.target.date }

    private fun specialization(
        progress: AccessoryProgress,
        history: List<AccessoryExposure> = emptyList(),
        budget: Map<LocalDate, Int> = mapOf(monday to 1, thursday to 2, saturday to 2),
        goal: Goal = Goal.IZGLED,
    ) = SpecializationInput(
        goal = goal,
        targets = listOf(SpecializationTarget(MuscleGroup.DELT_SIDE, SpecPriority.HIGH)),
        equipment = listOf(EquipmentKind.DUMBBELL),
        accessories = listOf(progress),
        lateralRaise = LateralRaiseWeekInput(listOf(2000, 3000, 5000), budget, history),
    )

    private fun exposure(day: Long) =
        AccessoryExposure(
            date = monday.plusDays(day),
            repsBySet = listOf(20, 20),
            rirBySet = listOf(3, 4),
            goodTechnique = true,
            toleratedNextDay = true,
            loadG = 3000,
        )

    private fun week(): WeekDraft {
        val setup =
            GeneratedBlock(
                position = 0,
                kind = BlockKind.RAVNE,
                restKind = RestKind.FIKSNA,
                restSec = 90,
                sets = 3,
                items = listOf(GeneratedItem(0, ExerciseCode.SKLEK, reps = 12, perLeg = false)),
            )
        return WeekDraft(
            weekIndex = 2,
            weekKind = WeekKind.TRENING,
            days =
                listOf(monday, thursday, saturday).map {
                    DraftDay(it, 2, WeekKind.TRENING, DayType.UPPER, blocks = listOf(setup))
                },
        )
    }
}
