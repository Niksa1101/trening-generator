package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.InjuryStateEntity
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.PlanAdjustmentEntity
import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.mapper.ScheduleJson
import dev.trening.data.db.mapper.afterDose
import dev.trening.data.db.mapper.beforeDose
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.model.WeekKind
import dev.trening.engine.templates.TestWeekKind
import dev.trening.engine.templates.TestWeekOptions
import dev.trening.engine.templates.TestWeekTemplate
import dev.trening.engine.today.OpenProposal
import dev.trening.engine.today.TodaySnapshot
import java.time.LocalDate

/**
 * Čita činjenice za "Danas" iz **jedne** read transakcije (TECH 5.6, DB 5.1): ista slika baze za resolver i za
 * prikaz. Ne piše ništa; prelaze koji zavise od datuma radi [StateReconciler] pre ovog čitanja.
 *
 * Tumačenja (D187): dan testa je gotov kad je baterija ciklusa zaključana; unos posle treninga je gotov kad sesija ima
 * `session_rpe` ili `posle` bol; predlog "TM" i "dodatna vežba" nemaju roditeljsku verziju, pa ih bira samo prioritet.
 */
class TodayReader(
    private val db: TreningDatabase,
) {
    suspend fun read(
        on: LocalDate,
        backup: BackupFacts = BackupFacts(),
    ): TodayState = db.withTransaction { readFacts(on, backup) }

    private suspend fun readFacts(
        on: LocalDate,
        backup: BackupFacts,
    ): TodayState {
        val macrocycle = db.macrocycleDao().activeMacrocycle()
        val cycle = db.cycleDao().activeCycle()
        val injuries = db.todayDao().activeInjuries()
        val wizard = db.profileDao().wizardDraft()
        val profile = db.profileDao().trainingProfile()
        val deferred =
            profile?.medicalTrainingRestriction == true || profile?.thyroidStatus == ThyroidStatus.UNREGULATED
        val elbow = injuries.firstOrNull { it.region == BodyRegion.ELBOW }
        val planDay = cycle?.let { db.planDao().currentPlanDay(it.id, on) }
        val initialBattery = if (cycle != null && !deferred) openInitialBattery(cycle) else null
        val testDates =
            if (cycle != null && initialBattery != null) {
                initialTestDates(cycle, initialBattery, elbow != null)
            } else {
                emptyList()
            }
        val initialTest = planDay == null && on in testDates
        val ended = lastEndedCycle(macrocycle, cycle)
        val session =
            db.sessionDao().sessionOn(on)?.takeIf {
                if (cycle != null) it.cycleId == cycle.id else ended?.status != CycleStatus.ABORTED
            }
        val week = cycle?.let { c -> planDay?.let { db.planDao().currentPlanWeek(c.id, it.weekIndex) } }
        val testDone = planDay?.dayType == DayType.TEST && testBatteryLocked(checkNotNull(cycle))
        val retestLocked = cycle?.status == CycleStatus.RETESTING && retestBatteryLocked(cycle)
        val retestDue = cycle != null && !retestLocked && retestDue(cycle, week?.weekKind, on)
        val adjustments = adjustmentsOf(planDay, session)
        val openPlan = cycle?.let { db.planDao().openProposal(it.id) }

        val sessionStatus = session?.status ?: SessionStatus.COMPLETED.takeIf { testDone }
        val snapshot =
            TodaySnapshot(
                unresolvedSafetyEvent = db.injuryDao().unresolvedSafetyEventCount() > 0,
                assessmentRequired =
                    injuries.any { it.status == InjuryStatus.ASSESSMENT_REQUIRED } || (deferred && wizard == null),
                macrocycleStatus = macrocycle?.status,
                cycleStatus = cycle?.status ?: ended?.status?.takeIf { it == CycleStatus.COMPLETED },
                wizardStep = wizard?.step,
                todayDayType =
                    if (week?.weekKind == WeekKind.RETEST) {
                        null
                    } else {
                        planDay?.dayType ?: DayType.TEST.takeIf { initialTest }
                    },
                todaySessionStatus = sessionStatus,
                openProposals = openProposals(macrocycle, cycle, injuries),
                elbowMode = elbow?.status == InjuryStatus.ACTIVE,
                elbowWarning = elbowWarning(elbow, on),
                missingMorningPainDates =
                    db.todayDao().trainingDatesMissingMorningPain(on.minusDays(2), on.minusDays(1)),
                checkInDone = db.sessionDao().readinessOn(on) != null,
                postWorkoutDone = testDone || session?.let { postWorkoutDone(it) } == true,
                retestReady = retestDue,
                bridgeReviewDue = cycle?.let { dueContinuationBridge(db, it, on) } != null,
                cycleEndPending = retestLocked || (cycle == null && macrocycle != null && ended != null),
                nextTrainingDate = cycle?.let { nextDay(it, on, TRAINING_TYPES) } ?: testDates.firstOrNull { it > on },
                backupFailed = backup.lastAttemptFailed,
                lastBackupSuccess = backup.lastSuccess,
                planChangedToday = adjustments.isNotEmpty(),
                initialTestScheduled = initialTest,
                initialTestReviewDate = initialBattery?.endDate?.takeUnless { on.isBefore(it) },
            )
        val view =
            TodayView(
                date = on,
                cycle = cycle?.let { todayCycle(it, planDay, week?.weekKind) },
                day = planDay?.let { TodayDay(it.id, it.dayType, it.title, sessionStatus) },
                adjustments = adjustments,
                nextTrainingDate = snapshot.nextTrainingDate,
                nextTestDate =
                    cycle?.let { nextDay(it, on.minusDays(1), listOf(DayType.TEST)) }
                        ?: testDates.firstOrNull { it >= on },
                evaluationCycleId = (cycle?.takeIf { retestLocked } ?: ended)?.id,
                macrocyclePlannedEnd = macrocycle?.plannedEndDate ?: macrocycle?.targetEndDate,
                openPlanVersionId = openPlan?.id,
                readiness = db.sessionDao().readinessOn(on)?.status,
            )
        return TodayState(snapshot, view)
    }

    private suspend fun openInitialBattery(cycle: CycleEntity): TestBatteryEntity? {
        if (cycle.currentPlanVersionId != null ||
            cycle.status !in setOf(CycleStatus.TESTING, CycleStatus.CALIBRATING)
        ) {
            return null
        }
        return cycle.initialBatteryId?.let { db.testDao().battery(it) }?.takeIf {
            it.status == TestBatteryStatus.PLANNED || it.status == TestBatteryStatus.IN_PROGRESS
        }
    }

    /** Iz početne baterije čitamo kalendar testova dok ciklus još nema sačuvani plan. */
    private fun initialTestDates(
        cycle: CycleEntity,
        battery: TestBatteryEntity,
        elbowMode: Boolean,
    ): List<LocalDate> =
        runCatching {
            val codes = battery.requiredTestCodes().orEmpty()
            val schedule = cycle.scheduleSnapshotJson?.let(ScheduleJson::decode)
            val specs =
                TestWeekTemplate.days(
                    TestWeekOptions(
                        kind = TestWeekKind.TEST,
                        goal = cycle.goal,
                        elbowMode = elbowMode,
                        schedule = schedule,
                    ),
                )
            (0L..6L).mapNotNull { offset ->
                val date = battery.startDate.plusDays(offset)
                val index = if (elbowMode) date.dayOfWeek.value - 1 else offset.toInt()
                date.takeIf {
                    specs
                        .getOrNull(index)
                        ?.tests
                        .orEmpty()
                        .any { it in codes }
                }
            }
        }.getOrDefault(emptyList())

    /** Poslednji završen ili prekinut ciklus aktivnog makrociklusa (za evaluaciju), ako nema aktivnog ciklusa. */
    private suspend fun lastEndedCycle(
        macrocycle: MacrocycleEntity?,
        cycle: CycleEntity?,
    ): CycleEntity? {
        if (macrocycle == null || cycle != null) return null
        return db
            .cycleDao()
            .cyclesOf(macrocycle.id)
            .lastOrNull { it.status == CycleStatus.COMPLETED || it.status == CycleStatus.ABORTED }
    }

    private suspend fun openProposals(
        macrocycle: MacrocycleEntity?,
        cycle: CycleEntity?,
        injuries: List<InjuryStateEntity>,
    ): List<OpenProposal> =
        buildList {
            if (injuries.any { db.injuryDao().openPhaseDecisions(it.id).isNotEmpty() }) add(proposal(PHASE_DECISION, 1))
            if (cycle != null && db.injuryDao().openRecoveryPhase(cycle.id) != null) add(proposal(RECOVERY_PHASE, 2))
            if (db.testDao().openTrainingMaxProposals().isNotEmpty()) add(proposal(TRAINING_MAX_REVISION, 3))
            if (cycle != null && db.planDao().openProposal(cycle.id) != null) add(proposal(PLAN_VERSION, 4))
            if (db.injuryDao().openAccessoryProposals().isNotEmpty()) add(proposal(ACCESSORY_PROGRESS, 5))
            if (macrocycle != null && db.macrocycleDao().openRevision(macrocycle.id) != null) {
                add(proposal(MACROCYCLE_REVISION, 6))
            }
        }

    private fun proposal(
        kind: String,
        priority: Int,
    ) = OpenProposal(kind, priority)

    /** Aktivan lakat sa unosom bola od 4 naviše u poslednja tri dana (Sistem 13.4: 4-5 oprez, preko 5 previše). */
    private suspend fun elbowWarning(
        elbow: InjuryStateEntity?,
        on: LocalDate,
    ): Boolean {
        if (elbow?.status != InjuryStatus.ACTIVE) return false
        val worst = db.todayDao().maxPainScore(BodyRegion.ELBOW, on.minusDays(2), on) ?: return false
        return worst >= ELBOW_WARNING_SCORE
    }

    /** Izmene današnjeg dana po razlogu; razlozi se ne ponavljaju, a `sets` zbraja uklonjene serije. */
    private suspend fun adjustmentsOf(
        planDay: PlanDayEntity?,
        session: SessionEntity?,
    ): List<TodayAdjustment> {
        val rows =
            buildList {
                planDay?.let { addAll(db.sessionDao().adjustmentsOfDay(it.id)) }
                session?.let { addAll(db.sessionDao().adjustmentsOfSession(it.id)) }
            }
        return rows.distinctBy { it.id }.groupBy { it.reasonCode }.map { (reason, group) ->
            val removed = group.sumOf(::removedSets)
            TodayAdjustment(reason, if (removed > 0) mapOf(SETS_ARG to removed.toString()) else emptyMap())
        }
    }

    private fun removedSets(row: PlanAdjustmentEntity): Int {
        val before = row.beforeDose()?.sets ?: return 0
        val after = row.afterDose()?.sets ?: return 0
        return (before - after).coerceAtLeast(0)
    }

    private suspend fun postWorkoutDone(session: SessionEntity): Boolean =
        session.sessionRpe != null ||
            db.injuryDao().painLogsForSession(session.id).any { it.moment == PainMoment.POSLE }

    private suspend fun testBatteryLocked(cycle: CycleEntity): Boolean {
        val id = if (cycle.status == CycleStatus.RETESTING) cycle.retestBatteryId else cycle.initialBatteryId
        return batteryLocked(id)
    }

    private suspend fun retestBatteryLocked(cycle: CycleEntity): Boolean = batteryLocked(cycle.retestBatteryId)

    private suspend fun retestDue(
        cycle: CycleEntity,
        kind: WeekKind?,
        on: LocalDate,
    ): Boolean {
        if (cycle.status !in RETEST_STATES) return false
        if (kind == WeekKind.RETEST) return true
        if (on < cycle.plannedEndDate.minusDays(6)) return false
        val retest = db.planDao().currentPlanWeeks(cycle.id).lastOrNull { it.weekKind == WeekKind.RETEST }
        return retest != null && on >= retest.startDate
    }

    private suspend fun batteryLocked(id: Long?): Boolean =
        id != null && db.testDao().battery(id)?.status == TestBatteryStatus.LOCKED

    private suspend fun nextDay(
        cycle: CycleEntity,
        after: LocalDate,
        types: List<DayType>,
    ): LocalDate? = db.todayDao().nextDayOfType(cycle.id, after, types.map { it.code })

    private fun todayCycle(
        cycle: CycleEntity,
        planDay: PlanDayEntity?,
        weekKind: WeekKind?,
    ) = TodayCycle(
        id = cycle.id,
        goal = cycle.goal,
        templateId = cycle.templateId,
        status = cycle.status,
        sequenceNo = cycle.sequenceNo,
        developmentWeeks = cycle.developmentWeeks,
        weekIndex = planDay?.weekIndex,
        weekKind = weekKind,
        startDate = cycle.startDate,
        plannedStartDate = cycle.plannedStartDate,
        plannedEndDate = cycle.endDate ?: cycle.plannedEndDate,
    )

    private companion object {
        const val PHASE_DECISION = "phase_decision"
        const val RECOVERY_PHASE = "recovery_phase"
        const val TRAINING_MAX_REVISION = "training_max_revision"
        const val PLAN_VERSION = "plan_version"
        const val ACCESSORY_PROGRESS = "accessory_progress"
        const val MACROCYCLE_REVISION = "macrocycle_revision"
        const val ELBOW_WARNING_SCORE = 4
        const val SETS_ARG = "sets"
        val TRAINING_TYPES = listOf(DayType.UPPER, DayType.NOGE, DayType.TEST)
        val RETEST_STATES =
            setOf(
                CycleStatus.TRAINING,
                CycleStatus.DELOAD,
                CycleStatus.TAPER,
                CycleStatus.RETESTING,
                CycleStatus.BRIDGE,
            )
    }
}
