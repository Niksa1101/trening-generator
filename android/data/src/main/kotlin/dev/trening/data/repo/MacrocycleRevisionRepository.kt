package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.data.db.mapper.AuditDetails
import dev.trening.data.tx.AuditedChange
import dev.trening.data.tx.TransitionCommand
import dev.trening.data.tx.TransitionRunner
import dev.trening.data.tx.VersionedState
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.state.Events
import dev.trening.engine.state.GuardContext
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import java.time.Instant
import java.time.LocalDate

/** Potvrda revizije i svih promena okvirnog kalendara je jedna Room transakcija. */
class MacrocycleRevisionRepository(
    private val db: TreningDatabase,
) {
    private val dao = db.macrocycleDao()
    private val runner = TransitionRunner(db)

    suspend fun confirm(
        draft: MacrocycleRevisionEntity,
        key: String,
        today: LocalDate,
        now: Instant,
        apply: suspend (revisionId: Long) -> List<AuditedChange> = { emptyList() },
    ): Long? =
        try {
            db.withTransaction {
                db.auditDao().stateTransitionByKey(key)?.let { prior ->
                    return@withTransaction prior.entityId.takeIf { prior.status == CommandStatus.APPLIED }
                }
                val macrocycle = dao.macrocycle(draft.macrocycleId) ?: return@withTransaction null
                if (macrocycle.version != draft.basedOnVersion) return@withTransaction null
                val history = obsoleteOpen(macrocycle.id, now)
                val id =
                    dao.insertMacrocycleRevision(
                        draft.copy(
                            id = 0,
                            revisionNo = dao.nextRevisionNo(macrocycle.id),
                            status = DecisionStatus.PROPOSED,
                            openMarker = 1,
                            proposedAt = now,
                            decidedAt = null,
                            version = 1,
                        ),
                    )
                val result =
                    runner.run(
                        command =
                            TransitionCommand(
                                key,
                                "MacrocycleRevision.confirm",
                                Machine.MACROCYCLE_REVISION,
                                id,
                                1,
                                Events.Proposal.CONFIRM,
                                draft.source,
                                now,
                                today,
                            ),
                        load = {
                            dao
                                .macrocycleRevision(
                                    id,
                                )?.let { VersionedState(State(it.status.code), it.version) }
                        },
                        guards = { GuardContext(basedOnCurrent = true) },
                        update = {
                            _,
                            expected,
                            ->
                            dao.decideRevision(id, expected, DecisionStatus.CONFIRMED, null, now)
                        },
                        effects = {
                            if (dao.setCurrentRevision(macrocycle.id, macrocycle.version, id, draft.plannedEndDate) !=
                                1
                            ) {
                                throw RevisionRejected()
                            }
                            history +
                                AuditedChange(
                                    AuditEntity.MACROCYCLE,
                                    macrocycle.id,
                                    "macrocycle_revision_applied",
                                    details = AuditDetails.of { id("macrocycle_revision_id", id) },
                                ) + apply(id)
                        },
                    )
                if (result.status != CommandStatus.APPLIED) throw RevisionRejected()
                id
            }
        } catch (_: RevisionRejected) {
            null
        }

    private suspend fun obsoleteOpen(
        macrocycleId: Long,
        now: Instant,
    ): List<AuditedChange> {
        val open = dao.openRevision(macrocycleId) ?: return emptyList()
        if (dao.decideRevision(open.id, open.version, DecisionStatus.OBSOLETE, null, now) != 1) throw RevisionRejected()
        return listOf(
            AuditedChange(
                AuditEntity.MACROCYCLE_REVISION,
                open.id,
                "macrocycle_revision_superseded",
                from = State(DecisionStatus.PROPOSED.code),
                to = State(DecisionStatus.OBSOLETE.code),
            ),
        )
    }

    private class RevisionRejected : RuntimeException()
}
