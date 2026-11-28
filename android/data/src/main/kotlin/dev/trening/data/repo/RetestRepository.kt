package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.data.db.mapper.NO_CONDITIONS_HASH
import dev.trening.data.db.mapper.ScheduleJson
import dev.trening.data.db.mapper.toProfile
import dev.trening.data.db.mapper.toRestriction
import dev.trening.data.tx.StaleStateException
import dev.trening.data.tx.TransitionCommand
import dev.trening.data.tx.TransitionKeys
import dev.trening.data.tx.TransitionRunner
import dev.trening.data.tx.VersionedState
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.EngineStorageJson
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RetestReadiness
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.model.WeekKind
import dev.trening.engine.readiness.RetestInput
import dev.trening.engine.readiness.RetestOutcome
import dev.trening.engine.readiness.SessionTolerance
import dev.trening.engine.readiness.evaluateRetestReadiness
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.state.Events
import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import dev.trening.engine.templates.TEST_DEFS
import dev.trening.engine.templates.TestWeekKind
import dev.trening.engine.templates.TestWeekOptions
import dev.trening.engine.templates.TestWeekTemplate
import dev.trening.engine.trainingmax.TEST_PROTOCOL_VERSION
import dev.trening.engine.trainingmax.TestResolutionInput
import dev.trening.engine.trainingmax.resolveTests
import dev.trening.engine.trainingmax.testComparability
import java.time.Instant
import java.time.LocalDate

sealed interface RetestPreparation {
    data object Unavailable : RetestPreparation

    data object CheckInRequired : RetestPreparation

    data class Waiting(
        val until: LocalDate,
    ) : RetestPreparation

    data class Started(
        val battery: TestBatteryEntity,
    ) : RetestPreparation

    data class Proposal(
        val cycleId: Long,
        val cycleVersion: Int,
        val date: LocalDate,
        val previousStart: LocalDate,
        val retestStart: LocalDate,
        val outcome: RetestOutcome,
        val protocols: Map<TestCode, TestProtocol>,
        val sessions: List<RetestSession>,
        internal val bridgeDay: GeneratedDay?,
    ) : RetestPreparation
}

data class RetestSession(
    val date: LocalDate,
    val tolerated: Boolean,
)

sealed interface RetestConfirmation {
    data object Stale : RetestConfirmation

    data class Started(
        val battery: TestBatteryEntity,
    ) : RetestConfirmation

    data class Rescheduled(
        val startDate: LocalDate,
    ) : RetestConfirmation
}

/** Završni retest ostaje na ciklusu koji se završava sve do potvrde evaluacije. */
class RetestRepository(
    private val db: TreningDatabase,
) {
    private val tests = db.testDao()
    private val cycles = db.cycleDao()
    private val runner = TransitionRunner(db)
    private val timing = RetestTiming(db)

    suspend fun blockedTests(date: LocalDate): Set<TestCode> =
        db.withTransaction {
            val battery = tests.batteryCovering(date)?.takeIf { it.status in OPEN } ?: return@withTransaction emptySet()
            blockedOn(battery, date)
        }

    internal suspend fun blockedOn(
        battery: TestBatteryEntity,
        date: LocalDate,
    ): Set<TestCode> {
        val approved = battery.retestProtocols()
        if (approved.isEmpty()) return emptySet()
        val blocked = blockedRetestProtocols(db, date, approved)
        if (blocked.size == approved.size) return blocked
        val profile = db.profileDao().trainingProfile()
        val config = profile?.toProfile()?.ruleOverrides?.applyTo(RuleConfigs.current) ?: RuleConfigs.current
        val injuries = db.todayDao().activeInjuries()
        val checkIns = CheckInRepository(db).recentCheckIns(date)
        val input =
            RetestInput(
                checkIn = checkIns.lastOrNull { it.date == date },
                recentSessions = recentSessions(battery.cycleId, date, config.trend.windowSessions),
                elbowMode = injuries.any { it.region == BodyRegion.ELBOW },
                forbiddenTests = blocked.toList(),
                plannedTests = approved.keys.toList(),
                recentCheckIns = checkIns,
                activeInjuryRegions = injuries.map { it.region },
            )
        val allowed = approvedProtocols(approved, evaluateRetestReadiness(input, config, date))
        return approved.filter { (code, protocol) -> allowed[code] != protocol }.keys
    }

    suspend fun prepare(
        cycleId: Long,
        today: LocalDate,
    ): RetestPreparation = db.withTransaction { prepareOn(cycleId, today) }

    suspend fun confirm(
        proposal: RetestPreparation.Proposal,
        today: LocalDate,
        now: Instant,
    ): RetestConfirmation =
        try {
            db.withTransaction {
                val fresh = prepareOn(proposal.cycleId, today)
                if (fresh is RetestPreparation.Started) return@withTransaction RetestConfirmation.Started(fresh.battery)
                if (fresh != proposal) return@withTransaction RetestConfirmation.Stale
                val cycle = cycles.cycle(proposal.cycleId) ?: return@withTransaction RetestConfirmation.Stale
                val week = retestWeek(cycle) ?: return@withTransaction RetestConfirmation.Stale
                if (proposal.retestStart != week.startDate) {
                    if (!timing.shift(cycle, week, proposal, now)) {
                        throw RetestWriteRejected()
                    }
                }
                if (proposal.protocols.isEmpty()) {
                    return@withTransaction RetestConfirmation.Rescheduled(proposal.retestStart)
                }
                val updated = cycles.cycle(cycle.id) ?: throw RetestWriteRejected()
                val testing = timing.resumeRetest(updated, proposal.outcome.decision, today, now)
                RetestConfirmation.Started(createBattery(testing, proposal, now))
            }
        } catch (_: RetestWriteRejected) {
            RetestConfirmation.Stale
        } catch (_: StaleStateException) {
            RetestConfirmation.Stale
        }

    suspend fun lock(
        batteryId: Long,
        expectedVersion: Int,
        today: LocalDate,
        now: Instant,
        deferRemaining: Boolean = false,
    ): Boolean =
        try {
            db.withTransaction {
                val battery = tests.battery(batteryId) ?: return@withTransaction false
                val cycle = cycles.cycle(battery.cycleId) ?: return@withTransaction false
                if (!battery.kind.isRetest || cycle.retestBatteryId != battery.id) return@withTransaction false
                if (battery.status == TestBatteryStatus.LOCKED) return@withTransaction true
                val protocols = battery.retestProtocols()
                if (battery.version != expectedVersion ||
                    battery.status !in OPEN ||
                    cycle.status != CycleStatus.RETESTING ||
                    protocols.isEmpty() ||
                    today < battery.startDate ||
                    (!deferRemaining && db.injuryDao().unresolvedSafetyEventCount() != 0)
                ) {
                    return@withTransaction false
                }
                val records = tests.observationsOf(battery.id)
                val missing = missingResults(protocols, records)
                if (deferRemaining) {
                    val blocked = blockedOn(battery, today)
                    if (missing.none { it in blocked }) return@withTransaction false
                }
                if (missing.isNotEmpty() && today < battery.endDate && !deferRemaining) return@withTransaction false
                if (records.any { it.testCode in missing && it.resultStatus == TestResultStatus.OBSERVED }) {
                    return@withTransaction false
                }
                for (code in missing) {
                    val existing = records.firstOrNull { it.testCode == code }
                    if (existing == null) {
                        tests.insertTestObservation(deferred(battery.id, code, now))
                    } else {
                        check(tests.updateTestObservation(deferred(battery.id, code, now).copy(id = existing.id)) == 1)
                    }
                }
                compareWithInitial(cycle, battery)
                val toLock =
                    if (missing.isNotEmpty() && battery.kind == TestBatteryKind.RETEST) {
                        if (tests.markRetestPartial(battery.id, battery.version) != 1) throw RetestWriteRejected()
                        tests.battery(battery.id) ?: throw RetestWriteRejected()
                    } else {
                        battery
                    }
                lockOpenBattery(toLock, today, now)
                true
            }
        } catch (_: RetestWriteRejected) {
            false
        } catch (_: StaleStateException) {
            false
        }

    private suspend fun prepareOn(
        cycleId: Long,
        today: LocalDate,
    ): RetestPreparation {
        val cycle =
            cycles.cycle(cycleId)?.takeIf { it.status in RETEST_CONTEXT } ?: return RetestPreparation.Unavailable
        cycle.retestBatteryId?.let { tests.battery(it) }?.takeIf { it.status != TestBatteryStatus.CANCELLED }?.let {
            return RetestPreparation.Started(it)
        }
        val week = retestWeek(cycle) ?: return RetestPreparation.Unavailable
        if (today < week.startDate) return RetestPreparation.Waiting(week.startDate)
        val profile = db.profileDao().trainingProfile()
        val injuries = db.todayDao().activeInjuries()
        val events = db.injuryDao().unresolvedSafetyEvents()
        if (profile?.medicalTrainingRestriction == true || profile?.thyroidStatus == ThyroidStatus.UNREGULATED ||
            events.isNotEmpty() || injuries.any { it.status == InjuryStatus.ASSESSMENT_REQUIRED }
        ) {
            return RetestPreparation.Unavailable
        }

        val checkIns = CheckInRepository(db).recentCheckIns(today)
        val checkIn = checkIns.lastOrNull { it.date == today } ?: return RetestPreparation.CheckInRequired
        val config = profile?.toProfile()?.ruleOverrides?.applyTo(RuleConfigs.current) ?: RuleConfigs.current
        val elbow = injuries.firstOrNull { it.region == BodyRegion.ELBOW }
        val restrictions = db.profileDao().activeUserRestrictions(today).map { it.toRestriction() }
        val safety =
            SafetyConstraints(
                elbowPhase = elbow?.currentLPhase,
                dipsPhase = elbow?.currentPPhase,
                restrictions = restrictions,
            )
        val nextGoal = cycles.nextPlannedCycle(cycle.macrocycleId, cycle.sequenceNo)?.goal
        val schedule = (cycle.scheduleSnapshotJson ?: profile?.scheduleJson)?.let(ScheduleJson::decode)
        val scheduled =
            TestWeekTemplate
                .days(TestWeekOptions(TestWeekKind.RETEST, cycle.goal, nextGoal, elbow != null, schedule))
                .flatMap { it.tests }
                .toSet()
        val resolution =
            resolveTests(
                TestResolutionInput(
                    cycle.goal,
                    nextGoal = nextGoal,
                    elbowMode = elbow != null,
                    dipsPhase = elbow?.currentPPhase,
                ),
                config,
                today,
            )
        val candidates = resolution.tests.filter { it.testCode in scheduled }.associate { it.testCode to it.protocol }
        val recent = recentSessions(cycle.id, today, config.trend.windowSessions)
        val bridgeDay =
            recent.firstOrNull()?.takeIf { it.toleratedWell }?.let { timing.bridgeDay(it.date, safety, config) }
        val input =
            RetestInput(
                checkIn = checkIn,
                recentSessions = recent,
                elbowMode = elbow != null,
                safety = safety,
                forbiddenTests = candidates.keys.filter(safety::blocksOpenEndedTest),
                plannedTests = candidates.keys.toList(),
                recentCheckIns = checkIns,
                activeInjuryRegions = injuries.map { it.region },
                safeDoseAvailable = bridgeDay != null,
                recheckSlotAvailable = today < week.endDate,
            )
        val evaluated = evaluateRetestReadiness(input, config, today)
        val protocols = approvedProtocols(candidates, evaluated)
        val outcome = withProtocolDeferrals(evaluated, protocols)
        val firstAvailable = timing.effectiveDate(cycle.id, today)
        val start = maxOf(week.startDate, firstAvailable)
        val plannedStart = if (protocols.isEmpty()) start.plusWeeks(1) else start
        return RetestPreparation.Proposal(
            cycle.id,
            cycle.version,
            today,
            week.startDate,
            plannedStart,
            outcome,
            protocols,
            recent.map { RetestSession(it.date, it.toleratedWell) },
            bridgeDay.takeIf { outcome.decision == RetestReadiness.BRIDGE },
        )
    }

    private suspend fun recentSessions(
        cycleId: Long,
        today: LocalDate,
        limit: Int,
    ): List<SessionTolerance> {
        val tolerances = SessionTolerances(db)
        val recent = db.sessionDao().sessionsOfCycle(cycleId).asReversed()
        val results = mutableListOf<SessionTolerance>()
        for (session in recent) {
            if (session.localDate >= today || session.status !in FINISHED_SESSIONS) continue
            val evidence = tolerances.evidence(session)
            if (evidence.facts.hasEvidence && !evidence.modified) results += evidence.toTolerance()
            if (results.size == limit) break
        }
        return results
    }

    private suspend fun retestWeek(cycle: CycleEntity): PlanWeekEntity? =
        db.planDao().currentPlanWeeks(cycle.id).lastOrNull { it.weekKind == WeekKind.RETEST }

    private suspend fun createBattery(
        cycle: CycleEntity,
        proposal: RetestPreparation.Proposal,
        now: Instant,
    ): TestBatteryEntity {
        val battery =
            TestBatteryEntity(
                cycleId = cycle.id,
                kind =
                    if (proposal.outcome.decision ==
                        RetestReadiness.PARTIAL
                    ) {
                        TestBatteryKind.PARTIAL_RETEST
                    } else {
                        TestBatteryKind.RETEST
                    },
                startDate = proposal.retestStart,
                endDate = proposal.retestStart.plusDays(6),
                readinessOutcome = proposal.outcome.decision,
                readinessEvaluatedAt = now,
                requiredCodesJson = encodeRetestProtocols(proposal.protocols),
                createdAt = now,
            )
        val id = tests.insertTestBattery(battery)
        for (code in proposal.outcome.deferredTests) tests.insertTestObservation(deferred(id, code, now))
        if (cycles.setRetestBattery(cycle.id, cycle.version, id) != 1) throw RetestWriteRejected()
        return battery.copy(id = id)
    }

    private suspend fun compareWithInitial(
        cycle: CycleEntity,
        battery: TestBatteryEntity,
    ) {
        val initial = cycle.initialBatteryId?.let { tests.batteryWithObservations(it) }
        val references =
            initial
                ?.takeIf { it.battery.status == TestBatteryStatus.LOCKED }
                ?.observations
                .orEmpty()
                .filter { it.resultStatus == TestResultStatus.OBSERVED }
                .associateBy { it.testCode }
        for (record in tests.observationsOf(battery.id)) {
            val reference = references[record.testCode]
            val comparability =
                if (record.resultStatus == TestResultStatus.OBSERVED) {
                    testComparability(
                        reference?.method,
                        reference?.conditionsHash?.takeUnless {
                            it ==
                                NO_CONDITIONS_HASH
                        },
                        record.method,
                        record.conditionsHash.takeUnless { it == NO_CONDITIONS_HASH },
                    )
                } else {
                    TestComparability.UNKNOWN
                }
            check(
                tests.updateTestObservation(
                    record.copy(referenceObservationId = reference?.id, comparability = comparability),
                ) ==
                    1,
            )
        }
    }

    private suspend fun lockOpenBattery(
        battery: TestBatteryEntity,
        today: LocalDate,
        now: Instant,
    ) {
        val loading = { row: TestBatteryEntity -> VersionedState(State(row.status.code), row.version) }
        if (battery.status == TestBatteryStatus.PLANNED) {
            val started =
                runner.run(
                    command =
                        TransitionCommand(
                            TransitionKeys.automatic(
                                Machine.TEST_BATTERY,
                                battery.id,
                                State(TestBatteryStatus.IN_PROGRESS.code),
                                today,
                                battery.version,
                            ),
                            "TestBattery.start",
                            Machine.TEST_BATTERY,
                            battery.id,
                            battery.version,
                            Events.TestBattery.START,
                            ChangeSource.USER,
                            now,
                            today,
                        ),
                    load = { tests.battery(battery.id)?.let(loading) },
                    update = {
                        _,
                        version,
                        ->
                        tests.updateBatteryState(battery.id, version, TestBatteryStatus.IN_PROGRESS)
                    },
                )
            if (started.status != CommandStatus.APPLIED) throw RetestWriteRejected()
        }
        val current = tests.battery(battery.id) ?: throw RetestWriteRejected()
        val locked =
            runner.run(
                command =
                    TransitionCommand(
                        TransitionKeys.lockTestBattery(battery.id, current.version),
                        "TestBattery.lock",
                        Machine.TEST_BATTERY,
                        battery.id,
                        current.version,
                        Events.TestBattery.LOCK,
                        ChangeSource.USER,
                        now,
                        today,
                    ),
                load = { tests.battery(battery.id)?.let(loading) },
                update = { _, version -> tests.updateBatteryState(battery.id, version, TestBatteryStatus.LOCKED, now) },
            )
        if (locked.status != CommandStatus.APPLIED) throw RetestWriteRejected()
    }

    private companion object {
        val RETEST_CONTEXT =
            setOf(
                CycleStatus.TRAINING,
                CycleStatus.DELOAD,
                CycleStatus.TAPER,
                CycleStatus.RETESTING,
                CycleStatus.BRIDGE,
            )
        val OPEN = setOf(TestBatteryStatus.PLANNED, TestBatteryStatus.IN_PROGRESS)
        val FINISHED_SESSIONS = setOf(SessionStatus.COMPLETED, SessionStatus.PARTIAL)
    }
}

internal class RetestWriteRejected : RuntimeException()

private fun approvedProtocols(
    candidates: Map<TestCode, TestProtocol>,
    outcome: RetestOutcome,
): Map<TestCode, TestProtocol> =
    outcome.testsToRun
        .mapNotNull { code ->
            val original = candidates.getValue(code)
            val protocol =
                when {
                    code !in outcome.submaximalTests -> original
                    original == TestProtocol.KALIBRACIJA || original == TestProtocol.SUBMAKS_RIR -> original
                    original == TestProtocol.MAX -> TestProtocol.SUBMAKS_RIR
                    else -> null
                }
            protocol?.let { code to it }
        }.toMap()

private fun withProtocolDeferrals(
    outcome: RetestOutcome,
    protocols: Map<TestCode, TestProtocol>,
): RetestOutcome {
    val removed = outcome.testsToRun - protocols.keys
    if (removed.isEmpty()) return outcome
    val decision = if (protocols.isEmpty()) RetestReadiness.DEFER else RetestReadiness.PARTIAL
    val reason = if (protocols.isEmpty()) ReasonCode.RETEST_DEFERRED else ReasonCode.RETEST_PARTIAL
    return outcome.copy(
        decision = decision,
        testsToRun = protocols.keys.toList(),
        deferredTests = (outcome.deferredTests + removed).distinct(),
        submaximalTests = outcome.submaximalTests.filter { it in protocols },
        reasons = (outcome.reasons + reason).distinct(),
    )
}

private fun missingResults(
    protocols: Map<TestCode, TestProtocol>,
    records: List<TestObservationEntity>,
): List<TestCode> {
    val byCode = records.associateBy { it.testCode }
    return protocols
        .filter { (code, protocol) ->
            val record = byCode[code]
            record?.resultStatus != TestResultStatus.OBSERVED || record.method != protocol
        }.keys
        .toList()
}

private fun deferred(
    batteryId: Long,
    code: TestCode,
    now: Instant,
): TestObservationEntity {
    val definition = TEST_DEFS.getValue(code)
    return TestObservationEntity(
        batteryId = batteryId,
        testCode = code,
        protocolCode = definition.protocol.code,
        protocolVersion = TEST_PROTOCOL_VERSION,
        exerciseCode = definition.exercise.code,
        method = definition.protocol,
        resultStatus = TestResultStatus.DEFERRED,
        conditionsHash = NO_CONDITIONS_HASH,
        deferredReasonCode = ReasonCode.RETEST_DEFERRED,
        createdAt = now,
        updatedAt = now,
    )
}
