package dev.trening.app.feature.test

import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.EntityMarkers
import dev.trening.data.db.entity.EquipmentItemEntity
import dev.trening.data.db.entity.InjuryStateEntity
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.data.db.entity.RuleConfigEntity
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.entity.TrainingProfileEntity
import dev.trening.data.db.mapper.ScheduleJson
import dev.trening.data.repo.TestObservationRepository
import dev.trening.data.repo.TestResultDraft
import dev.trening.data.repo.TestResultOutcome
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.Goal
import dev.trening.engine.model.InjuryActivationSource
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.templates.TEST_DEFS
import java.time.Instant
import java.time.LocalDate

/** Ciklus u `testing` sa baterijom test nedelje 16-22. nov 2026 (pon-ned) i profilom sa rasporedom pon/sre/pet upper. */
internal object TestDanFixture {
    val monday: LocalDate = LocalDate.of(2026, 11, 16)
    val tuesday: LocalDate = monday.plusDays(1)
    private val now = Instant.parse("2026-11-16T07:00:00Z")

    val schedule: Schedule =
        mapOf(
            ScheduleDay.PON to ScheduleSlot.UPPER,
            ScheduleDay.UTO to ScheduleSlot.NOGE,
            ScheduleDay.SRE to ScheduleSlot.UPPER,
            ScheduleDay.CET to ScheduleSlot.NOGE,
            ScheduleDay.PET to ScheduleSlot.UPPER,
            ScheduleDay.SUB to ScheduleSlot.ODMOR,
            ScheduleDay.NED to ScheduleSlot.ODMOR,
        )

    /** Vraca id baterije. */
    suspend fun insert(
        database: TreningDatabase,
        goal: Goal = Goal.MAX,
        status: TestBatteryStatus = TestBatteryStatus.PLANNED,
        elbow: Boolean = false,
        batteryId: Long = 0,
        trainingSchedule: Schedule = schedule,
        fixedItems: Boolean = true,
    ): Long {
        val rule = database.profileDao().insertRuleConfig(RuleConfigEntity(configHash = "fixture", createdAt = now))
        val macrocycles = database.macrocycleDao()
        val macro =
            macrocycles.insertMacrocycle(
                MacrocycleEntity(
                    status = MacrocycleStatus.ACTIVE,
                    horizonWeeks = 12,
                    startDate = monday,
                    targetEndDate = monday.plusWeeks(12),
                    createdAt = now,
                ),
            )
        val revision =
            macrocycles.insertMacrocycleRevision(
                MacrocycleRevisionEntity(
                    macrocycleId = macro,
                    revisionNo = 1,
                    status = DecisionStatus.CONFIRMED,
                    openMarker = null,
                    reasonCode = ReasonCode.INITIAL_PLAN,
                    source = ChangeSource.ENGINE,
                    priorityMaxPct = 100,
                    priorityIzdrzljivostPct = 0,
                    priorityIzgledPct = 0,
                    horizonWeeks = 12,
                    plannedEndDate = monday.plusWeeks(12),
                    plannedCyclesJson = "[]",
                    explanation = "Fixture",
                    engineVersion = "fixture",
                    ruleConfigId = rule,
                    inputsJson = "{}",
                    inputsHash = "a".repeat(64),
                    basedOnVersion = 1,
                    proposedAt = now,
                    decidedAt = now,
                ),
            )
        check(macrocycles.setCurrentRevision(macro, 1, revision, monday.plusWeeks(12)) == 1)
        val cycle =
            database.cycleDao().insertCycle(
                CycleEntity(
                    macrocycleId = macro,
                    macrocycleRevisionId = revision,
                    sequenceNo = 1,
                    goal = goal,
                    templateId = TemplateId.LETNJI,
                    templateVersion = "fixture_v1",
                    status = CycleStatus.TESTING,
                    planMarker = EntityMarkers.planCycle(CycleStatus.TESTING),
                    activeMarker = EntityMarkers.activeCycle(CycleStatus.TESTING),
                    developmentWeeks = 7,
                    plannedStartDate = monday,
                    plannedEndDate = monday.plusDays(6),
                    createdAt = now,
                ),
            )
        database.profileDao().insertTrainingProfile(
            TrainingProfileEntity(
                scheduleJson = ScheduleJson.encode(trainingSchedule),
                rehabEnabled = fixedItems,
                prehabEnabled = fixedItems,
                createdAt = now,
                updatedAt = now,
            ),
        )
        for (kind in EquipmentKind.entries) {
            database.profileDao().insertEquipmentItem(
                EquipmentItemEntity(
                    kind = kind,
                    loadG = 4_000.takeIf { kind == EquipmentKind.DUMBBELL },
                    addedAt = now,
                ),
            )
        }
        if (elbow) {
            database.injuryDao().insertInjuryState(
                InjuryStateEntity(
                    activationSource = InjuryActivationSource.WIZARD,
                    activatedOn = monday,
                    activatedAt = now,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
        return database
            .testDao()
            .insertTestBattery(
                TestBatteryEntity(
                    id = batteryId,
                    cycleId = cycle,
                    kind = TestBatteryKind.INITIAL,
                    status = TestBatteryStatus.PLANNED,
                    startDate = monday,
                    endDate = monday.plusDays(6),
                    createdAt = now,
                ),
            ).also { id ->
                check(database.cycleDao().setInitialBattery(cycle, 1, id) == 1)
                if (status != TestBatteryStatus.PLANNED) {
                    val version = checkNotNull(database.testDao().battery(id)).version
                    val locked = if (status == TestBatteryStatus.LOCKED) now else null
                    database.testDao().updateBatteryState(id, version, status, locked)
                }
            }
    }

    suspend fun enter(
        db: TreningDatabase,
        batteryId: Long,
        code: TestCode,
        reps: Int,
        rir: Int? = null,
    ) {
        val definition = TEST_DEFS.getValue(code)
        val draft =
            TestResultDraft(
                code = code,
                protocol = if (rir == null) definition.protocol else TestProtocol.SUBMAKS_RIR,
                exercise = definition.exercise,
                paused = definition.paused,
                reps = reps,
                rir = rir,
            )
        check(TestObservationRepository(db).save(batteryId, monday, draft, now) is TestResultOutcome.Saved)
    }
}
