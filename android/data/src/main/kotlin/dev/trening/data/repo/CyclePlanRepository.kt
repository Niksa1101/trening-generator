package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.AuditLogEntity
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.PlanVersionEntity
import dev.trening.data.db.entity.PlanVersionTrainingMaxEntity
import dev.trening.data.db.entity.RecoveryPhaseEntity
import dev.trening.data.db.entity.StateTransitionEntity
import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.data.db.entity.TrainingMaxRevisionEntity
import dev.trening.data.db.mapper.AuditDetails
import dev.trening.data.db.mapper.ScheduleJson
import dev.trening.data.db.mapper.ruleConfigEntity
import dev.trening.data.db.mapper.toEngine
import dev.trening.data.db.mapper.toProfile
import dev.trening.data.db.mapper.toRestriction
import dev.trening.data.db.mapper.toTestRecord
import dev.trening.data.db.mapper.toToleratedVolume
import dev.trening.data.tx.TransitionKeys
import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.legacy.cycleCalendar
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.CycleInput
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.EngineStorageJson
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.FixedItemSettings
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.PlanVersionKind
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.RecoveryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestInput
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.model.TmReason
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekKind
import dev.trening.engine.recovery.RecoveryLimits
import dev.trening.engine.recovery.RecoveryPhase
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.rules.RuleOverrides
import dev.trening.engine.specialization.LateralRaiseWeekInput
import dev.trening.engine.specialization.SpecializationInput
import dev.trening.engine.trainingmax.ConfirmedTrainingMax
import dev.trening.engine.trainingmax.RetestContinuation
import dev.trening.engine.trainingmax.TestResolutionInput
import dev.trening.engine.trainingmax.TrainingMaxProposal
import dev.trening.engine.trainingmax.forbiddenTestCodes
import dev.trening.engine.trainingmax.resolveTests
import dev.trening.engine.week.CyclePlan
import dev.trening.engine.week.CyclePlanInput
import dev.trening.engine.week.DatedRestriction
import dev.trening.engine.week.PlannedRecoveryPhase
import dev.trening.engine.week.buildCyclePlan
import dev.trening.engine.week.cyclePlanInputsJson
import dev.trening.engine.week.outputHash
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

// Baseline plan ciklusa (T078, PRD F3, F14.2, F18.1, F21.2; DB 3.5, 5.4, 5.7). Tri koraka: [CyclePlanRepository.load]
// čita stanje iz baze, [prepareBaseline] računa (čisto, poziva se van glavne niti), [CyclePlanRepository.write]
// upisuje sve u jednoj transakciji. Ovo je jedino mesto koje pravi baseline; kasnije promene su revizije (T059).

/** Sve što baseline traži iz baze, pročitano odjednom; engine ulaz bez rezultata testova i TM-a. */
data class CyclePlanSource(
    val cycleId: Long,
    /** `cycle.version` u trenutku čitanja (`plan_version.based_on_version`). */
    val cycleVersion: Int,
    val templateVersion: String,
    val batteryLocked: Boolean,
    /** Datum procene: dan zaključavanja baterije, pa ponovljeno generisanje daje isti heš. */
    val evaluationDate: LocalDate,
    val zone: ZoneId,
    val tests: TestResolutionInput,
    /** Zapis tekuće baterije po kodu (`training_max_revision.source_observation_id`). */
    val observationIds: Map<TestCode, Long>,
    /** Legacy ulaz bez `tests` (popunjava ih [prepareBaseline] iz `resolveTests`). */
    val cycle: CycleInput,
    val safety: SafetyConstraints?,
    val datedRestrictions: List<DatedRestriction>,
    val specialization: SpecializationInput?,
    val overrides: RuleOverrides,
    val equipment: List<EquipmentKind>,
) {
    val config: RuleConfig get() = overrides.applyTo(RuleConfigs.current)
}

/** Izračunat baseline spreman za upis. */
data class BaselineDraft(
    val source: CyclePlanSource,
    val plan: CyclePlan,
    val inputsJson: String,
    val inputsHash: String,
    val outputHash: String,
    val trainingMaxes: List<TrainingMaxProposal>,
)

/** Ishod računanja pre upisa. */
sealed interface BaselinePreparation {
    data class Ready(
        val draft: BaselineDraft,
    ) : BaselinePreparation

    /** Obavezne baze nedostaju ili ograničenja ne ostavljaju bezbednu dozu (F19, `resolveTests.missing`). */
    data class MissingTests(
        val codes: List<TestCode>,
    ) : BaselinePreparation
}

/** Ishod upisa baseline-a. */
sealed interface BaselineResult {
    /** Baseline postoji; [created] = `false` kad je isti ulaz već upisan (idempotentno). */
    data class Written(
        val planVersionId: Long,
        val created: Boolean,
    ) : BaselineResult

    /** Ciklus se promenio posle čitanja: računa se ponovo. */
    data object Stale : BaselineResult

    /** Baseline se ne može napraviti: ciklus ne postoji ili je završen, nema baterije, fale testovi. */
    data class NotReady(
        val reason: ReasonCode,
        val missing: List<TestCode> = emptyList(),
    ) : BaselineResult

    /** Ciklus već ima drugačiji baseline: baseline se nikad ne menja, promena ide kroz reviziju (T059). */
    data class Exists(
        val planVersionId: Long,
    ) : BaselineResult
}

/** Čisto računanje baseline-a: `resolveTests` (TM, T028), pa `buildCyclePlan` (svaka nedelja kroz `buildWeek`). */
fun prepareBaseline(source: CyclePlanSource): BaselinePreparation {
    val config = source.config
    val on = source.evaluationDate
    val resolution = resolveTests(source.tests, config, on)
    if (!resolution.canBuildPlan) return BaselinePreparation.MissingTests(resolution.missing)
    val proposals = resolution.trainingMaxes.sortedBy { it.baseCode }
    val tests =
        proposals.mapNotNull { proposal ->
            when {
                proposal.derivedFrom != null -> null
                source.tests.retestContinuation != null && proposal.reason == TmReason.CARRIED_OVER ->
                    TestInput(proposal.baseCode, proposal.trainingMax, proposal.bandLabel, carried = true)
                proposal.observed != null -> TestInput(proposal.baseCode, proposal.observed, proposal.bandLabel)
                else -> null
            }
        }
    val input =
        CyclePlanInput(
            cycle = source.cycle.copy(tests = tests),
            trainingMaxes = proposals.associate { it.baseCode to it.trainingMax },
            safety = source.safety,
            specialization = source.specialization,
            equipment = source.equipment,
            datedRestrictions = source.datedRestrictions,
        )
    val plan = buildCyclePlan(input, config, on)
    if (source.tests.retestContinuation != null &&
        plan.plan.days.none { it.weekKind == WeekKind.TRENING && it.dayType in TRAINING_DAY_TYPES }
    ) {
        return BaselinePreparation.MissingTests(emptyList())
    }
    return BaselinePreparation.Ready(
        BaselineDraft(
            source = source,
            plan = plan,
            inputsJson = cyclePlanInputsJson(input, config, on),
            inputsHash = plan.stamp.inputsHash,
            outputHash = plan.outputHash(),
            trainingMaxes = proposals,
        ),
    )
}

class CyclePlanRepository(
    private val db: TreningDatabase,
) {
    private val cycles = db.cycleDao()
    private val macrocycles = db.macrocycleDao()
    private val plans = db.planDao()
    private val tests = db.testDao()
    private val injury = db.injuryDao()
    private val profiles = db.profileDao()
    private val audit = db.auditDao()

    /**
     * Čita ulaz baseline-a ciklusa; `null` kad ciklus ili njegova početna baterija ne postoje. [zone] i [today]
     * daju dan testa i datum procene kad baterija još nije zaključana.
     */
    suspend fun load(
        cycleId: Long,
        zone: ZoneId,
        today: LocalDate,
    ): CyclePlanSource? =
        db.withTransaction {
            val cycle = cycles.cycle(cycleId) ?: return@withTransaction null
            val battery = cycle.initialBatteryId?.let { tests.battery(it) } ?: return@withTransaction null
            val profile = profiles.trainingProfile()?.toProfile()
            val overrides = profile?.ruleOverrides ?: RuleOverrides.NONE
            val lockedOn = battery.lockedAt?.atZone(zone)?.toLocalDate()
            val on = lockedOn ?: today
            val current = tests.observationsOf(battery.id)
            val sourceCycle = battery.cycleId.takeUnless { it == cycle.id }?.let { cycles.cycle(it) }
            val previousCycleAborted =
                cycle.previousCycleId?.let { cycles.cycle(it)?.status } == CycleStatus.ABORTED
            val previous =
                when {
                    sourceCycle != null ->
                        sourceCycle.initialBatteryId?.takeUnless { it == battery.id }?.let {
                            tests
                                .battery(
                                    it,
                                )
                        }
                    previousCycleAborted -> null
                    else -> tests.latestLockedBatteryBefore(battery.id)
                }?.let { locked ->
                    val day = locked.lockedAt?.atZone(zone)?.toLocalDate() ?: locked.endDate
                    tests.observationsOf(locked.id).map { it.toTestRecord(it.dayIn(zone, day)) }
                }.orEmpty()
            val elbow = injury.activeInjury(BodyRegion.ELBOW)?.takeIf { it.status == InjuryStatus.ACTIVE }
            val next = cycles.nextPlannedCycle(cycle.macrocycleId, cycle.sequenceNo)
            val schedule =
                cycle.scheduleSnapshotJson?.let(ScheduleJson::decode)
                    ?: checkNotNull(profile) { "Nema profila treninga" }.schedule
            val calendarAnchor =
                if (cycle.status == CycleStatus.BRIDGE && sourceCycle != null) {
                    maxOf(today, battery.endDate.plusDays(1)).minusWeeks(1)
                } else if (sourceCycle == null) {
                    battery.startDate
                } else {
                    maxOf(battery.startDate, battery.endDate.minusDays(6), (cycle.startDate ?: today).minusWeeks(1))
                }
            val calendar = cycleCalendar(cycle.goal, calendarAnchor.toString(), elbow != null, cycle.templateId)
            val planStart = LocalDate.parse(calendar[1].startDate)
            val continuation =
                sourceCycle?.let { previousCycle ->
                    RetestContinuation(
                        tests
                            .currentTrainingMaxes(planStart)
                            .filter { it.cycleId == previousCycle.id }
                            .associate { it.baseCode to ConfirmedTrainingMax(it.value, it.bandLabel) },
                    )
                }
            val restrictions = profiles.userRestrictionsOverlapping(planStart, LocalDate.parse(calendar.last().endDate))
            val (permanent, dated) = restrictions.partition { it.activeFrom <= planStart && it.activeTo == null }
            val safety = SafetyConstraints(restrictions = permanent.map { it.toRestriction() })
            val observationIds =
                current.filter { it.resultStatus == TestResultStatus.OBSERVED }.associate { it.testCode to it.id }
            val closedCycles = cycles.closedCycles()
            val targets = injury.activeSpecializationTargets().map { it.toEngine() }
            val equipmentItems = profiles.availableEquipment()
            val equipment =
                equipmentItems
                    .map { it.kind }
                    .distinct()
                    .sortedBy { it.code }
            CyclePlanSource(
                cycleId = cycle.id,
                cycleVersion = cycle.version,
                templateVersion = cycle.templateVersion,
                batteryLocked = lockedOn != null,
                evaluationDate = on,
                zone = zone,
                tests =
                    TestResolutionInput(
                        goal = cycle.goal,
                        nextGoal = next?.goal,
                        elbowMode = elbow != null,
                        elbowPhase = elbow?.currentLPhase,
                        dipsPhase = elbow?.currentPPhase,
                        previous = previous,
                        current = current.map { it.toTestRecord(it.dayIn(zone, battery.endDate)) },
                        forbiddenTests =
                            safety.forbiddenTestCodes().filterNot { sourceCycle != null && it in observationIds },
                        retestContinuation = continuation,
                    ),
                observationIds = observationIds,
                cycle =
                    CycleInput(
                        goal = cycle.goal,
                        template = cycle.templateId,
                        elbowMode = elbow != null,
                        startDate = calendarAnchor.toString(),
                        schedule = schedule,
                        tests = emptyList(),
                        settings =
                            profile?.let {
                                FixedItemSettings(it.rehabEnabled, it.rehabText, it.prehabEnabled, it.prehabText)
                            },
                        tolerated =
                            elbow?.let { profiles.currentToleratedReferences().map { it.toToleratedVolume() } },
                        startPhases = elbow?.let { ElbowPhases(it.currentLPhase ?: L0, it.currentPPhase ?: P0) },
                        nextGoal = next?.goal,
                        cycleOrdinal = closedCycles.count { it.status == CycleStatus.COMPLETED } + 1,
                    ),
                safety = safety.takeIf { permanent.isNotEmpty() },
                datedRestrictions = dated.map { DatedRestriction(it.toRestriction(), it.activeFrom, it.activeTo) },
                specialization =
                    targets.takeIf { it.isNotEmpty() }?.let {
                        val options = equipmentItems.toAccessoryEquipment()
                        val accessories = injury.currentAccessories(on).map { item -> item.toEngine() }
                        val previousCycle =
                            closedCycles.firstOrNull { closed ->
                                closed.macrocycleId < cycle.macrocycleId ||
                                    (closed.macrocycleId == cycle.macrocycleId && closed.sequenceNo < cycle.sequenceNo)
                            }
                        val exposures =
                            if (previousCycle != null &&
                                accessories.any { it.exercise == ExerciseCode.ODRUCENJE_BUCICAMA }
                            ) {
                                AccessoryRepository(db).lateralRaiseExposures(previousCycle, on)
                            } else {
                                emptyList()
                            }
                        SpecializationInput(
                            goal = cycle.goal,
                            targets = it,
                            equipment = equipment,
                            accessories = accessories,
                            elbowMode = elbow != null,
                            lateralRaise =
                                LateralRaiseWeekInput(
                                    availableLoadsG = options.loadsG,
                                    exposures = exposures,
                                    offerCalibration = true,
                                ),
                            supportHeightsCm = options.supportHeightsCm,
                        )
                    },
                overrides = overrides,
                equipment = equipment,
            )
        }

    /**
     * Upisuje baseline u jednoj transakciji (DB 5.4 bez koraka potvrde): TM revizije `confirmed`, `plan_version`
     * (`baseline`, revizija 1) sa nedeljama, danima, blokovima, stavkama i poreklom, `plan_version_training_max`,
     * planirane prelazne faze (spojene po DB 5.7), ciklus (važeća verzija, planirani kraj) i okvirni datumi
     * makrociklusa. Ponovljen poziv sa istim ulazom ne upisuje ništa. Sme da se pozove i unutar spoljne
     * transakcije (T082: zaključavanje + baseline + prelaz).
     */
    suspend fun write(
        draft: BaselineDraft,
        now: Instant,
        today: LocalDate,
    ): BaselineResult =
        db.withTransaction {
            val source = draft.source
            val key = TransitionKeys.baselinePlanVersion(source.cycleId, draft.inputsHash, draft.outputHash)
            audit.stateTransitionByKey(key)?.let { return@withTransaction BaselineResult.Written(it.entityId, false) }
            val cycle =
                cycles.cycle(source.cycleId)
                    ?: return@withTransaction BaselineResult.NotReady(ReasonCode.TRANSITION_NOT_ALLOWED)
            plans.baseline(cycle.id)?.let { existing ->
                return@withTransaction if (existing.inputsHash == draft.inputsHash &&
                    existing.outputHash == draft.outputHash
                ) {
                    BaselineResult.Written(existing.id, false)
                } else {
                    BaselineResult.Exists(existing.id)
                }
            }
            if (cycle.status in CLOSED) {
                return@withTransaction BaselineResult.NotReady(ReasonCode.TRANSITION_NOT_ALLOWED)
            }
            if (!source.batteryLocked) return@withTransaction BaselineResult.NotReady(ReasonCode.GUARD_BASELINE_MISSING)
            if (cycle.version != source.cycleVersion || load(cycle.id, source.zone, today) != source) {
                return@withTransaction BaselineResult.Stale
            }
            BaselineResult.Written(insert(cycle, draft, key, now, today), true)
        }

    private suspend fun insert(
        cycle: CycleEntity,
        draft: BaselineDraft,
        key: String,
        now: Instant,
        today: LocalDate,
    ): Long {
        val source = draft.source
        val generated = draft.plan.plan
        val from = LocalDate.parse(generated.days.first().date)
        val end = LocalDate.parse(generated.endDate)
        val configId = profiles.ensureRuleConfig(ruleConfigEntity(source.overrides, now))
        val logs = mutableListOf<AuditLogEntity>()
        val trainingMaxes = insertTrainingMaxes(cycle.id, draft, configId, from, now)
        val versionId =
            plans.insertPlanVersion(
                PlanVersionEntity(
                    cycleId = cycle.id,
                    revisionNo = 1,
                    kind = PlanVersionKind.BASELINE,
                    status = DecisionStatus.CONFIRMED,
                    effectiveFrom = from,
                    reasonCode = ReasonCode.INITIAL_PLAN,
                    source = ChangeSource.ENGINE,
                    engineVersion = generated.engineVersion,
                    templateVersion = source.templateVersion,
                    ruleConfigId = configId,
                    inputsJson = draft.inputsJson,
                    inputsHash = draft.inputsHash,
                    outputHash = draft.outputHash,
                    basedOnVersion = source.cycleVersion,
                    proposedAt = now,
                    decidedAt = now,
                    decidedBy = ChangeSource.ENGINE,
                ),
            )
        val phaseByWeek = mutableMapOf<Int, Long>()
        for (planned in draft.plan.recoveryPhases) {
            val ids = insertPhase(cycle, planned, versionId, configId, now)
            planned.weekIndexes.forEach { phaseByWeek[it] = ids.first() }
            logs +=
                ids.mapIndexed { index, id ->
                    val event = if (index == 0) "recovery_phase_scheduled" else "recovery_phase_merged"
                    log(AuditEntity.RECOVERY_PHASE, id, event, now, today, cycle.id)
                }
        }
        val roles: Map<String, TrainingDayRole> = draft.plan.dayRoles
        plans.insertGeneratedPlan(
            plan = generated,
            planVersionId = versionId,
            cycleId = cycle.id,
            roles = roles,
            modifications = draft.plan.modifications,
            trainingMaxRevisions = trainingMaxes,
            recoveryPhases = phaseByWeek,
        )
        plans.activateDaysOfVersion(versionId)
        for ((base, revisionId) in trainingMaxes.toSortedMap()) {
            plans.insertPlanVersionTrainingMax(PlanVersionTrainingMaxEntity(versionId, base, revisionId))
        }
        // DB 5.7: posle upisa nijedne dve važeće faze ciklusa se ne preklapaju.
        check(injury.overlappingRecoveryPhasePairs(cycle.id) == 0) { "Preklopljene prelazne faze ciklusa ${cycle.id}" }
        val start = LocalDate.parse(source.cycle.startDate)
        val applied = cycles.applyBaseline(cycle.id, cycle.version, versionId, start, end, ENGINE_VERSION)
        if (applied != 1) {
            throw IllegalStateException("Ciklus ${cycle.id} se promenio usred upisa baseline-a")
        }
        logs += shiftProvisional(cycle, ChronoUnit.DAYS.between(cycle.plannedEndDate, end), now, today)
        logs +=
            trainingMaxes.values.sorted().map {
                log(AuditEntity.TRAINING_MAX_REVISION, it, "training_max_initial", now, today, cycle.id)
            }

        val transition =
            audit.insertStateTransition(
                StateTransitionEntity(
                    idempotencyKey = key,
                    command = COMMAND,
                    status = CommandStatus.APPLIED,
                    entityType = AuditEntity.PLAN_VERSION,
                    entityId = versionId,
                    toState = DecisionStatus.CONFIRMED.code,
                    reasonCode = ReasonCode.INITIAL_PLAN,
                    source = ChangeSource.ENGINE,
                    resultJson = """{"status":"applied"}""",
                    occurredAt = now,
                ),
            )
        val primary =
            listOf(
                log(AuditEntity.PLAN_VERSION, versionId, "plan_version_baseline", now, today, cycle.id),
                log(AuditEntity.CYCLE, cycle.id, "cycle_baseline_applied", now, today, cycle.id, versionId),
            )
        audit.insertAuditLogs((primary + logs).map { it.copy(stateTransitionId = transition) })
        return versionId
    }

    /** TM revizije iz `resolveTests` kao `confirmed` (F19.2): početna vrednost za plan, nikad PR. */
    private suspend fun insertTrainingMaxes(
        cycleId: Long,
        draft: BaselineDraft,
        configId: Long,
        from: LocalDate,
        now: Instant,
    ): Map<TestCode, Long> =
        draft.trainingMaxes.associate { proposal ->
            val previous = tests.currentTrainingMax(proposal.baseCode, from)
            proposal.baseCode to
                tests.insertTrainingMaxRevision(
                    TrainingMaxRevisionEntity(
                        baseCode = proposal.baseCode,
                        value = proposal.trainingMax,
                        status = DecisionStatus.CONFIRMED,
                        reason = proposal.reason,
                        source = ChangeSource.ENGINE,
                        sourceObservationId =
                            draft.source.observationIds[proposal.baseCode].takeIf {
                                proposal.derivedFrom == null && proposal.reason != TmReason.CARRIED_OVER
                            },
                        derivedFromCode = proposal.derivedFrom,
                        factorBp = proposal.factorBp,
                        conservativeFactorBp = proposal.conservativeFactorBp,
                        bandLabel = proposal.bandLabel,
                        previousRevisionId = previous?.id,
                        cycleId = cycleId,
                        effectiveFrom = from,
                        engineVersion = draft.plan.plan.engineVersion,
                        ruleConfigId = configId,
                        openMarker = null,
                        proposedAt = now,
                        decidedAt = now,
                    ),
                )
        }

    /** Prezivela faza prva (`scheduled`), pa spojene (`merged`, `merged_into_id`); vraća id-jeve tim redom. */
    private suspend fun insertPhase(
        cycle: CycleEntity,
        planned: PlannedRecoveryPhase,
        versionId: Long,
        configId: Long,
        now: Instant,
    ): List<Long> {
        val survivor =
            injury.insertRecoveryPhase(
                phaseEntity(cycle, planned.phase, RecoveryStatus.SCHEDULED, versionId, configId, now).copy(
                    pausedTemplateWeek = planned.pausedTemplateWeek,
                    resumeTemplateWeek = planned.pausedTemplateWeek,
                    reasonsJson = reasonsJson(planned.sources),
                ),
            )
        val merged =
            planned.sources.filter { it.id != planned.phase.id }.map { source ->
                injury.insertRecoveryPhase(
                    phaseEntity(cycle, source, RecoveryStatus.MERGED, versionId, configId, now).copy(
                        mergedIntoId = survivor,
                        reasonsJson = reasonsJson(listOf(source)),
                    ),
                )
            }
        return listOf(survivor) + merged
    }

    private fun phaseEntity(
        cycle: CycleEntity,
        phase: RecoveryPhase,
        status: RecoveryStatus,
        versionId: Long,
        configId: Long,
        now: Instant,
    ) = RecoveryPhaseEntity(
        cycleId = cycle.id,
        type = phase.type,
        status = status,
        plannedStartDate = phase.start,
        plannedEndDate = phase.end,
        constraintsJson = EngineStorageJson.encodeToString(RecoveryLimits.serializer(), phase.limits),
        planVersionId = versionId,
        engineVersion = ENGINE_VERSION,
        ruleConfigId = configId,
        basedOnVersion = cycle.version,
        proposedAt = now,
        decidedAt = now,
        decidedBy = ChangeSource.ENGINE,
    )

    /**
     * Pomeraj planiranog kraja ciklusa pomera okvirne datume makrociklusa: planirani kraj i okvirne cikluse posle
     * ovog (PRD 3.1, F14.2). Retest ovog ciklusa ostaje test nedelja sledećeg.
     */
    private suspend fun shiftProvisional(
        cycle: CycleEntity,
        deltaDays: Long,
        now: Instant,
        today: LocalDate,
    ): List<AuditLogEntity> {
        if (deltaDays == 0L) return emptyList()
        val logs = mutableListOf<AuditLogEntity>()
        macrocycles.macrocycle(cycle.macrocycleId)?.let { macro ->
            val planned = macro.plannedEndDate ?: return@let
            check(macrocycles.shiftPlannedEnd(macro.id, macro.version, planned.plusDays(deltaDays)) == 1)
            logs += log(AuditEntity.MACROCYCLE, macro.id, "macrocycle_planned_end_shifted", now, today, cycle.id)
        }
        val later =
            cycles.cyclesOf(cycle.macrocycleId).filter {
                it.planMarker != null && it.sequenceNo > cycle.sequenceNo && it.status == CycleStatus.PROPOSED
            }
        for (next in later) {
            val moved =
                cycles.updatePlannedDates(
                    next.id,
                    next.version,
                    next.plannedStartDate.plusDays(deltaDays),
                    next.plannedEndDate.plusDays(deltaDays),
                )
            check(moved == 1) { "Okvirni ciklus ${next.id} se promenio usred upisa" }
            logs += log(AuditEntity.CYCLE, next.id, "cycle_planned_dates_shifted", now, today, cycle.id)
        }
        return logs
    }

    private fun log(
        entity: AuditEntity,
        id: Long,
        event: String,
        now: Instant,
        today: LocalDate,
        cycleId: Long,
        planVersionId: Long? = null,
    ) = AuditLogEntity(
        entityType = entity,
        entityId = id,
        event = event,
        reasonCode = ReasonCode.INITIAL_PLAN,
        source = ChangeSource.ENGINE,
        detailsJson =
            AuditDetails
                .of {
                    id("cycle_id", cycleId)
                    planVersionId?.let { id("plan_version_id", it) }
                }.json,
        engineVersion = ENGINE_VERSION,
        occurredAt = now,
        localDate = today,
    )

    private fun reasonsJson(sources: List<RecoveryPhase>): String =
        EngineStorageJson.encodeToString(
            ListSerializer(PhaseReason.serializer()),
            sources.map { PhaseReason(reasonOf(it).code, it.id) },
        )

    @Serializable
    private data class PhaseReason(
        val reason: String,
        val source: String,
    )

    private companion object {
        const val COMMAND = "PlanVersion.baseline"
        val CLOSED = setOf(CycleStatus.COMPLETED, CycleStatus.ABORTED, CycleStatus.DISCARDED)
        val L0 = dev.trening.engine.model.ElbowPhase.L0
        val P0 = dev.trening.engine.model.DipsPhase.P0

        fun reasonOf(phase: RecoveryPhase): ReasonCode =
            when (phase.type) {
                RecoveryPhaseType.PLANNED_DELOAD -> ReasonCode.PLANNED_DELOAD
                RecoveryPhaseType.TAPER -> ReasonCode.TAPER
                else -> ReasonCode.INJURY_DELOAD
            }

        fun TestObservationEntity.dayIn(
            zone: ZoneId,
            fallback: LocalDate,
        ): LocalDate = observedAt?.atZone(zone)?.toLocalDate() ?: fallback
    }
}
