package dev.trening.engine

import dev.trening.engine.elbow.PainLogEntry
import dev.trening.engine.elbow.PhaseProposal
import dev.trening.engine.elbow.ProposeOptions
import dev.trening.engine.elbow.WorstTraining
import dev.trening.engine.injury.InjuryInput
import dev.trening.engine.injury.InjuryOutcome
import dev.trening.engine.injury.Restriction
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.AccessoryState
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.CycleInput
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.Dose
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.Modification
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.Scope
import dev.trening.engine.model.Side
import dev.trening.engine.model.SpecPriority
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.model.TestWeekInput
import dev.trening.engine.model.WeekDraft
import dev.trening.engine.model.WeekKind
import dev.trening.engine.periodization.MacrocycleInput
import dev.trening.engine.periodization.NextCycleInput
import dev.trening.engine.provenance.EngineStamps
import dev.trening.engine.readiness.CheckIn
import dev.trening.engine.readiness.ReadinessInput
import dev.trening.engine.readiness.RegionPain
import dev.trening.engine.readiness.RetestInput
import dev.trening.engine.readiness.SessionTolerance
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.specialization.AccessoryProgress
import dev.trening.engine.specialization.SpecializationInput
import dev.trening.engine.specialization.SpecializationTarget
import dev.trening.engine.state.GuardContext
import dev.trening.engine.today.OpenProposal
import dev.trening.engine.today.TodaySnapshot
import dev.trening.engine.trainingmax.TestRecord
import dev.trening.engine.trainingmax.TestResolutionInput
import dev.trening.engine.week.WeekInput
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate

/** Mali, ali potpuni primerci v2 ugovora za testove fasade i JSON round-trip (T009). */
object V2Samples {
    val on: LocalDate = LocalDate.of(2026, 11, 16)

    val config = RuleConfigs.V1

    val stamp = EngineStamps.create(JsonPrimitive("uzorak"), config, on)

    val schedule: Schedule =
        mapOf(
            ScheduleDay.PON to ScheduleSlot.UPPER,
            ScheduleDay.UTO to ScheduleSlot.NOGE,
            ScheduleDay.SRE to ScheduleSlot.ODMOR,
            ScheduleDay.CET to ScheduleSlot.UPPER,
            ScheduleDay.PET to ScheduleSlot.NOGE,
            ScheduleDay.SUB to ScheduleSlot.UPPER,
            ScheduleDay.NED to ScheduleSlot.ODMOR,
        )

    val cycleInput =
        CycleInput(
            goal = Goal.MAX,
            elbowMode = false,
            startDate = "2026-11-16",
            schedule = schedule,
            tests = emptyList(),
            cycleOrdinal = 1,
        )

    val testWeekInput = TestWeekInput(goal = Goal.MAX, elbowMode = false, startDate = "2026-11-16", schedule = schedule)

    val modification =
        Modification(
            seq = 1,
            stage = PipelineStage.READINESS,
            reason = ReasonCode.READINESS_YELLOW_MULTI,
            source = RuleRef(config.id, "readiness.yellowMultiReductionMinFraction"),
            target = ItemRef(date = on, weekIndex = 2, blockIndex = 0, itemIndex = 1, exercise = ExerciseCode.ZGIB),
            before = Dose(sets = 4, reps = 10, pct = 0.7, restSec = 90),
            after = Dose(sets = 3, reps = 10, pct = 0.7, restSec = 90),
            scope = Scope.SESSION,
            requiresConfirmation = false,
            action = AdjustmentAction.REDUCE_SETS,
            args = mapOf("sets" to "1"),
        )

    val day =
        DraftDay(
            date = on,
            weekIndex = 2,
            weekKind = WeekKind.TRENING,
            dayType = DayType.UPPER,
            blocks =
                listOf(
                    GeneratedBlock(position = 0, kind = BlockKind.TEKST, restKind = RestKind.NEMA, items = emptyList()),
                ),
        )

    val weekDraft =
        WeekDraft(weekIndex = 2, weekKind = WeekKind.TRENING, days = listOf(day), modifications = listOf(modification))

    val planDraft = PlanDraft(days = listOf(day))

    val safety =
        SafetyConstraints(
            elbowPhase = ElbowPhase.L1,
            dipsPhase = DipsPhase.P0,
            restrictions = listOf(Restriction(RestrictionKind.FORBID_FAMILY, family = ExerciseFamily.PROPADANJE)),
            actions = listOf(SafetyAction.STOP_AFFECTED),
        )

    val checkIn =
        CheckIn(
            date = on,
            sleepHours = 5.5,
            energy = 2,
            fatigue = 4,
            stress = 3,
            pain = listOf(RegionPain(BodyRegion.ELBOW, Side.LEVI, 2)),
        )

    val sessions =
        listOf(SessionTolerance(date = on.minusDays(2), toleratedWell = false, sessionRpe = 8, performanceRatio = 0.85))

    val painLog =
        PainLogEntry(
            id = "p1",
            planDayId = "d1",
            date = "2026-11-14",
            moment = PainMoment.TOKOM,
            arm = Side.DESNI,
            side = PainLocation.SPOLJA,
            score = 3,
        )

    val history: List<PhaseHistoryEntry> = listOf(PhaseHistoryEntry.Elbow(ElbowPhase.L1, "2026-11-01"))

    val proposeOptions = ProposeOptions(startDate = "2026-11-01")

    val phaseProposal =
        PhaseProposal(
            kind = PhaseKind.L,
            from = "L1",
            to = "L2",
            decision = PhaseDecisionKind.NAPRED,
            evidence = listOf("p1"),
            worst = WorstTraining(planDayId = "d1", date = "2026-11-14", during = 3),
            windowStart = "2026-11-01",
            trainings = 3,
        )

    val macrocycleInput =
        MacrocycleInput(
            startDate = on,
            horizonWeeks = 26,
            priorities = mapOf(Goal.MAX to 50, Goal.IZDRZLJIVOST to 25, Goal.IZGLED to 25),
            elbowMode = false,
            schedule = schedule,
        )

    val nextCycleInput =
        NextCycleInput(
            priorities = mapOf(Goal.MAX to 50, Goal.IZDRZLJIVOST to 25, Goal.IZGLED to 25),
            realizedDevelopmentWeeks = mapOf(Goal.MAX to 6),
            prospectiveDevelopmentWeeks = 12,
            equipment = listOf(EquipmentKind.PULLUP_BAR, EquipmentKind.DIP_BARS),
            schedule = schedule,
            elbowMode = false,
        )

    val testResolutionInput =
        TestResolutionInput(
            goal = Goal.MAX,
            elbowMode = true,
            elbowPhase = ElbowPhase.L1,
            current =
                listOf(
                    TestRecord(
                        testCode = TestCode.Z,
                        protocol = TestProtocol.SUBMAKS_RIR,
                        status = TestResultStatus.OBSERVED,
                        date = on,
                        observedReps = 10,
                        reportedRir = 2,
                    ),
                ),
        )

    val weekInput =
        WeekInput(cycle = cycleInput, weekIndex = 2, weekStart = on, trainingMaxes = mapOf(TestCode.Z to 10))

    val readinessInput = ReadinessInput(checkIn = checkIn, plannedDay = day, recentSessions = sessions, safety = safety)

    val injuryInput =
        InjuryInput(
            region = BodyRegion.ELBOW,
            elbowPhase = ElbowPhase.L1,
            symptoms = listOf(SafetySymptom.TINGLING),
            painLogs = listOf(painLog),
            phaseHistory = history,
            cycleStart = on.minusDays(14),
        )

    val injuryOutcome =
        InjuryOutcome(constraints = safety, proposals = listOf(phaseProposal), assessmentRequired = true, stamp = stamp)

    val specializationInput =
        SpecializationInput(
            goal = Goal.IZGLED,
            targets = listOf(SpecializationTarget(MuscleGroup.CHEST_UPPER, SpecPriority.HIGH)),
            equipment = listOf(EquipmentKind.DUMBBELL),
            accessories = listOf(AccessoryProgress(ExerciseCode.DECLINE_SKLEK, AccessoryState.CALIBRATING)),
        )

    val retestInput = RetestInput(checkIn = checkIn, recentSessions = sessions, plannedTests = listOf(TestCode.Z))

    val guards = GuardContext(batteryLocked = true, baselineConfirmed = true)

    val todaySnapshot =
        TodaySnapshot(
            todayDayType = DayType.UPPER,
            openProposals = listOf(OpenProposal("plan_version", 1)),
            missingMorningPainDates = listOf(on.minusDays(1)),
            nextTrainingDate = on.plusDays(1),
        )
}
