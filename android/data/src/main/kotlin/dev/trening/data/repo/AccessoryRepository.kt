package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.AuditLogEntity
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.EquipmentItemEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.data.db.mapper.AccessoryEntityContext
import dev.trening.data.db.mapper.toEffectiveConfig
import dev.trening.data.db.mapper.toEngine
import dev.trening.data.db.mapper.toEntity
import dev.trening.data.db.mapper.toRestriction
import dev.trening.data.db.mapper.toToleratedVolume
import dev.trening.data.revision.ProposeResult
import dev.trening.data.revision.RevisionCause
import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SessionEndReason
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SpecPriority
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.fromCode
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.specialization.AccessoryExposure
import dev.trening.engine.specialization.AccessoryProgressionInput
import dev.trening.engine.specialization.SpecializationTarget
import dev.trening.engine.specialization.evaluateAccessoryProgression
import java.time.Instant
import java.time.LocalDate

enum class SpecializationSave { SAVED, PROPOSED, BUSY }

data class AccessoryEquipment(
    val loadsG: List<Int> = emptyList(),
    val supportHeightsCm: List<Int> = emptyList(),
)

class AccessoryRepository(
    private val db: TreningDatabase,
) {
    private val injury = db.injuryDao()
    private val profiles = db.profileDao()
    private val plans = db.planDao()
    private val sessions = db.sessionDao()
    private val revisions = PlanRevisionRepository(db)

    fun targets() = injury.observeActiveSpecializationTargets()

    suspend fun equipment(): AccessoryEquipment = profiles.availableEquipment().toAccessoryEquipment()

    internal suspend fun lateralRaiseExposures(
        previousCycle: CycleEntity,
        on: LocalDate,
    ): List<AccessoryExposure> =
        readExposures(
            previousCycle.id,
            on,
            requireNextDayPain = true,
            from = previousCycle.startDate ?: previousCycle.plannedStartDate,
        ).filterKeys { it.exercise == ExerciseCode.ODRUCENJE_BUCICAMA }
            .values
            .flatten()
            .map { it.exposure }

    suspend fun setTarget(
        muscle: MuscleGroup,
        priority: SpecPriority?,
        today: LocalDate,
        now: Instant,
    ): SpecializationSave =
        db.withTransaction {
            val previous = injury.activeSpecializationTargets().firstOrNull { it.muscleGroup == muscle }
            if (previous?.priority == priority) return@withTransaction SpecializationSave.SAVED
            val cycle = db.cycleDao().activeCycle()
            if (cycle != null && plans.openProposal(cycle.id) != null) return@withTransaction SpecializationSave.BUSY

            val revision = availablePlan(today)
            val restrictions = currentSafety(today)
            if (restrictions.hardStop) return@withTransaction SpecializationSave.BUSY
            if (previous != null) {
                check(injury.deactivateSpecializationTarget(previous.id, now) == 1)
                auditTarget(previous.id, "specialization_target_deactivated", today, now)
            }
            if (priority != null) {
                val id =
                    injury.insertSpecializationTarget(
                        SpecializationTarget(muscle, priority).toEntity(ChangeSource.USER, now),
                    )
                auditTarget(id, "specialization_target_activated", today, now)
            }
            if (revision == null) return@withTransaction SpecializationSave.SAVED
            val target = priority?.let { SpecializationTarget(muscle, it) }
            val equipment = profiles.availableEquipment()
            val proposed =
                revision.retarget(
                    muscle = muscle,
                    target = target,
                    equipment = equipment.map { it.kind }.distinct(),
                    accessoryEquipment = equipment.toAccessoryEquipment(),
                    prescriptions = injury.currentAccessories(today).map { it.toEngine() },
                    safety = restrictions,
                )
            val saved = revisions.propose(proposed, now, today)
            check(saved is ProposeResult.Proposed)
            SpecializationSave.PROPOSED
        }

    private suspend fun auditTarget(
        id: Long,
        event: String,
        today: LocalDate,
        now: Instant,
    ) {
        db.auditDao().insertAuditLog(
            AuditLogEntity(
                entityType = AuditEntity.SPECIALIZATION_TARGET,
                entityId = id,
                event = event,
                source = ChangeSource.USER,
                engineVersion = ENGINE_VERSION,
                occurredAt = now,
                localDate = today,
            ),
        )
    }

    /** Provera se ponavlja posle završetka sesije i unosa reakcije. Već otvoren predlog zadržava prvenstvo. */
    suspend fun proposeProgress(
        today: LocalDate,
        now: Instant,
    ): ProposeResult.Proposed? =
        db.withTransaction {
            val cycle = db.cycleDao().activeCycle() ?: return@withTransaction null
            if (cycle.status != CycleStatus.TRAINING ||
                plans.openProposal(cycle.id) != null
            ) {
                return@withTransaction null
            }
            val safety = currentSafety(today)
            if (safety.hardStop) return@withTransaction null
            val revision = availablePlan(today) ?: return@withTransaction null
            val available = equipment()
            val candidates = readExposures(cycle.id, today, requireNextDayPain = safety.elbowPhase != null)
            for ((key, samples) in candidates.entries.sortedByDescending {
                it.value.maxOf { sample ->
                    sample.exposure.date
                }
            }) {
                proposeOne(key, samples, revision, available, safety, today, now)?.let { return@withTransaction it }
            }
            null
        }

    @Suppress("LongParameterList")
    private suspend fun proposeOne(
        key: AccessoryKey,
        samples: List<AccessorySample>,
        revision: AccessoryPlanRevision,
        equipment: AccessoryEquipment,
        safety: SafetyConstraints,
        today: LocalDate,
        now: Instant,
    ): ProposeResult.Proposed? {
        val exercise = key.exercise
        val variant = key.variant
        if (injury.openAccessoryProposal(exercise.code, variant) != null) return null
        val history = injury.accessoryHistory(exercise.code, variant)
        val current = injury.currentAccessory(exercise.code, variant, today)
        val unused = samples.filter { current == null || it.exposure.date >= current.effectiveFrom }
        val latest = unused.maxByOrNull { it.exposure.date } ?: return null
        if (!latest.exposure.goodTechnique || latest.exposure.toleratedNextDay != true) return null
        if (history.any { it.sourceSessionId == latest.sessionId && it.status != DecisionStatus.OBSOLETE }) return null
        val range = revision.range(exercise)
        val allowed = revision.setsAllowed(key, safety)
        if (allowed < range.setsMin) return null
        val prepared =
            evaluateAccessoryProgression(
                AccessoryProgressionInput(
                    exercise = exercise,
                    current = current?.toEngine(),
                    exposures = unused.map { it.exposure },
                    availableLoadsG = equipment.loadsG,
                    availableSupportHeightsCm = equipment.supportHeightsCm,
                    setsAllowed = allowed,
                ),
                revision.config,
            )
        val engineReason = prepared.reason ?: return null
        if (!prepared.requiresConfirmation) return null
        if (engineReason == ReasonCode.ACCESSORY_REPS_UP &&
            latest.exposure.repsBySet.all { it >= (current?.repMax ?: range.repsMax) }
        ) {
            return null
        }
        val next = prepared.next.copy(variantCode = variant)
        val reason = if (current == null) ReasonCode.ACCESSORY_ADDED else engineReason
        val draft = revision.progress(key, next, reason, safety) ?: return null
        val id =
            injury.insertAccessoryProgress(
                next.toEntity(
                    AccessoryEntityContext(
                        repMin = range.repsMin,
                        targetRirMin = range.rirMin,
                        targetRirMax = range.rirMax,
                        exposuresPerWeek = range.exposuresPerWeek,
                        reasonCode = reason,
                        source = ChangeSource.ENGINE,
                        effectiveFrom = revision.from,
                        engineVersion = ENGINE_VERSION,
                        ruleConfigId = revision.ruleConfigId,
                        proposedAt = now,
                        sourceSessionId = latest.sessionId,
                        previousRevisionId = current?.id,
                        restSec = range.restSecMax,
                    ),
                ),
            )
        val explained =
            draft.copy(
                causes = listOf(RevisionCause.Accessory(id)),
                explanation = describeAccessoryDose(next.loadG, next.supportHeightCm, next.sets, next.targetReps),
            )
        val result = revisions.propose(explained, now, today)
        check(result is ProposeResult.Proposed)
        return result
    }

    private fun describeAccessoryDose(
        loadG: Int?,
        heightCm: Int?,
        sets: Int?,
        reps: Int?,
    ): String {
        val dose = "$sets × $reps"
        val kg = loadG?.let { (it / 1000.0).toString().removeSuffix(".0").replace('.', ',') }
        return when {
            kg != null -> "Odručenje bučicama $dose sa $kg kg po bučici."
            heightCm != null -> "Decline sklek $dose na osloncu od $heightCm cm."
            else -> dose
        }
    }

    private suspend fun availablePlan(today: LocalDate): AccessoryPlanRevision? {
        val cycle = db.cycleDao().activeCycle() ?: return null
        val version = cycle.currentPlanVersionId?.let { plans.planVersion(it) } ?: return null
        val from = revisions.effectiveFrom(cycle.id, today) ?: return null
        val weeks = plans.currentPlanWeeks(cycle.id)
        val firstWeek = weeks.firstOrNull { from in it.startDate..it.endDate } ?: return null
        val trees = plans.currentPlanDayTreesFrom(cycle.id, firstWeek.startDate)
        val config =
            profiles.ruleConfig(version.ruleConfigId)?.let { runCatching { it.toEffectiveConfig() }.getOrNull() }
                ?: RuleConfigs.current
        if (trees.isEmpty()) return null
        val trainingMaxes = plans.trainingMaxRefs(version.id, trees, from)
        return AccessoryPlanRevision(cycle, version, from, today, weeks, trees, config, trainingMaxes)
    }

    private suspend fun currentSafety(today: LocalDate): SafetyConstraints {
        val elbow = injury.activeInjury(BodyRegion.ELBOW)?.takeIf { it.status == InjuryStatus.ACTIVE }
        return SafetyConstraints(
            elbowPhase = elbow?.currentLPhase,
            dipsPhase = elbow?.currentPPhase,
            restrictions = profiles.activeUserRestrictions(today).map { it.toRestriction() },
            hardStop = injury.unresolvedSafetyEventCount() != 0,
            tolerated =
                if (elbow ==
                    null
                ) {
                    emptyList()
                } else {
                    profiles.currentToleratedReferences().map { it.toToleratedVolume() }
                },
        )
    }

    private suspend fun readExposures(
        cycleId: Long,
        today: LocalDate,
        requireNextDayPain: Boolean,
        from: LocalDate = today.minusDays(HISTORY_DAYS),
    ): Map<AccessoryKey, List<AccessorySample>> =
        sessions
            .sessionsFrom(cycleId, from)
            .filter {
                it.localDate < today && it.status in listOf(SessionStatus.COMPLETED, SessionStatus.PARTIAL) &&
                    it.sessionRpe != null && it.endReason != SessionEndReason.SAFETY_STOP
            }.flatMap { session -> exposuresOf(session, requireNextDayPain) }
            .groupBy({ it.first }, { it.second })

    private suspend fun exposuresOf(
        session: SessionEntity,
        requireNextDayPain: Boolean,
    ): List<Pair<AccessoryKey, AccessorySample>> {
        val tree = sessions.snapshotOfSession(session.id) ?: return emptyList()
        val week = plans.currentPlanWeek(session.cycleId, tree.day.weekIndex)
        if (week?.weekKind != WeekKind.TRENING) return emptyList()
        val logs = sessions.setLogsOfSession(session.id).groupBy { it.planItemId }
        val pain = injury.painLogsForDate(session.localDate)
        val tolerated =
            when {
                pain.any { it.score > 2 || (it.functionLoss != null && it.functionLoss != FunctionLoss.NONE) } -> false
                requireNextDayPain &&
                    pain.none {
                        it.moment == PainMoment.SUTRADAN && it.region == BodyRegion.ELBOW
                    }
                -> null
                else -> true
            }
        return tree.blocks.flatMap { block ->
            block.items.mapNotNull { item ->
                val exercise = fromCode<ExerciseCode>(item.exerciseCode) ?: return@mapNotNull null
                if (item.role != ItemRole.ACCESSORY || exercise !in ACCESSORY_EXERCISES) return@mapNotNull null
                val sets = logs[item.id].orEmpty().sortedBy { it.setIndex }
                if (sets.size != block.block.sets || sets.any { !it.done || it.rir == null }) return@mapNotNull null
                val load = sets.singleValue { it.loadG ?: item.loadG }
                val height = sets.singleValue { it.supportHeightCm ?: item.supportHeightCm }
                if ((exercise == ExerciseCode.ODRUCENJE_BUCICAMA && load == null) ||
                    (exercise == ExerciseCode.DECLINE_SKLEK && height == null)
                ) {
                    return@mapNotNull null
                }
                val variant = item.variantCode ?: "std"
                AccessoryKey(exercise, variant) to
                    AccessorySample(
                        session.id,
                        AccessoryExposure(
                            date = session.localDate,
                            repsBySet = sets.mapNotNull { it.actualReps ?: it.targetReps },
                            rirBySet = sets.mapNotNull { it.rir },
                            goodTechnique = sets.all { it.techniqueOk == true },
                            toleratedNextDay = tolerated,
                            loadG = load,
                            supportHeightCm = height,
                            variantCode = variant,
                            tempo = item.tempo,
                            band = item.bandLabel,
                            unilateral = item.unilateral == true,
                        ),
                    )
            }
        }
    }

    private fun <T> List<SetLogEntity>.singleValue(read: (SetLogEntity) -> T): T? = map(read).distinct().singleOrNull()

    private companion object {
        const val HISTORY_DAYS = 28L
    }
}

internal data class AccessoryKey(
    val exercise: ExerciseCode,
    val variant: String,
)

private data class AccessorySample(
    val sessionId: Long,
    val exposure: AccessoryExposure,
)

internal val ACCESSORY_EXERCISES = setOf(ExerciseCode.ODRUCENJE_BUCICAMA, ExerciseCode.DECLINE_SKLEK)

internal fun List<EquipmentItemEntity>.toAccessoryEquipment(): AccessoryEquipment =
    AccessoryEquipment(
        loadsG = filter { it.kind == EquipmentKind.DUMBBELL }.mapNotNull { it.loadG }.distinct().sorted(),
        supportHeightsCm = filter { it.kind == EquipmentKind.SUPPORT }.mapNotNull { it.heightCm }.distinct().sorted(),
    )
