package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.mapper.AuditDetails
import dev.trening.data.db.mapper.decodePlannedCycles
import dev.trening.data.db.mapper.toPlannedCyclesJson
import dev.trening.data.db.mapper.toProfile
import dev.trening.data.db.mapper.toRestriction
import dev.trening.data.repo.CycleContinuationRepository.Rejected
import dev.trening.data.tx.AuditedChange
import dev.trening.data.tx.StaleStateException
import dev.trening.engine.canonical.Canonical
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.EngineStorageJson
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.trainingmax.RequiredTest
import dev.trening.engine.trainingmax.TestResolutionInput
import dev.trening.engine.trainingmax.forbiddenTestCodes
import dev.trening.engine.trainingmax.resolveTests
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class AbortContinuationPreview(
    val start: LocalDate,
    val earliestStart: LocalDate,
    val reusedBatteryId: Long?,
)

/** Sledeći korak posle prekida bira korisnik. Opcije važe samo za prikazanu verziju makrociklusa. */
class AbortContinuationRepository(
    private val db: TreningDatabase,
) {
    private val cycles = db.cycleDao()
    private val macros = db.macrocycleDao()
    private val tests = db.testDao()
    private val continuation = CycleContinuationRepository(db)

    suspend fun preview(
        evaluation: CycleEvaluation,
        proposedStart: LocalDate?,
        today: LocalDate,
        zone: ZoneId,
    ): AbortContinuationPreview? = db.withTransaction { prepare(evaluation, proposedStart, today, zone)?.preview }

    @Suppress("LongParameterList")
    suspend fun startNext(
        evaluation: CycleEvaluation,
        shown: AbortContinuationPreview,
        now: Instant,
        today: LocalDate,
        zone: ZoneId,
        generate: suspend (Long) -> BaselineResult,
    ): Boolean =
        commit {
            val closing = evaluation.cycle
            val key = "continue_after_abort:cycle:${closing.id}:v${closing.version}:${shown.start}"
            if (db.auditDao().stateTransitionByKey(key)?.status == CommandStatus.APPLIED) return@commit true
            val fresh = prepare(evaluation, shown.start, today, zone) ?: return@commit false
            if (fresh.preview.start < fresh.preview.earliestStart ||
                fresh.preview.reusedBatteryId != shown.reusedBatteryId
            ) {
                return@commit false
            }
            val next = moveProvisionalCycles(evaluation, fresh, key, now, today)
            val reused = fresh.reused
            if (reused == null) {
                val batteryId = createBattery(next, shown.start, fresh.required, now)
                continuation.activateForTesting(next, batteryId, shown.start, now, today)
            } else {
                continuation.activateWithLockedBattery(next, reused, shown.start, now, today, generate = generate)
            }
            true
        }

    suspend fun finishMacrocycle(
        evaluation: CycleEvaluation,
        now: Instant,
        today: LocalDate,
    ): Boolean =
        commit {
            val closing = evaluation.cycle
            val macro = macros.macrocycle(closing.macrocycleId) ?: return@commit false
            if (macro.status == MacrocycleStatus.COMPLETED) return@commit true
            val planned = verifiedCycles(evaluation) ?: return@commit false
            val tail = planned.firstOrNull { it.sequenceNo > closing.sequenceNo }
            if (tail != null) {
                val discarded = CycleLifecycleRepository(db).discardProvisional(tail.id, tail.version, now, today)
                if (discarded !is CycleActionResult.Applied) return@commit false
            }
            continuation.beginMacrocycleReview(macro.id, now, today)
            val review = macros.macrocycle(macro.id) ?: throw Rejected()
            if (!continuation.completeMacrocycle(review.id, review.version, now, today)) throw Rejected()
            true
        }

    private suspend fun prepare(
        evaluation: CycleEvaluation,
        proposedStart: LocalDate?,
        today: LocalDate,
        zone: ZoneId,
    ): Preparation? {
        if (evaluation.macrocycle.status != MacrocycleStatus.ACTIVE) return null
        val planned = verifiedCycles(evaluation) ?: return null
        val closing = evaluation.cycle
        val future = planned.filter { it.sequenceNo > closing.sequenceNo }
        val next = future.firstOrNull() ?: return null
        val lastScheduledTest =
            planned
                .filter { it.sequenceNo <= closing.sequenceNo }
                .flatMap { tests.batteriesOfCycle(it.id) }
                .filter { it.status != TestBatteryStatus.CANCELLED }
                .maxOfOrNull { it.endDate }
        val earliest = maxOf(today, (closing.endDate ?: today).plusDays(1), lastScheduledTest?.plusDays(1) ?: today)
        val start = proposedStart ?: earliest
        val profile = db.profileDao().trainingProfile()?.toProfile() ?: return null
        val injury = db.injuryDao().activeInjury(BodyRegion.ELBOW)?.takeIf { it.status == InjuryStatus.ACTIVE }
        val restrictions = db.profileDao().activeUserRestrictions(start).map { it.toRestriction() }
        val required =
            resolveTests(
                TestResolutionInput(
                    goal = next.goal,
                    elbowMode = injury != null,
                    elbowPhase = injury?.currentLPhase,
                    dipsPhase = injury?.currentPPhase,
                    forbiddenTests = SafetyConstraints(restrictions = restrictions).forbiddenTestCodes(),
                ),
                profile.ruleOverrides.applyTo(RuleConfigs.current),
                start,
            ).tests
        val reused = reusableBattery(db, closing, required, start, zone).takeIf { start >= earliest }
        return Preparation(AbortContinuationPreview(start, earliest, reused?.id), future, required, reused)
    }

    private suspend fun verifiedCycles(evaluation: CycleEvaluation): List<CycleEntity>? {
        val shown = evaluation.cycle
        val closing = cycles.cycle(shown.id) ?: return null
        val macro = macros.macrocycle(closing.macrocycleId) ?: return null
        if (closing.status != CycleStatus.ABORTED || closing.version != shown.version ||
            macro.status !in setOf(MacrocycleStatus.ACTIVE, MacrocycleStatus.REVIEW) ||
            macro.version != evaluation.macrocycle.version || cycles.activeCycle() != null
        ) {
            return null
        }
        val planned = cycles.plannedCyclesOf(macro.id)
        val future = planned.filter { it.sequenceNo > closing.sequenceNo }
        if (planned.none { it.id == closing.id } ||
            planned.any { it.sequenceNo < closing.sequenceNo && it.status !in CLOSED } ||
            future.any { it.status != CycleStatus.PROPOSED } ||
            future.firstOrNull() != evaluation.plannedNext
        ) {
            return null
        }
        return planned
    }

    @Suppress("LongMethod")
    private suspend fun moveProvisionalCycles(
        evaluation: CycleEvaluation,
        prepared: Preparation,
        key: String,
        now: Instant,
        today: LocalDate,
    ): CycleEntity {
        val first = prepared.future.first()
        val anchor = prepared.preview.start.minusWeeks(if (prepared.reused == null) 0 else 1)
        val shift = ChronoUnit.DAYS.between(first.plannedStartDate, anchor)
        val revision = macros.currentRevision(evaluation.macrocycle.id) ?: throw Rejected()
        val futureByOrdinal = prepared.future.associateBy { it.sequenceNo }
        val original = decodePlannedCycles(revision.plannedCyclesJson)
        if (!original.map { it.ordinal }.containsAll(futureByOrdinal.keys)) throw Rejected()
        val moved =
            original.map { item ->
                val cycle = futureByOrdinal[item.ordinal]
                cycle?.let {
                    item.copy(
                        startDate = it.plannedStartDate.plusDays(shift),
                        endDate = it.plannedEndDate.plusDays(shift),
                        provisional = it.id != first.id,
                    )
                } ?: item
            }
        val inputs =
            buildJsonObject {
                put("prior_revision_id", revision.id)
                put("aborted_cycle_id", evaluation.cycle.id)
                put("start_date", prepared.preview.start.toString())
                prepared.reused?.let { put("reused_battery_id", it.id) }
            }
        val draft =
            revision.copy(
                plannedEndDate = moved.last().endDate,
                plannedCyclesJson = moved.toPlannedCyclesJson(),
                explanation = "Posle prekida pomereni su preostali ciklusi na izabrani datum početka.",
                basedOnVersion = evaluation.macrocycle.version,
                reasonCode = ReasonCode.USER_CHOICE,
                source = ChangeSource.USER,
                inputsJson = Canonical.canonicalJson(inputs),
                inputsHash = Canonical.inputsHash(inputs),
            )
        MacrocycleRevisionRepository(db).confirm(draft, key, today, now) { revisionId ->
            prepared.future.map { row ->
                val dates = moved.single { it.ordinal == row.sequenceNo }
                val changed =
                    cycles.reviseProvisionalCycle(
                        row.id,
                        row.version,
                        revisionId,
                        row.goal,
                        row.templateId,
                        row.templateVersion,
                        row.developmentWeeks,
                        dates.startDate,
                        dates.endDate,
                    )
                if (changed != 1) throw Rejected()
                if (row.id == first.id && row.previousCycleId != evaluation.cycle.id &&
                    cycles.setPreviousCycle(row.id, row.version + 1, evaluation.cycle.id) != 1
                ) {
                    throw Rejected()
                }
                AuditedChange(
                    AuditEntity.CYCLE,
                    row.id,
                    "cycle_rescheduled_after_abort",
                    details = AuditDetails.of { id("aborted_cycle_id", evaluation.cycle.id) },
                )
            }
        } ?: throw Rejected()
        return cycles.cycle(first.id) ?: throw Rejected()
    }

    private suspend fun createBattery(
        cycle: CycleEntity,
        start: LocalDate,
        required: List<RequiredTest>,
        now: Instant,
    ): Long =
        tests.insertTestBattery(
            TestBatteryEntity(
                cycleId = cycle.id,
                kind = TestBatteryKind.INITIAL,
                startDate = start,
                endDate = start.plusDays(6),
                requiredCodesJson =
                    EngineStorageJson.encodeToString(
                        ListSerializer(TestCode.serializer()),
                        required.map { it.testCode },
                    ),
                createdAt = now,
            ),
        )

    private suspend fun commit(block: suspend () -> Boolean): Boolean =
        try {
            db.withTransaction { block() }
        } catch (_: Rejected) {
            false
        } catch (_: StaleStateException) {
            false
        }

    private data class Preparation(
        val preview: AbortContinuationPreview,
        val future: List<CycleEntity>,
        val required: List<RequiredTest>,
        val reused: TestBatteryEntity?,
    )

    private companion object {
        val CLOSED = setOf(CycleStatus.COMPLETED, CycleStatus.ABORTED, CycleStatus.DISCARDED)
    }
}
