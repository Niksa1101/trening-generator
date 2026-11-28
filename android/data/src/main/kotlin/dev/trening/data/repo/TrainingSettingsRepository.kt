package dev.trening.data.repo

import android.database.sqlite.SQLiteException
import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.EquipmentItemEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.entity.TrainingProfileEntity
import dev.trening.data.db.mapper.ScheduleJson
import dev.trening.data.db.mapper.toEffectiveConfig
import dev.trening.data.db.mapper.toEntity
import dev.trening.data.db.mapper.toGeneratedDay
import dev.trening.data.db.mapper.toGeneratedWeek
import dev.trening.data.db.mapper.toJsonString
import dev.trening.data.db.mapper.toProfile
import dev.trening.data.db.mapper.toRestriction
import dev.trening.data.db.mapper.toRuleOverrides
import dev.trening.data.db.mapper.toToleratedVolume
import dev.trening.data.revision.ProposeResult
import dev.trening.data.revision.RevisionDecision
import dev.trening.data.revision.RevisionDiffs
import dev.trening.data.revision.RevisionDraft
import dev.trening.data.revision.RevisionInputs
import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.injury.Restriction
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DEFAULT_FIXED_ITEMS
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.FixedItemSettings
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ToleratedSource
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.fromCode
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.schedule.validateSchedule
import dev.trening.engine.settings.SettingsRevision
import dev.trening.engine.settings.SettingsRevisionInput
import dev.trening.engine.settings.SettingsRules
import dev.trening.engine.settings.reviseForSettings
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.LocalDate

/**
 * Podešavanja treninga (T081, PRD F11, F13.3, F9, F7.4): čitanje, pregled posledica i upis.
 *
 * Posledice po plan računa `:engine` `settings/reviseForSettings` nad sačuvanim važećim danima od
 * `effective_from` (DB 5.4). Provera pregleda, upis izmene i potvrda revizije (T059) su jedna transakcija.
 * Raspored i prioriteti važe za
 * sledeći ciklus, pragovi za sledeće procene: oni ne prave reviziju.
 */
class TrainingSettingsRepository(
    private val db: TreningDatabase,
    private val revisions: PlanRevisionRepository = PlanRevisionRepository(db),
) {
    private val profiles get() = db.profileDao()
    private val plans get() = db.planDao()

    suspend fun load(today: LocalDate): TrainingSettings? =
        db.withTransaction {
            val entity = profiles.trainingProfile() ?: return@withTransaction null
            TrainingSettings(
                profile = entity.toProfile(),
                profileVersion = entity.version,
                equipment = profiles.availableEquipment(),
                restrictions = profiles.activeUserRestrictions(today),
                tolerated = currentTolerated(),
                elbowMode = elbowMode(),
                activeCycleEnd = db.cycleDao().activeCycle()?.plannedEndDate,
            )
        }

    suspend fun preview(
        change: SettingsChange,
        today: LocalDate,
    ): SettingsPreview = db.withTransaction { prepare(change, today).first }

    private suspend fun prepare(
        change: SettingsChange,
        today: LocalDate,
    ): Pair<SettingsPreview, PendingRevision?> {
        val before = currentRules(today)
        val equipment = if (change is SettingsChange.Oprema) profiles.availableEquipment() else emptyList()
        val removed = removedEquipment(change, equipment)
        val cycle = db.cycleDao().activeCycle()
        val pending = revisionOf(change, before, today, removed)
        val consequence =
            when (change) {
                is SettingsChange.Raspored, is SettingsChange.Prioriteti ->
                    SettingsConsequence.NextCycle(
                        cycle?.plannedEndDate,
                    )
                is SettingsChange.Pragovi -> SettingsConsequence.FutureEvaluations
                else -> pending?.toConsequence() ?: SettingsConsequence.NoPlan
            }
        return SettingsPreview(
            change,
            before,
            consequence,
            removed,
            profiles.trainingProfile()?.version,
            equipment,
            cycle?.version,
            pending?.revision?.stamp?.inputsHash,
        ) to pending
    }

    /**
     * Ponovo računa posledice iz [preview], čuva izmenu i potvrđuje reviziju (`source = user`) u istoj transakciji.
     */
    suspend fun apply(
        preview: SettingsPreview,
        explanation: String?,
        now: Instant,
        today: LocalDate,
    ): SettingsApplyResult =
        try {
            db.withTransaction { applyInTransaction(preview, explanation, now, today) }
        } catch (rollback: Rollback) {
            rollback.result
        } catch (_: SQLiteException) {
            SettingsApplyResult.Stale
        }

    private suspend fun applyInTransaction(
        preview: SettingsPreview,
        explanation: String?,
        now: Instant,
        today: LocalDate,
    ): SettingsApplyResult {
        val change = preview.change
        val profile = profiles.trainingProfile() ?: return SettingsApplyResult.Invalid("no_profile")
        val (current, pending) = prepare(change, today)
        if (current != preview) return SettingsApplyResult.Stale
        save(change, profile, now, today)
        if (pending == null || !pending.revision.changed) return SettingsApplyResult.Saved
        val draft = pending.draft(reasonOf(change), explanation)
        return when (val result = revisions.propose(draft, now, today)) {
            is ProposeResult.Proposed -> {
                val version = plans.planVersion(result.planVersionId) ?: throw Rollback(SettingsApplyResult.Stale)
                val confirmed =
                    try {
                        revisions.confirm(version.id, version.version, now, today)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: IllegalStateException) {
                        throw Rollback(SettingsApplyResult.Stale)
                    }
                if (confirmed !is RevisionDecision.Applied) throw Rollback(SettingsApplyResult.Stale)
                SettingsApplyResult.Revised(version.id, result.effectiveFrom)
            }
            else -> throw Rollback(SettingsApplyResult.Stale)
        }
    }

    private class Rollback(
        val result: SettingsApplyResult,
    ) : RuntimeException()

    // region upis

    private suspend fun save(
        change: SettingsChange,
        profile: TrainingProfileEntity,
        now: Instant,
        today: LocalDate,
    ) {
        when (change) {
            is SettingsChange.Raspored -> {
                try {
                    validateSchedule(change.schedule, elbowMode())
                } catch (invalid: EngineException) {
                    throw Rollback(SettingsApplyResult.Invalid(invalid.code))
                }
                updateProfile(profile, now) { copy(scheduleJson = ScheduleJson.encode(change.schedule)) }
            }
            is SettingsChange.Prioriteti -> {
                val p = change.priorities
                val values = listOf(p.maxPct, p.izdrzljivostPct, p.izgledPct)
                if (values.any { it !in 0..PERCENT } || values.sum() != PERCENT) {
                    throw Rollback(SettingsApplyResult.Invalid("invalid_priorities"))
                }
                updateProfile(profile, now) {
                    copy(
                        priorityMaxPct = p.maxPct,
                        priorityIzdrzljivostPct = p.izdrzljivostPct,
                        priorityIzgledPct = p.izgledPct,
                    )
                }
            }
            is SettingsChange.Pragovi -> {
                // Proverava opseg ponovo (isti kod kao pri čitanju): van opsega baca `invalid_override`.
                val json = change.overrides.toJsonString()
                try {
                    json.toRuleOverrides()
                } catch (invalid: EngineException) {
                    throw Rollback(SettingsApplyResult.Invalid(invalid.code))
                }
                updateProfile(profile, now) { copy(ruleOverridesJson = json) }
            }
            is SettingsChange.RehabPrehab -> {
                val s = change.settings
                val rehab = s.rehabText.trim()
                val prehab = s.prehabText.trim()
                if (rehab.length !in 1..TEXT_MAX || prehab.length !in 1..TEXT_MAX) {
                    throw Rollback(SettingsApplyResult.Invalid("invalid_text"))
                }
                updateProfile(profile, now) {
                    copy(
                        rehabEnabled = s.rehabEnabled,
                        rehabText = rehab,
                        prehabEnabled = s.prehabEnabled,
                        prehabText = prehab,
                    )
                }
            }
            is SettingsChange.Stanje -> {
                saveRestrictions(change.restrictions, now, today)
                updateProfile(profile, now) {
                    copy(
                        medicalTrainingRestriction = change.medicalRestriction,
                        hashimoto = change.hashimoto,
                        thyroidStatus = change.thyroidStatus.takeIf { change.hashimoto },
                    )
                }
            }
            is SettingsChange.Oprema -> saveEquipment(change.items, now)
            is SettingsChange.Tolerisano -> saveTolerated(change, now, today)
        }
    }

    /** Optimistic concurrency (DB 1.9): nepromenjen sadržaj se ne upisuje, promenjen profil vraća `Stale`. */
    private suspend fun updateProfile(
        profile: TrainingProfileEntity,
        now: Instant,
        edit: TrainingProfileEntity.() -> TrainingProfileEntity,
    ) {
        val next = profile.edit()
        if (next == profile) return
        if (profiles.bumpTrainingProfileVersion(profile.version, now) != 1) throw Rollback(SettingsApplyResult.Stale)
        check(profiles.updateTrainingProfile(next.copy(updatedAt = now, version = profile.version + 1)) == 1)
    }

    /** Ograničenja iz povrede ostaju; korisnička se dodaju od danas ili završavaju juče (istorija ostaje). */
    private suspend fun saveRestrictions(
        wanted: List<Restriction>,
        now: Instant,
        today: LocalDate,
    ) {
        val managed = profiles.activeUserRestrictions(today).filter { it.injuryStateId == null }
        val current = managed.map { it to runCatching { it.toRestriction() }.getOrNull() }
        for ((row, restriction) in current) {
            if (restriction != null && restriction in wanted) continue
            if (profiles.deleteUserRestrictionFrom(row.id, today) == 0) {
                check(profiles.endUserRestriction(row.id, today.minusDays(1)) == 1)
            }
        }
        val kept = current.mapNotNull { it.second }
        for (restriction in wanted.distinct()) {
            if (restriction in kept) continue
            profiles.insertUserRestriction(restriction.toEntity(activeFrom = today, createdAt = now))
        }
    }

    /** Uklonjen komad se izbacuje iz upotrebe (red ostaje zbog istorije), nov se dodaje. */
    private suspend fun saveEquipment(
        items: List<EquipmentSpec>,
        now: Instant,
    ) {
        val existing = profiles.availableEquipment().toMutableList()
        for (spec in items) {
            val match = existing.firstOrNull { it.sameItem(spec) }
            if (match == null) {
                profiles.insertEquipmentItem(
                    EquipmentItemEntity(
                        kind = spec.kind,
                        label = spec.label,
                        loadG = spec.loadG,
                        quantity = spec.quantity,
                        heightCm = spec.heightCm,
                        resistanceRank = spec.resistanceRank,
                        addedAt = now,
                    ),
                )
            } else {
                existing.remove(match)
                val updated = match.copy(quantity = spec.quantity, resistanceRank = spec.resistanceRank)
                if (updated != match) check(profiles.updateEquipmentItem(updated) == 1)
            }
        }
        for (gone in existing) check(profiles.retireEquipmentItem(gone.id, now) == 1)
    }

    private fun EquipmentItemEntity.sameItem(spec: EquipmentSpec): Boolean =
        kind == spec.kind && label == spec.label && loadG == spec.loadG && heightCm == spec.heightCm

    private suspend fun saveTolerated(
        change: SettingsChange.Tolerisano,
        now: Instant,
        today: LocalDate,
    ) {
        val injuryId = db.injuryDao().activeInjury(BodyRegion.ELBOW)?.id
        val wanted = change.volumes.filter { it.exercise in change.managed }.associateBy { it.exercise }
        for (exercise in change.managed.sortedBy { it.code }) {
            val current = profiles.currentToleratedReference(exercise.code, STD)?.toToleratedVolume()
            val next = wanted[exercise]
            when {
                next == current -> Unit
                next == null -> profiles.supersedeToleratedReference(exercise.code, STD, now)
                else ->
                    profiles.replaceToleratedReference(
                        next.toEntity(ToleratedSource.USER, today, now, injuryStateId = injuryId),
                    )
            }
        }
    }

    // endregion

    // region posledice

    /** Podešavanja koja sačuvan plan već poštuje. */
    private suspend fun currentRules(today: LocalDate): SettingsRules {
        val profile = profiles.trainingProfile()?.toProfile()
        return SettingsRules(
            restrictions = activeRestrictions(today),
            tolerated = currentTolerated(),
            fixedItems =
                profile?.let {
                    FixedItemSettings(it.rehabEnabled, it.rehabText, it.prehabEnabled, it.prehabText)
                } ?: DEFAULT_FIXED_ITEMS,
        )
    }

    private fun SettingsRules.with(
        change: SettingsChange,
        removed: List<EquipmentKind>,
        injuryRestrictions: List<Restriction>,
    ): SettingsRules =
        when (change) {
            is SettingsChange.Stanje -> copy(restrictions = (injuryRestrictions + change.restrictions).distinct())
            is SettingsChange.Tolerisano ->
                copy(tolerated = tolerated.filter { it.exercise !in change.managed } + change.volumes)
            is SettingsChange.RehabPrehab -> copy(fixedItems = change.settings)
            is SettingsChange.Oprema -> copy(removedEquipment = removed)
            else -> this
        }

    /** Vrste opreme koje posle izmene više nema (ni jedan dostupan komad). */
    private fun removedEquipment(
        change: SettingsChange,
        equipment: List<EquipmentItemEntity>,
    ): List<EquipmentKind> {
        if (change !is SettingsChange.Oprema) return emptyList()
        val before = equipment.map { it.kind }.toSet()
        val after = change.items.map { it.kind }.toSet()
        return (before - after).sortedBy { it.ordinal }
    }

    private class PendingRevision(
        val cycle: CycleEntity,
        val from: LocalDate,
        val input: SettingsRevisionInput,
        val revision: SettingsRevision,
        val before: List<GeneratedDay>,
        val weeks: List<PlanWeekEntity>,
        val roles: Map<String, TrainingDayRole>,
        val trainingMaxes: Map<TestCode, Long>,
        val templateVersion: String,
        val ruleConfigId: Long,
    ) {
        fun toConsequence(): SettingsConsequence {
            if (!revision.changed) return SettingsConsequence.NoPlanChange
            val diff =
                RevisionDiffs.compute(
                    from = from,
                    before = before,
                    after = revision.days,
                    endBefore = cycle.plannedEndDate,
                    endAfter = cycle.plannedEndDate,
                )
            val removed =
                revision.modifications.count {
                    it.action == AdjustmentAction.REMOVE_ITEM || it.action == AdjustmentAction.REMOVE_BLOCK
                }
            return SettingsConsequence.Revision(from, revision.changedDates, diff, removed)
        }

        fun draft(
            reason: ReasonCode,
            explanation: String?,
        ): RevisionDraft =
            RevisionDraft(
                cycleId = cycle.id,
                plan =
                    GeneratedPlan(
                        engineVersion = ENGINE_VERSION,
                        inputsHash = revision.stamp.inputsHash,
                        days = revision.days,
                        endDate = cycle.plannedEndDate.toString(),
                        trainingWeeks = cycle.developmentWeeks,
                        weeks = weeks.map { it.toGeneratedWeek() },
                    ),
                basedOnVersion = cycle.version,
                reason = reason,
                source = ChangeSource.USER,
                inputs =
                    RevisionInputs(
                        inputsJson = EngineJson.encodeToString(SettingsRevisionInput.serializer(), input),
                        inputsHash = revision.stamp.inputsHash,
                        templateVersion = templateVersion,
                        ruleConfigId = ruleConfigId,
                    ),
                explanation = explanation,
                dayRoles = roles + revision.roleOverrides,
                modifications = revision.modifications,
                trainingMaxes = trainingMaxes,
                recoveryPhaseByWeek =
                    weeks.mapNotNull { week -> week.recoveryPhaseId?.let { week.weekIndex to it } }.toMap(),
            )
    }

    /** Posledica izmene po sačuvan plan; `null` kad plana nema ili nema dana koji smeju da se menjaju. */
    private suspend fun revisionOf(
        change: SettingsChange,
        before: SettingsRules,
        today: LocalDate,
        removed: List<EquipmentKind>,
    ): PendingRevision? {
        if (change is SettingsChange.Raspored || change is SettingsChange.Prioriteti ||
            change is SettingsChange.Pragovi
        ) {
            return null
        }
        val cycle = db.cycleDao().activeCycle() ?: return null
        if (cycle.status !in REVISABLE) return null
        val current = cycle.currentPlanVersionId?.let { plans.planVersion(it) } ?: return null
        val from = revisions.effectiveFrom(cycle.id, today) ?: return null
        val weeks = plans.currentPlanWeeks(cycle.id)
        val kinds = weeks.associate { it.weekIndex to it.weekKind }
        val trees = plans.currentPlanDayTreesFrom(cycle.id, from)
        if (trees.isEmpty()) return null
        val days = trees.map { it.toGeneratedDay(kinds[it.day.weekIndex] ?: WeekKind.TRENING) }
        val injuryRestrictions =
            profiles
                .activeUserRestrictions(today)
                .filter { it.injuryStateId != null }
                .mapNotNull { runCatching { it.toRestriction() }.getOrNull() }
        val after = before.with(change, removed, injuryRestrictions)
        val input = SettingsRevisionInput(from, days, elbowMode(), before, after)
        val trainingMaxes =
            trees
                .flatMap { tree -> tree.blocks.flatMap { it.items } }
                .mapNotNull { item -> item.baseCode?.let { base -> item.trainingMaxRevisionId?.let { base to it } } }
                .distinctBy { it.first }
                .toMap()
        return PendingRevision(
            cycle = cycle,
            from = from,
            input = input,
            revision = reviseForSettings(input, effectiveConfig(current.ruleConfigId), today),
            before = days,
            weeks = weeks.filter { week -> days.any { it.weekIndex == week.weekIndex } },
            roles = trees.associate { it.day.date.toString() to it.day.dayRole },
            trainingMaxes = trainingMaxes,
            templateVersion = current.templateVersion,
            ruleConfigId = current.ruleConfigId,
        )
    }

    private fun reasonOf(change: SettingsChange): ReasonCode =
        when (change) {
            is SettingsChange.Oprema -> ReasonCode.EQUIPMENT_CHANGE
            is SettingsChange.Tolerisano -> ReasonCode.INJURY_TOLERATED_REFERENCE
            else -> ReasonCode.USER_CHOICE
        }

    // endregion

    private suspend fun activeRestrictions(today: LocalDate): List<Restriction> =
        profiles.activeUserRestrictions(today).mapNotNull { runCatching { it.toRestriction() }.getOrNull() }

    private suspend fun currentTolerated() =
        profiles
            .currentToleratedReferences()
            .filter { it.variantCode == STD && fromCode<ExerciseCode>(it.exerciseCode) != null }
            .map { it.toToleratedVolume() }

    private suspend fun elbowMode(): Boolean =
        db.injuryDao().activeInjury(BodyRegion.ELBOW)?.status == InjuryStatus.ACTIVE

    private suspend fun effectiveConfig(id: Long): RuleConfig =
        profiles.ruleConfig(id)?.let { runCatching { it.toEffectiveConfig() }.getOrNull() } ?: RuleConfigs.current

    private companion object {
        const val STD = "std"
        const val PERCENT = 100
        const val TEXT_MAX = 200
        val REVISABLE =
            setOf(CycleStatus.TRAINING, CycleStatus.DELOAD, CycleStatus.TAPER, CycleStatus.BRIDGE, CycleStatus.PAUSED)
    }
}
