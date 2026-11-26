package dev.trening.app.feature.trening

import android.database.sqlite.SQLiteConstraintException
import dev.trening.app.di.SessionContainer
import dev.trening.app.time.AppClock
import dev.trening.data.db.SetPerformance
import dev.trening.data.db.entity.RehabLogEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.data.tx.StaleStateException
import dev.trening.data.tx.TransitionCommand
import dev.trening.data.tx.TransitionKeys
import dev.trening.data.tx.VersionedState
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.RehabKind
import dev.trening.engine.model.SessionEndReason
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SkipReason
import dev.trening.engine.model.fromCode
import dev.trening.engine.session.DayStatusResult
import dev.trening.engine.session.autoDayStatus
import dev.trening.engine.session.resolveDayStatus
import dev.trening.engine.state.Event
import dev.trening.engine.state.Events
import dev.trening.engine.state.GuardContext
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import java.time.LocalDate

/** Ishod komande nad sesijom; ekran ga pretvara u poruku, a stanje uvek ponovo cita iz baze. */
internal enum class CommandResult {
    APPLIED,

    /** Guard stanja ili zatvorena sesija je odbila komandu (nista nije upisano). */
    NOT_ALLOWED,

    /** Preskakanje bez razloga (F5.2). */
    REASON_REQUIRED,

    /** Sesija se u medjuvremenu promenila. */
    STALE,
}

/** Upisana serija i da li je to bila poslednja potrebna serija dana (sesija je zatvorena kao `completed`). */
internal data class RecordOutcome(
    val log: SetLogEntity,
    val dayCompleted: Boolean,
)

/**
 * Citanje i upis ekrana Trening (T054). Svaki tap je idempotentan upis serije kroz `RecordSet` (DB 5.3);
 * prelazi stanja sesije idu kroz `TransitionRunner` (T051) sa idempotency kljucem (D102).
 */
internal class TreningRepository(
    private val session: SessionContainer,
    private val clock: AppClock,
    private val onDayClosed: suspend () -> Unit = {},
) {
    private val sessions get() = session.sessionDao
    private val plans get() = session.planDao

    /**
     * Dan za [date]: snapshot sesije ako postoji, inace sacuvan vazeci plan (prvi tap pravi snapshot).
     * `null` = za datum nema plana.
     */
    suspend fun load(date: LocalDate): DayModel? {
        val existing = sessions.sessionOn(date)
        val snapshot = existing?.let { sessions.snapshotOfSession(it.id) }
        val tree =
            snapshot ?: when {
                existing == null -> plans.currentPlanDayOn(date)?.let { plans.currentPlanDayTree(it.cycleId, date) }
                existing.status == SessionStatus.PLANNED -> plans.currentPlanDayTree(existing.cycleId, date)
                else -> plans.planDayTree(existing.planDayId)
            } ?: return null
        val logs = existing?.let { sessions.setLogsOfSession(it.id) }.orEmpty()
        val hasAccessories =
            tree.blocks.any { block ->
                block.items.any {
                    it.role == ItemRole.ACCESSORY &&
                        it.exerciseCode in setOf(ExerciseCode.ODRUCENJE_BUCICAMA.code, ExerciseCode.DECLINE_SKLEK.code)
                }
            }
        return if (hasAccessories) {
            TreningMapper.day(
                tree,
                existing,
                snapshot != null,
                logs,
                sessions.rehabLogsOn(date),
                session.accessoryRepository.equipment(),
                session.injuryDao
                    .currentAccessories(date)
                    .map { it.exerciseCode to it.variantCode }
                    .toSet(),
            )
        } else {
            TreningMapper.day(tree, existing, snapshot != null, logs, sessions.rehabLogsOn(date))
        }
    }

    /**
     * Upsert serije; prva cekirana serija pokrece sesiju (`RecordSet`). Kad su sve potrebne serije dana
     * cekirane, sesija se automatski zatvara kao `completed` (F5.2, T025).
     */
    suspend fun record(
        day: DayModel,
        itemId: Long,
        index: Int,
        performance: SetPerformance,
    ): RecordOutcome {
        val log = write(day, itemId, index, performance)
        return RecordOutcome(log, performance.done && completeWhenAllDone(day.date))
    }

    /** Preskace navedene serije jedne stavke sa razlogom; ne pokrece sesiju i ne menja status dana. */
    suspend fun skipSets(
        day: DayModel,
        itemId: Long,
        indexes: List<Int>,
        reason: SkipReason,
    ) {
        for (index in indexes) write(day, itemId, index, SetPerformance(done = false, skipReason = reason))
    }

    private suspend fun write(
        day: DayModel,
        itemId: Long,
        index: Int,
        performance: SetPerformance,
    ): SetLogEntity {
        val now = clock.now()
        val sessionId = day.sessionId
        return if (day.fromSnapshot && sessionId != null) {
            session.recordSet.record(sessionId, itemId, index, performance, now)
        } else {
            session.recordSet.recordFromPlan(day.cycleId, day.date, itemId, index, performance, now)
        }
    }

    private suspend fun completeWhenAllDone(date: LocalDate): Boolean {
        val model = load(date) ?: return false
        val sessionId = model.sessionId
        if (sessionId == null || model.status != SessionStatus.IN_PROGRESS) return false
        if (autoDayStatus(model.progress) != SessionStatus.COMPLETED) return false
        val key =
            TransitionKeys.automatic(
                Machine.SESSION,
                sessionId,
                State(SessionStatus.COMPLETED.code),
                date,
                version = model.sessionVersion,
            )
        return transition(
            sessionId,
            date,
            Events.Session.COMPLETE,
            key,
            ChangeSource.SYSTEM,
            null,
            expectedVersion = model.sessionVersion,
        ) == CommandResult.APPLIED
    }

    /** "Zavrsi trening": `completed` ili `partial` po cekiranim serijama (T025); dan bez urađenih serija se preskace. */
    suspend fun finish(
        day: DayModel,
        key: String,
    ): CommandResult {
        val sessionId = day.sessionId
        if (sessionId == null || day.closed) return CommandResult.NOT_ALLOWED
        val event =
            when ((resolveDayStatus(day.progress) as? DayStatusResult.Resolved)?.status) {
                SessionStatus.COMPLETED -> Events.Session.COMPLETE
                SessionStatus.PARTIAL -> Events.Session.FINISH_PARTIAL
                else -> return CommandResult.NOT_ALLOWED
            }
        return transition(sessionId, day.date, event, key, ChangeSource.USER, null)
    }

    /**
     * Rucno preskakanje celog dana (F5.2): obavezan razlog, moguce samo dok nijedna serija nije cekirana.
     * Dan bez reda dobija sesiju bez snapshot-a (DB 3.6: sesija nastaje kad korisnik prvi put nesto uradi).
     */
    suspend fun skipDay(
        day: DayModel,
        reason: SkipReason?,
        key: String,
    ): CommandResult {
        val resolved = resolveDayStatus(day.progress, skipRequested = true, skipReason = reason)
        if (resolved is DayStatusResult.Rejected) return CommandResult.REASON_REQUIRED
        val skipped = (resolved as? DayStatusResult.Resolved)?.status == SessionStatus.SKIPPED
        if (reason == null || !skipped || day.closed) return CommandResult.NOT_ALLOWED
        val sessionId = day.sessionId ?: createSession(day)
        return transition(sessionId, day.date, Events.Session.SKIP, key, ChangeSource.USER, reason)
    }

    private suspend fun createSession(day: DayModel): Long {
        val now = clock.now()
        val version = plans.planDay(day.planDayId)?.let { plans.planVersion(it.planVersionId) }
        val entity =
            SessionEntity(
                cycleId = day.cycleId,
                localDate = day.date,
                planDayId = day.planDayId,
                readinessStatus = ReadinessStatus.MISSING,
                engineVersion = version?.engineVersion,
                ruleConfigId = version?.ruleConfigId,
                createdAt = now,
                updatedAt = now,
            )
        return try {
            sessions.insertSession(entity)
        } catch (duplicate: SQLiteConstraintException) {
            sessions.sessionOn(day.date)?.id ?: throw duplicate
        }
    }

    private suspend fun transition(
        sessionId: Long,
        date: LocalDate,
        event: Event,
        key: String,
        source: ChangeSource,
        skipReason: SkipReason?,
        expectedVersion: Int? = null,
    ): CommandResult {
        val version = expectedVersion ?: sessions.session(sessionId)?.version ?: return CommandResult.NOT_ALLOWED
        val now = clock.now()
        return try {
            val stored =
                session.transitionRunner.run(
                    command =
                        TransitionCommand(
                            idempotencyKey = key,
                            name = "Session.${event.code}",
                            machine = Machine.SESSION,
                            entityId = sessionId,
                            expectedVersion = version,
                            event = event,
                            source = source,
                            occurredAt = now,
                            localDate = date,
                        ),
                    load = {
                        sessions.session(sessionId)?.let { VersionedState(State(it.status.code), it.version) }
                    },
                    update = { to, expected ->
                        val status = checkNotNull(fromCode<SessionStatus>(to.code))
                        val closing = status == SessionStatus.COMPLETED || status == SessionStatus.PARTIAL
                        sessions.transitionSession(
                            id = sessionId,
                            expectedVersion = expected,
                            status = status,
                            endedAt = if (closing) now else null,
                            endReason = if (closing) SessionEndReason.NORMAL else null,
                            skipReason = skipReason,
                            now = now,
                        )
                    },
                    guards = { GuardContext(skipReason = skipReason) },
                )
            if (stored.status == CommandStatus.APPLIED) {
                onDayClosed()
                CommandResult.APPLIED
            } else {
                CommandResult.NOT_ALLOWED
            }
        } catch (stale: StaleStateException) {
            CommandResult.STALE
        }
    }

    /** Rehab/prehab (F9): jedan red po `(datum, vrsta)`, doza je neobavezna i ne pretpostavlja se. */
    suspend fun logRehab(
        date: LocalDate,
        kind: RehabKind,
        done: Boolean,
        minutes: Int?,
        doseNote: String?,
    ) {
        sessions.upsertRehabLog(
            RehabLogEntity(
                localDate = date,
                kind = kind,
                done = done,
                minutes = minutes?.takeIf { it in REHAB_MINUTES },
                doseNote = doseNote?.trim()?.takeIf { it.isNotEmpty() }?.take(REHAB_NOTE_MAX),
                createdAt = clock.now(),
            ),
        )
    }

    companion object {
        /** DB 3.6 `rehab_log.minutes`: 1-180. */
        val REHAB_MINUTES = 1..180
        const val REHAB_NOTE_MAX = 500
    }
}
