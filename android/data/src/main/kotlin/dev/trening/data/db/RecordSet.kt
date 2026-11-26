package dev.trening.data.db

import androidx.room.withTransaction
import dev.trening.data.db.entity.AuditLogEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.data.db.entity.StateTransitionEntity
import dev.trening.data.db.mapper.PlanJson
import dev.trening.data.db.relation.PlanDayWithBlocks
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.PlanLayer
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SkipReason
import dev.trening.engine.model.fromCode
import dev.trening.engine.session.SessionBlock
import dev.trening.engine.session.SessionItem
import dev.trening.engine.session.itemSetCount
import dev.trening.engine.session.setTarget
import dev.trening.engine.state.Events
import dev.trening.engine.state.GuardContext
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import dev.trening.engine.state.TransitionResult
import dev.trening.engine.state.transition
import java.time.Instant
import java.time.LocalDate

/** Ostvarena doza. Podrazumevana vrednost `null` za reps/sekunde znači da je ostvaren cilj. */
data class SetPerformance(
    val actualReps: Int? = null,
    val actualDurationSec: Int? = null,
    val done: Boolean = true,
    val skipReason: SkipReason? = null,
    val rir: Int? = null,
    val isRirReference: Boolean = false,
    val techniqueOk: Boolean? = null,
    val loadG: Int? = null,
    val supportHeightCm: Int? = null,
    val bandLabel: String? = null,
)

/**
 * DB 5.3. Zajednički upis iz ekrana treninga i tajmera. Odbijen zahtev poništava celu transakciju. Prva
 * čekirana serija prebacuje sesiju u `in_progress`; preskočena serija (`done = false`) je ne pokreće, da dan
 * ostane otvoren za preskakanje (T054).
 */
class RecordSet(
    private val db: TreningDatabase,
) {
    private val sessions = db.sessionDao()
    private val plans = db.planDao()
    private val audit = db.auditDao()

    /** Upis kada pozivalac već prikazuje snapshot. Prihvata samo ID stavke iz snapshot-a te sesije. */
    suspend fun record(
        sessionId: Long,
        snapshotItemId: Long,
        setIndex: Int,
        performance: SetPerformance,
        now: Instant,
    ): SetLogEntity =
        db.withTransaction {
            val session = requireNotNull(sessions.session(sessionId)) { "Sesija ne postoji" }
            val snapshot = requireNotNull(sessions.snapshotOfSession(sessionId)) { "Sesija nema snapshot" }
            write(session, snapshot, snapshotItemId, setIndex, performance, now)
        }

    /**
     * Upis sa ekrana koji još prikazuje važeći plan (T054). ID stavke potiče iz prikazanog plana.
     * Pri ponovljenom tapu koristi se ista snapshot stavka preko `source_item_id`.
     */
    suspend fun recordFromPlan(
        cycleId: Long,
        date: LocalDate,
        planItemId: Long,
        setIndex: Int,
        performance: SetPerformance,
        now: Instant,
    ): SetLogEntity =
        db.withTransaction {
            val existing = sessions.sessionOn(date)
            require(existing == null || existing.cycleId == cycleId) { "Sesija pripada drugom ciklusu" }
            val existingSnapshot = existing?.let { sessions.snapshotOfSession(it.id) }
            val (session, snapshot) =
                if (existingSnapshot == null) {
                    createSnapshot(cycleId, date, existing, now)
                } else {
                    checkNotNull(existing) to existingSnapshot
                }
            val snapshotItem =
                snapshot.blocks
                    .asSequence()
                    .flatMap { it.items.asSequence() }
                    .singleOrNull { it.sourceItemId == planItemId }
            requireNotNull(snapshotItem) { "Stavka ne pripada planu iz kog je nastao snapshot" }
            write(session, snapshot, snapshotItem.id, setIndex, performance, now)
        }

    private suspend fun createSnapshot(
        cycleId: Long,
        date: LocalDate,
        existing: SessionEntity?,
        now: Instant,
    ): Pair<SessionEntity, PlanDayWithBlocks> {
        val source = requireNotNull(plans.currentPlanDayTree(cycleId, date)) { "Nema važećeg plana za datum" }
        val day = source.day
        require(existing == null || existing.status == SessionStatus.PLANNED) {
            "Samo planirana sesija može dobiti snapshot"
        }
        val version = checkNotNull(plans.planVersion(day.planVersionId))
        val current =
            existing ?: SessionEntity(
                cycleId = cycleId,
                localDate = date,
                planDayId = day.id,
                createdAt = now,
                updatedAt = now,
            )
        val missingReadiness =
            current.copy(
                planDayId = day.id,
                readinessStatus = ReadinessStatus.MISSING,
                engineVersion = version.engineVersion,
                ruleConfigId = version.ruleConfigId,
                updatedAt = now,
            )
        val sessionId =
            if (existing == null) {
                sessions.insertSession(missingReadiness)
            } else {
                check(sessions.updateSession(missingReadiness) == 1)
                existing.id
            }
        val snapshotId =
            plans.insertPlanDay(
                day.copy(
                    id = 0,
                    layer = PlanLayer.SESSION,
                    sessionId = sessionId,
                    sourcePlanDayId = day.id,
                    currentMarker = null,
                ),
            )
        for ((block, items) in source.blocks) {
            val blockId = plans.insertPlanBlock(block.copy(id = 0, planDayId = snapshotId, sourceBlockId = block.id))
            for (item in items) {
                plans.insertPlanItem(item.copy(id = 0, planBlockId = blockId, sourceItemId = item.id))
            }
        }
        return missingReadiness.copy(id = sessionId) to checkNotNull(sessions.snapshotOfSession(sessionId))
    }

    private suspend fun write(
        session: SessionEntity,
        snapshot: PlanDayWithBlocks,
        itemId: Long,
        setIndex: Int,
        performance: SetPerformance,
        now: Instant,
    ): SetLogEntity {
        val (block, items) =
            requireNotNull(snapshot.blocks.firstOrNull { b -> b.items.any { it.id == itemId } }) {
                "Stavka ne pripada snapshot-u sesije"
            }
        val row = items.first { it.id == itemId }
        val item =
            SessionItem(
                row.position,
                row.reps,
                row.repsSchemeJson?.let(PlanJson::decodeInts),
                row.durationSec,
                row.cancelledFromSet,
            )
        val sessionBlock = SessionBlock(block.position, block.kind, block.sets, PlanJson.decodeMeta(block.metaJson))
        require(setIndex in 0 until itemSetCount(sessionBlock, item, items.size)) { "Indeks serije je van opsega" }
        require(item.cancelledFromSet?.let { setIndex < it } != false) { "Serija je obuhvaćena bezbednosnim prekidom" }
        require(performance.done || performance.skipReason != null) { "Potreban je razlog preskakanja serije" }
        validateAccessory(row, performance)
        val target = setTarget(item, setIndex)
        if (session.status != SessionStatus.IN_PROGRESS) {
            if (performance.done) start(session, now) else requireOpen(session)
        }
        sessions.upsertSetLog(
            SetLogEntity(
                planItemId = itemId,
                sessionId = session.id,
                setIndex = setIndex,
                targetReps = target.reps,
                targetDurationSec = target.durationSec,
                actualReps = performance.actualReps,
                actualDurationSec = performance.actualDurationSec,
                done = performance.done,
                skipReason = performance.skipReason,
                rir = performance.rir,
                isRirReference = performance.isRirReference,
                techniqueOk = performance.techniqueOk,
                loadG = performance.loadG,
                supportHeightCm = performance.supportHeightCm,
                bandLabel = performance.bandLabel,
                loggedAt = now,
                updatedAt = now,
            ),
        )
        return checkNotNull(sessions.setLog(itemId, setIndex))
    }

    private suspend fun validateAccessory(
        item: PlanItemEntity,
        performance: SetPerformance,
    ) {
        if (!performance.done || item.role != ItemRole.ACCESSORY) return
        val equipment = db.profileDao()
        val allowed =
            when (item.exerciseCode) {
                ExerciseCode.ODRUCENJE_BUCICAMA.code ->
                    performance.loadG in equipment.availableDumbbellLoadsG() && performance.supportHeightCm == null
                ExerciseCode.DECLINE_SKLEK.code ->
                    performance.supportHeightCm != null && performance.loadG == null &&
                        equipment.availableEquipment().any {
                            it.kind == EquipmentKind.SUPPORT &&
                                it.heightCm == performance.supportHeightCm
                        }
                else -> return
            }
        require(allowed && performance.rir?.let { it in 0..10 } == true && performance.techniqueOk != null) {
            "Za dodatnu vežbu izaberi dostupnu opremu i upiši RIR i kontrolu pokreta"
        }
    }

    /** Preskočena serija ne počinje trening (F5.2: ceo dan se i dalje može preskočiti), ali zatvorenu sesiju odbija. */
    private fun requireOpen(session: SessionEntity) {
        val result = transition(Machine.SESSION, State(session.status.code), Events.Session.START, GuardContext())
        require(result is TransitionResult.Allowed) { (result as TransitionResult.Rejected).reason.code }
    }

    private suspend fun start(
        session: SessionEntity,
        now: Instant,
    ) {
        val from = session.status.code
        val result = transition(Machine.SESSION, State(from), Events.Session.START, GuardContext())
        require(result is TransitionResult.Allowed) { (result as TransitionResult.Rejected).reason.code }
        val to = result.to.code
        val status = checkNotNull(fromCode<SessionStatus>(to))
        val started = session.copy(status = status, startedAt = now, updatedAt = now, version = session.version + 1)
        check(sessions.updateSession(started) == 1)
        val transitionId =
            audit.insertStateTransition(
                StateTransitionEntity(
                    idempotencyKey = "start:session:${session.id}",
                    command = "StartSession",
                    status = CommandStatus.APPLIED,
                    entityType = AuditEntity.SESSION,
                    entityId = session.id,
                    fromState = from,
                    toState = to,
                    source = ChangeSource.USER,
                    occurredAt = now,
                ),
            )
        audit.insertAuditLog(
            AuditLogEntity(
                stateTransitionId = transitionId,
                entityType = AuditEntity.SESSION,
                entityId = session.id,
                event = "session_started",
                fromState = from,
                toState = to,
                source = ChangeSource.USER,
                engineVersion = session.engineVersion,
                occurredAt = now,
                localDate = session.localDate,
            ),
        )
    }
}
