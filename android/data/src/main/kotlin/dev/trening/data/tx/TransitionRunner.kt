package dev.trening.data.tx

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.AuditLogEntity
import dev.trening.data.db.entity.StateTransitionEntity
import dev.trening.data.db.mapper.AuditDetails
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.fromCode
import dev.trening.engine.state.Effect
import dev.trening.engine.state.Event
import dev.trening.engine.state.GuardContext
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import dev.trening.engine.state.TransitionResult
import dev.trening.engine.state.transition
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.LocalDate

data class TransitionCommand(
    val idempotencyKey: String,
    val name: String,
    val machine: Machine,
    val entityId: Long,
    val expectedVersion: Int,
    val event: Event,
    val source: ChangeSource,
    val occurredAt: Instant,
    val localDate: LocalDate,
    val stamp: EngineStamp? = null,
)

data class VersionedState(
    val state: State,
    val version: Int,
)

data class AuditedChange(
    val entity: AuditEntity,
    val id: Long,
    val event: String,
    val from: State? = null,
    val to: State? = null,
    val reason: ReasonCode? = null,
    val details: AuditDetails = AuditDetails.EMPTY,
)

class StaleStateException(
    val storedResult: StateTransitionEntity,
) : IllegalStateException("Stanje se promenilo")

/** Jedan guard, upis i audit u Room transakciji. Svi adapteri koriste istu bazu. */
class TransitionRunner(
    private val db: TreningDatabase,
) {
    private val audit = db.auditDao()

    /**
     * [update] radi uslovni upis po ID-ju i verziji i vraća broj pogođenih redova.
     * [effects] izvršava posledice engine-a i opisuje dodatne promenjene entitete za audit.
     */
    suspend fun run(
        command: TransitionCommand,
        load: suspend () -> VersionedState?,
        update: suspend (to: State, expectedVersion: Int) -> Int,
        guards: suspend () -> GuardContext = { GuardContext() },
        effects: suspend (List<Effect>) -> List<AuditedChange> = { emptyList() },
    ): StateTransitionEntity {
        val result =
            db.withTransaction {
                audit.stateTransitionByKey(command.idempotencyKey)?.let { return@withTransaction it }
                val current = load()
                if (current == null || current.version != command.expectedVersion) {
                    return@withTransaction persist(command, CommandStatus.REJECTED_STALE, current?.state)
                }

                when (val transition = transition(command.machine, current.state, command.event, guards())) {
                    is TransitionResult.Rejected ->
                        persist(command, CommandStatus.REJECTED_GUARD, current.state, reason = transition.reason)
                    is TransitionResult.Allowed -> {
                        val changed = update(transition.to, current.version)
                        check(changed in 0..1) { "Prelaz očekuje upis najviše jednog agregata" }
                        if (changed == 0) {
                            persist(command, CommandStatus.REJECTED_STALE, current.state)
                        } else {
                            val related = effects(transition.effects)
                            val applied = persist(command, CommandStatus.APPLIED, current.state, transition.to)
                            writeAudit(command, applied, related)
                            applied
                        }
                    }
                }
            }

        // Odbijanje mora da bude potvrđeno u bazi pre nego što se javi pozivaocu.
        if (result.status == CommandStatus.REJECTED_STALE) throw StaleStateException(result)
        return result
    }

    private suspend fun persist(
        cmd: TransitionCommand,
        status: CommandStatus,
        from: State?,
        to: State? = null,
        reason: ReasonCode? = null,
    ): StateTransitionEntity {
        val entity = requireNotNull(fromCode<AuditEntity>(cmd.machine.code))
        val row =
            StateTransitionEntity(
                idempotencyKey = cmd.idempotencyKey,
                command = cmd.name,
                status = status,
                entityType = entity,
                entityId = cmd.entityId,
                fromState = from?.code,
                toState = to?.code,
                reasonCode = reason,
                source = cmd.source,
                resultJson = resultJson(status, reason, cmd.stamp).toString(),
                occurredAt = cmd.occurredAt,
            )
        return checkNotNull(audit.stateTransition(audit.insertStateTransition(row)))
    }

    private suspend fun writeAudit(
        cmd: TransitionCommand,
        stored: StateTransitionEntity,
        related: List<AuditedChange>,
    ) {
        val primaryKey = stored.entityType to stored.entityId
        val keys = related.map { it.entity to it.id }
        require(keys.size == keys.toSet().size && primaryKey !in keys) { "Audit zahteva jedan red po entitetu" }

        val primary =
            AuditLogEntity(
                stateTransitionId = stored.id,
                entityType = stored.entityType,
                entityId = stored.entityId,
                event = "${stored.entityType.code}_${cmd.event.code}",
                fromState = stored.fromState,
                toState = stored.toState,
                source = cmd.source,
                engineVersion = cmd.stamp?.engineVersion,
                occurredAt = stored.occurredAt,
                localDate = cmd.localDate,
            )
        audit.insertAuditLogs(
            listOf(primary) +
                related.map { change ->
                    primary.copy(
                        entityType = change.entity,
                        entityId = change.id,
                        event = change.event,
                        fromState = change.from?.code,
                        toState = change.to?.code,
                        reasonCode = change.reason,
                        detailsJson = change.details.json,
                    )
                },
        )
    }

    private fun resultJson(
        status: CommandStatus,
        reason: ReasonCode?,
        stamp: EngineStamp?,
    ): JsonObject =
        buildJsonObject {
            put("status", status.code)
            reason?.let { put("reason", it.code) }
            stamp?.let { put("stamp", EngineJson.encodeToJsonElement(EngineStamp.serializer(), it)) }
        }
}
