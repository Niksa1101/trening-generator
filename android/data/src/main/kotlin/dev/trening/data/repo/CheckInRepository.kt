package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.AuditLogEntity
import dev.trening.data.db.entity.PainLogEntity
import dev.trening.data.db.entity.PlanAdjustmentEntity
import dev.trening.data.db.entity.ReadinessLogEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.StateTransitionEntity
import dev.trening.data.db.mapper.AdjustmentTarget
import dev.trening.data.db.mapper.PlanJson
import dev.trening.data.db.mapper.afterDose
import dev.trening.data.db.mapper.beforeDose
import dev.trening.data.db.mapper.ruleConfigEntity
import dev.trening.data.db.mapper.toAdjustment
import dev.trening.data.db.mapper.toProfile
import dev.trening.data.db.relation.PlanDayWithBlocks
import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.DataSource
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.EngineStorageJson
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.fromCode
import dev.trening.engine.readiness.CheckIn
import dev.trening.engine.readiness.PhaseTimeline
import dev.trening.engine.readiness.ReadinessInput
import dev.trening.engine.readiness.RegionPain
import dev.trening.engine.readiness.evaluateReadiness
import dev.trening.engine.readiness.reduceDayByUser
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.rules.RuleOverrides
import dev.trening.engine.state.Event
import dev.trening.engine.state.Events
import dev.trening.engine.state.GuardContext
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import dev.trening.engine.state.TransitionResult
import dev.trening.engine.state.transition
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate

/**
 * Dnevni check-in i session snapshot (T071, PRD F16.1-F16.2, DB 5.2). Sve operacije su jedna Room transakcija:
 * čitanje stanja, `evaluateReadiness` (čist račun, bez sata i mreže), upis `readiness_log`, `pain_log` (`pre_treninga`),
 * sesije, snapshot-a i `plan_adjustment` redova. Datum i vreme dolaze od pozivaoca (`AppClock`).
 *
 * - Ponovljen zahtev sa istim [CheckInRepository.submit] ključem vraća sačuvan ishod bez novog upisa (D102).
 * - Ispravka pre početka zamenjuje snapshot; kad je sesija počela (ili zatvorena) ništa se ne menja ([CheckInOutcome.Locked]).
 * - Dan odmora i dan testa dobijaju samo `readiness_log` i bol: snapshot se pravi za trening dane (D205).
 */
class CheckInRepository(
    private val db: TreningDatabase,
) {
    private val sessions get() = db.sessionDao()
    private val plans get() = db.planDao()
    private val injuries get() = db.injuryDao()
    private val audit get() = db.auditDao()

    /** Šta ekran pita i prikazuje za [date] (samo čitanje). */
    suspend fun setup(date: LocalDate): CheckInSetup =
        db.withTransaction {
            val context = dayContext(date)
            val active = db.todayDao().activeInjuries()
            CheckInSetup(
                date = date,
                dayType = context.planDay?.day?.dayType,
                pain = painSpecs(context.planDay?.day?.dayType, active.map { it.region }.toSet()),
                rules = context.config.readiness,
                hashimoto =
                    db
                        .profileDao()
                        .trainingProfile()
                        ?.takeIf { it.hashimoto }
                        ?.let { it.thyroidStatus ?: ThyroidStatus.UNKNOWN },
                existing = readResult(date),
            )
        }

    /**
     * Upis check-in-a (DB 5.2). [key] je ključ komande (UUID koji ekran pravi pri prikazu akcije): isti ključ ne
     * pravi drugi upis.
     */
    suspend fun submit(
        date: LocalDate,
        answers: CheckInAnswers,
        key: String,
        now: Instant,
    ): CheckInOutcome =
        db.withTransaction {
            if (audit.stateTransitionByKey(key) != null) return@withTransaction replay(date)
            val existing = sessions.sessionOn(date)
            if (existing != null && existing.status !in OPEN) {
                return@withTransaction CheckInOutcome.Locked(readResult(date))
            }
            apply(date, answers, key, now, existing)
        }

    /**
     * Ponovno računanje sačuvanog check-in-a za današnji dan (DB 5.4 korak 7): posle potvrđene revizije sesija je
     * vraćena na `planned` bez snapshot-a, a check-in je ostao. Vraća `true` kad je snapshot ponovo napravljen.
     */
    suspend fun reapplyStored(
        date: LocalDate,
        now: Instant,
    ): Boolean =
        db.withTransaction {
            val log = sessions.readinessOn(date) ?: return@withTransaction false
            val session = sessions.sessionOn(date)
            if (session != null &&
                (session.status != SessionStatus.PLANNED || sessions.snapshotDay(session.id) != null)
            ) {
                return@withTransaction false
            }
            val context = dayContext(date)
            val day = context.planDay?.takeIf { it.day.dayType in TRAINING_DAY_TYPES } ?: return@withTransaction false
            val version = session?.version ?: 0
            val key = "reapply:session:${session?.id ?: 0}:v$version:${day.day.id}:$date"
            if (audit.stateTransitionByKey(key) != null) return@withTransaction false
            apply(date, answersOf(log, painOn(date)), key, now, session)
            true
        }

    /**
     * Dodatno smanjenje na zahtev korisnika pre početka treninga (F16.2): `evaluateReadiness` ostaje kakav jeste,
     * a na snapshot se primenjuje [reduceDayByUser] (nikad iznad trenutne doze). Ishod je isti oblik kao kod [submit].
     */
    suspend fun reduceFurther(
        date: LocalDate,
        key: String,
        now: Instant,
    ): CheckInOutcome =
        db.withTransaction {
            if (audit.stateTransitionByKey(key) != null) return@withTransaction replay(date)
            val session = sessions.sessionOn(date)
            if (session == null || session.status !in OPEN) {
                return@withTransaction CheckInOutcome.Locked(readResult(date))
            }
            val tree =
                sessions.snapshotOfSession(session.id) ?: return@withTransaction CheckInOutcome.Locked(readResult(date))
            val context = dayContext(date)
            val reduction = reduceDayByUser(tree.toDraftDay(weekKindOf(tree)), context.config, context.timeline)
            if (reduction.modifications.isEmpty()) return@withTransaction replay(date)
            val old = sessions.adjustmentsOfSession(session.id)
            sessions.deleteAdjustmentsOfSession(session.id)
            sessions.deleteSnapshot(session.id)
            val written =
                plans.writeSessionSnapshot(
                    session.id,
                    tree,
                    reduction.adjustedDay,
                    reduction.modifications,
                    true,
                )
            val adjustments =
                remapAdjustments(old, tree, written) +
                    reduction.modifications.map { it.toAdjustment(targetOf(it, session.id, written), now) }
            sessions.insertPlanAdjustments(adjustments)
            val to = moveTo(session, SessionStatus.ADJUSTED, key, now, "session_user_reduced", date)
            check(
                sessions.updateSession(session.copy(status = to, updatedAt = now, version = session.version + 1)) == 1,
            )
            replay(date)
        }

    /** Stanje današnje provere za prikaz (ili `null` kad je nema). */
    suspend fun result(date: LocalDate): CheckInResult? = db.withTransaction { readResult(date) }

    /** Pitanja o bolu za dan [date]: isti skup kao u check-in-u; koristi ga i unos posle treninga (T076). */
    suspend fun painSpecs(date: LocalDate): List<PainSpec> = setup(date).pain

    /**
     * Check-in-ovi poslednjih dana zaključno sa [date], za lični trend (T076 trend umora). Isto što i u proveri
     * spremnosti, samo uključuje i današnji dan.
     */
    internal suspend fun recentCheckIns(date: LocalDate): List<CheckIn> =
        db.withTransaction {
            val from = date.minusDays(HISTORY_DAYS)
            val pain = sessions.preTrainingPainBetween(from, date).groupBy { it.referenceDate }
            sessions.readinessBetween(from, date).map { log ->
                answersOf(log, pain[log.localDate].orEmpty()).toEngine(log.localDate)
            }
        }

    // region upis

    private suspend fun apply(
        date: LocalDate,
        answers: CheckInAnswers,
        key: String,
        now: Instant,
        existing: SessionEntity?,
    ): CheckInOutcome {
        validate(answers)
        val context = dayContext(date)
        val active = db.todayDao().activeInjuries()
        val trainable = context.planDay?.takeIf { it.day.dayType in TRAINING_DAY_TYPES }
        val planned = trainable?.toDraftDay(context.weekKind)
        val outcome =
            evaluateReadiness(
                ReadinessInput(
                    checkIn = answers.toEngine(date),
                    plannedDay = planned,
                    recentCheckIns = history(date),
                    activeInjuryRegions = active.map { it.region },
                    phaseTimeline = context.timeline,
                ),
                context.config,
                date,
            )
        val ruleConfigId = ruleConfigId(context, now)
        val logId =
            sessions.upsertReadinessLog(
                ReadinessLogEntity(
                    localDate = date,
                    sleepMin = answers.sleepMin,
                    sleepQuality = answers.sleepQuality,
                    energy = answers.energy,
                    fatigue = answers.fatigue,
                    stress = answers.stress,
                    newSymptoms = answers.symptoms.isNotEmpty(),
                    morningHrBpm = answers.morningHrBpm,
                    hrSource = DataSource.MANUAL.takeIf { answers.morningHrBpm != null },
                    extendedJson = extendedOf(answers),
                    status = outcome.status,
                    statusReasonsJson = PlanJson.encodeReasons(outcome.reasons),
                    inputCompletenessPct = completeness(answers),
                    engineVersion = ENGINE_VERSION,
                    ruleConfigId = ruleConfigId,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        val sessionId =
            trainable?.let { day ->
                // Validator bez dana (crveno) ostavlja prazan dan, nikad neizmenjen plan.
                val content = outcome.adjustedDay ?: checkNotNull(planned).copy(blocks = emptyList())
                val snapshot = SnapshotInput(content, outcome.modifications, logId, outcome.status, outcome.reasons)
                writeSession(date, day, existing, snapshot, ruleConfigId, key, now)
            }
        val kept =
            answers.pain.map { pain ->
                injuries.upsertPainLogByKey(
                    referenceDate = date,
                    moment = PainMoment.PRE_TRENINGA,
                    region = pain.region,
                    side = pain.side,
                    location = pain.location,
                    score = pain.score,
                    rom = null,
                    functionLoss = null,
                    sessionId = sessionId,
                    readinessLogId = logId,
                    injuryStateId = active.firstOrNull { it.region == pain.region }?.id,
                    exerciseCode = null,
                    note = null,
                    now = now,
                )
                checkNotNull(
                    injuries.painLogByKey(date, PainMoment.PRE_TRENINGA, pain.region, pain.side, pain.location),
                ).id
            }
        sessions.deletePreTrainingPainExcept(date, kept)
        return replay(date)
    }

    /** Ono što engine vraća za snapshot dana i njegovu proveru (jedan upis, jedna transakcija). */
    private class SnapshotInput(
        val content: DraftDay,
        val modifications: List<Modification>,
        val logId: Long,
        val status: ReadinessStatus,
        val reasons: List<ReasonCode>,
    )

    private suspend fun writeSession(
        date: LocalDate,
        source: PlanDayWithBlocks,
        existing: SessionEntity?,
        input: SnapshotInput,
        ruleConfigId: Long,
        key: String,
        now: Instant,
    ): Long {
        val day = source.day
        val session =
            existing ?: SessionEntity(
                cycleId = day.cycleId,
                localDate = date,
                planDayId = day.id,
                createdAt = now,
                updatedAt = now,
            ).let { it.copy(id = sessions.insertSession(it)) }
        if (existing != null) {
            sessions.deleteAdjustmentsOfSession(session.id)
            sessions.deleteSnapshot(session.id)
        }
        val written = plans.writeSessionSnapshot(session.id, source, input.content, input.modifications, false)
        sessions.insertPlanAdjustments(
            input.modifications.map { it.toAdjustment(targetOf(it, session.id, written), now) },
        )
        val target = if (input.modifications.isEmpty()) SessionStatus.READY else SessionStatus.ADJUSTED
        val to = moveTo(session, target, key, now, "session_readied", date)
        val updated =
            session.copy(
                planDayId = day.id,
                status = to,
                readinessLogId = input.logId,
                readinessStatus = input.status,
                readinessReasonsJson = PlanJson.encodeReasons(input.reasons),
                engineVersion = ENGINE_VERSION,
                ruleConfigId = ruleConfigId,
                updatedAt = now,
                version = session.version + 1,
            )
        check(sessions.updateSession(updated) == 1)
        return session.id
    }

    /**
     * Prelaz stanja sesije (D102): `RESET` ako je već `ready`/`adjusted`, pa `MARK_READY` ili `ADJUST`. Jedan red
     * `state_transition` sa ključem komande i jedan `audit_log` red.
     */
    private suspend fun moveTo(
        session: SessionEntity,
        target: SessionStatus,
        key: String,
        now: Instant,
        auditEvent: String,
        date: LocalDate,
    ): SessionStatus {
        var current = State(session.status.code)
        if (session.status != SessionStatus.PLANNED) current = step(current, Events.Session.RESET)
        val event = if (target == SessionStatus.READY) Events.Session.MARK_READY else Events.Session.ADJUST
        current = step(current, event)
        val to = checkNotNull(fromCode<SessionStatus>(current.code))
        val transitionId =
            audit.insertStateTransition(
                StateTransitionEntity(
                    idempotencyKey = key,
                    command = "SubmitCheckIn",
                    status = CommandStatus.APPLIED,
                    entityType = AuditEntity.SESSION,
                    entityId = session.id,
                    fromState = session.status.code,
                    toState = to.code,
                    source = ChangeSource.USER,
                    occurredAt = now,
                ),
            )
        audit.insertAuditLog(
            AuditLogEntity(
                stateTransitionId = transitionId,
                entityType = AuditEntity.SESSION,
                entityId = session.id,
                event = auditEvent,
                fromState = session.status.code,
                toState = to.code,
                source = ChangeSource.USER,
                engineVersion = ENGINE_VERSION,
                occurredAt = now,
                localDate = date,
            ),
        )
        return to
    }

    private fun step(
        from: State,
        event: Event,
    ): State {
        val result = transition(Machine.SESSION, from, event, GuardContext())
        require(result is TransitionResult.Allowed) { "Prelaz sesije nije dozvoljen: ${from.code} ${event.code}" }
        return result.to
    }

    private fun targetOf(
        modification: Modification,
        sessionId: Long,
        written: WrittenSnapshot,
    ): AdjustmentTarget {
        val blockIndex = modification.target.blockIndex
        val itemIndex = modification.target.itemIndex
        return AdjustmentTarget(
            sessionId = sessionId,
            planDayId = written.dayId,
            planBlockId = blockIndex?.let(written.blockIds::get),
            planItemId =
                if (blockIndex != null &&
                    itemIndex != null
                ) {
                    written.itemIds[blockIndex to itemIndex]
                } else {
                    null
                },
        )
    }

    // endregion

    // region čitanje

    private suspend fun replay(date: LocalDate): CheckInOutcome =
        readResult(date)?.let { CheckInOutcome.Saved(it) } ?: CheckInOutcome.Locked(null)

    private suspend fun readResult(date: LocalDate): CheckInResult? {
        val log = sessions.readinessOn(date) ?: return null
        val pain = painOn(date)
        val answers = answersOf(log, pain)
        val session = sessions.sessionOn(date)
        val tree = session?.let { sessions.snapshotOfSession(it.id) }
        val active = db.todayDao().activeInjuries().map { it.region }
        val open = session != null && session.status in OPEN
        val canReduce = open && tree != null && canReduce(tree, dayContext(date))
        return CheckInResult(
            date = date,
            status = log.status,
            reasons = PlanJson.decodeReasons(log.statusReasonsJson),
            changes = session?.let { changesOf(it.id) }.orEmpty(),
            sessionStatus = session?.status,
            locked = session != null && !open,
            canReduceFurther = canReduce,
            missingRegions = active.filter { region -> pain.none { it.region == region } },
            answers = answers,
        )
    }

    private suspend fun canReduce(
        tree: PlanDayWithBlocks,
        context: DayContext,
    ): Boolean {
        val day = tree.toDraftDay(weekKindOf(tree))
        return reduceDayByUser(day, context.config, context.timeline).modifications.isNotEmpty()
    }

    private suspend fun painOn(date: LocalDate): List<PainLogEntity> = sessions.preTrainingPainBetween(date, date)

    /** Izmene snapshot-a po razlogu; `sets` je zbir uklonjenih serija (tekst "Danas 2 serije manje"). */
    private suspend fun changesOf(sessionId: Long): List<CheckInChange> =
        sessions
            .adjustmentsOfSession(sessionId)
            .groupBy { it.reasonCode }
            .map { (reason, rows) ->
                val removed = rows.sumOf(::removedSets)
                TodayAdjustment(reason, if (removed > 0) mapOf(SETS_ARG to removed.toString()) else emptyMap())
            }

    private fun removedSets(row: PlanAdjustmentEntity): Int {
        val before = row.beforeDose()?.sets ?: return 0
        val after = row.afterDose()?.sets ?: return 0
        return (before - after).coerceAtLeast(0)
    }

    private suspend fun history(date: LocalDate): List<CheckIn> {
        val from = date.minusDays(HISTORY_DAYS)
        val pain = sessions.preTrainingPainBetween(from, date.minusDays(1)).groupBy { it.referenceDate }
        return sessions.readinessBetween(from, date.minusDays(1)).map { log ->
            answersOf(log, pain[log.localDate].orEmpty()).toEngine(log.localDate)
        }
    }

    private fun answersOf(
        log: ReadinessLogEntity,
        pain: List<PainLogEntity>,
    ): CheckInAnswers {
        val extended =
            log.extendedJson?.let {
                runCatching { EngineStorageJson.decodeFromString<ExtendedJson>(it) }.getOrNull()
            }
        return CheckInAnswers(
            sleepMin = log.sleepMin,
            sleepQuality = log.sleepQuality,
            energy = log.energy,
            fatigue = log.fatigue,
            stress = log.stress,
            pain = pain.map { PainAnswer(it.region, it.location, it.score, it.side) },
            symptoms = extended?.symptoms.orEmpty(),
            morningHrBpm = log.morningHrBpm,
            unusualFatigue = extended?.unusualFatigue == true,
            functionLoss = extended?.functionLoss,
        )
    }

    // endregion

    // region kontekst dana

    private class DayContext(
        val planDay: PlanDayWithBlocks?,
        val weekKind: WeekKind,
        val config: RuleConfig,
        val overrides: RuleOverrides,
        val timeline: PhaseTimeline,
    )

    private suspend fun dayContext(date: LocalDate): DayContext {
        val cycle = db.cycleDao().activeCycle()
        val day = cycle?.let { plans.currentPlanDayTree(it.id, date) }
        val week = day?.let { plans.currentPlanWeek(it.day.cycleId, it.day.weekIndex) }
        val overrides =
            runCatching {
                db
                    .profileDao()
                    .trainingProfile()
                    ?.toProfile()
                    ?.ruleOverrides
            }.getOrNull()
                ?: RuleOverrides.NONE
        val config = runCatching { overrides.applyTo(RuleConfigs.current) }.getOrDefault(RuleConfigs.current)
        val timeline = phaseTimeline(cycle?.id)
        return DayContext(day, week?.weekKind ?: WeekKind.TRENING, config, overrides, timeline)
    }

    /** Potvrđene faze lakta i nedelje plana, da engine zna nedelju u fazi sačuvanog dana (D232). */
    private suspend fun phaseTimeline(cycleId: Long?): PhaseTimeline =
        PhaseTimeline(
            history = injuries.activeInjury(BodyRegion.ELBOW)?.let { ElbowEvidence(db).history(it.id) }.orEmpty(),
            calendar = cycleId?.let { plans.currentPlanWeeks(it).toProjectionCalendar() }.orEmpty(),
        )

    private suspend fun weekKindOf(tree: PlanDayWithBlocks): WeekKind =
        plans.currentPlanWeek(tree.day.cycleId, tree.day.weekIndex)?.weekKind ?: WeekKind.TRENING

    private suspend fun ruleConfigId(
        context: DayContext,
        now: Instant,
    ): Long {
        context.planDay?.let { day -> plans.planVersion(day.day.planVersionId)?.let { return it.ruleConfigId } }
        return db.profileDao().ensureRuleConfig(ruleConfigEntity(context.overrides, now))
    }

    private fun painSpecs(
        dayType: DayType?,
        injured: Set<BodyRegion>,
    ): List<PainSpec> {
        val daily =
            when (dayType) {
                DayType.UPPER -> UPPER_REGIONS
                DayType.NOGE -> LEG_REGIONS
                else -> UPPER_REGIONS + LEG_REGIONS
            }
        return BodyRegion.entries
            .filter { it in injured || it in daily }
            .flatMap { region ->
                val locations =
                    if (region ==
                        BodyRegion.ELBOW
                    ) {
                        listOf(PainLocation.SPOLJA, PainLocation.UNUTRA)
                    } else {
                        listOf(PainLocation.OPSTE)
                    }
                locations.map { PainSpec(region, it, required = region in injured) }
            }
    }

    // endregion

    private fun validate(answers: CheckInAnswers) {
        require(answers.sleepMin == null || answers.sleepMin in SLEEP_MIN) { "Trajanje sna je van opsega" }
        require(
            listOfNotNull(answers.sleepQuality, answers.energy, answers.fatigue, answers.stress).all { it in SCALE },
        ) {
            "Skala 1-5 je van opsega"
        }
        require(answers.pain.all { it.score in PAIN_SCORE }) { "Bol je van opsega 0-10" }
        require(answers.morningHrBpm == null || answers.morningHrBpm in HEART_RATE) { "Puls je van opsega" }
    }

    private fun completeness(answers: CheckInAnswers): Int =
        listOf(answers.sleepMin, answers.sleepQuality, answers.energy, answers.fatigue, answers.stress)
            .count { it != null } * PERCENT / ANSWERED_ITEMS

    private fun extendedOf(answers: CheckInAnswers): String? {
        val extended = ExtendedJson(answers.symptoms, answers.unusualFatigue, answers.functionLoss)
        if (extended == ExtendedJson()) return null
        return EngineStorageJson.encodeToString(ExtendedJson.serializer(), extended)
    }

    private fun CheckInAnswers.toEngine(date: LocalDate): CheckIn =
        CheckIn(
            date = date,
            sleepHours = sleepMin?.let { it / MINUTES_PER_HOUR },
            sleepQuality = sleepQuality,
            energy = energy,
            fatigue = fatigue,
            stress = stress,
            pain = pain.map { RegionPain(it.region, it.side, it.score) },
            newSymptoms = symptoms,
            restingHeartRate = morningHrBpm,
            restingHeartRateReliable = morningHrBpm != null,
            unusualFatigue = unusualFatigue,
            functionLoss = functionLoss,
        )

    /** Proširen upitnik u `readiness_log.extended_json`: samo ono što korisnik izabere, bez slobodnog teksta. */
    @Serializable
    private data class ExtendedJson(
        val symptoms: List<SafetySymptom> = emptyList(),
        val unusualFatigue: Boolean = false,
        val functionLoss: FunctionLoss? = null,
    )

    private companion object {
        val OPEN = setOf(SessionStatus.PLANNED, SessionStatus.READY, SessionStatus.ADJUSTED)
        val UPPER_REGIONS = setOf(BodyRegion.SHOULDER, BodyRegion.ELBOW, BodyRegion.WRIST)
        val LEG_REGIONS = setOf(BodyRegion.KNEE, BodyRegion.LOWER_BACK)
        val SLEEP_MIN = 0..960
        val SCALE = 1..5
        val PAIN_SCORE = 0..10
        val HEART_RATE = 30..220
        const val HISTORY_DAYS = 14L
        const val SETS_ARG = "sets"
        const val PERCENT = 100
        const val ANSWERED_ITEMS = 5
        const val MINUTES_PER_HOUR = 60.0
    }
}
