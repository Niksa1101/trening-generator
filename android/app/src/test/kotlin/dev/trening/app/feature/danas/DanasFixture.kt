package dev.trening.app.feature.danas

import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.EntityMarkers
import dev.trening.data.db.entity.InjuryStateEntity
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.data.db.entity.PainLogEntity
import dev.trening.data.db.entity.PlanAdjustmentEntity
import dev.trening.data.db.entity.PlanBlockEntity
import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.PlanVersionEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.entity.ReadinessLogEntity
import dev.trening.data.db.entity.RuleConfigEntity
import dev.trening.data.db.entity.SafetyEventEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.WizardDraftEntity
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.AdjustmentScope
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.Goal
import dev.trening.engine.model.InjuryActivationSource
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PlanVersionKind
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.Side
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.WizardStep
import java.time.Instant
import java.time.LocalDate

/**
 * Svet za testove "Danas" iz stanja baze: makrociklus, ciklus, potvrđen plan sa jednim važećim danom na [today] i
 * pomoćne funkcije za činjenice koje pojedina pravila D101 traže (sesija, check-in, predlog, povreda...).
 */
internal class DanasFixture(
    private val db: TreningDatabase,
) {
    private val now = Instant.parse("2026-11-16T07:00:00Z")
    private var rule = 0L
    var macrocycle = 0L
        private set
    var revision = 0L
        private set
    var cycle = 0L
        private set
    var version = 0L
        private set
    var week = 0L
        private set
    var day = 0L
        private set

    /** Aktivan makrociklus i ciklus sa potvrđenim planom; dan [today] je tipa [dayType] u nedelji [weekKind]. */
    suspend fun world(
        macrocycleStatus: MacrocycleStatus = MacrocycleStatus.ACTIVE,
        cycleStatus: CycleStatus = CycleStatus.TRAINING,
        dayType: DayType = DayType.UPPER,
        weekKind: WeekKind = WeekKind.TRENING,
        plannedEnd: LocalDate = today.plusWeeks(5),
    ) {
        rule = db.profileDao().insertRuleConfig(RuleConfigEntity(configHash = "fixture", createdAt = now))
        macrocycle =
            db.macrocycleDao().insertMacrocycle(
                MacrocycleEntity(
                    status = macrocycleStatus,
                    horizonWeeks = 26,
                    startDate = today,
                    targetEndDate = today.plusWeeks(26),
                    activeMarker = EntityMarkers.activeMacrocycle(macrocycleStatus),
                    createdAt = now,
                ),
            )
        revision =
            db.macrocycleDao().insertMacrocycleRevision(
                macrocycleRevision(revisionNo = 1, status = DecisionStatus.CONFIRMED),
            )
        cycle =
            db.cycleDao().insertCycle(
                CycleEntity(
                    macrocycleId = macrocycle,
                    macrocycleRevisionId = revision,
                    sequenceNo = 1,
                    goal = Goal.MAX,
                    templateId = TemplateId.ZIMSKI,
                    templateVersion = "fixture_v1",
                    status = cycleStatus,
                    developmentWeeks = 6,
                    plannedStartDate = today,
                    plannedEndDate = plannedEnd,
                    startDate = today,
                    planMarker = EntityMarkers.planCycle(cycleStatus),
                    activeMarker = EntityMarkers.activeCycle(cycleStatus),
                    createdAt = now,
                ),
            )
        version =
            db.planDao().insertPlanVersion(
                planVersion(revisionNo = 1, status = DecisionStatus.CONFIRMED, basedOn = 1),
            )
        week =
            db.planDao().insertPlanWeek(
                PlanWeekEntity(
                    planVersionId = version,
                    cycleId = cycle,
                    weekIndex = 1,
                    weekKind = weekKind,
                    startDate = today,
                    endDate = today.plusDays(6),
                ),
            )
        day = addDay(today, dayType)
    }

    suspend fun addDay(
        date: LocalDate,
        type: DayType,
    ): Long {
        val id =
            db.planDao().insertPlanDay(
                PlanDayEntity(
                    cycleId = cycle,
                    planVersionId = version,
                    planWeekId = week,
                    date = date,
                    weekIndex = 1,
                    dayType = type,
                    dayRole =
                        when (type) {
                            DayType.ODMOR -> TrainingDayRole.REST
                            DayType.TEST -> TrainingDayRole.TEST
                            else -> TrainingDayRole.PERFORMANCE
                        },
                    title = if (type == DayType.ODMOR) "Odmor" else "Gornji deo tela",
                ),
            )
        db.planDao().activateDaysOfVersion(version)
        return id
    }

    /** [count] vežbi u jednom bloku današnjeg dana (kratak spisak na kartici dana). */
    suspend fun exercises(count: Int) {
        val block =
            db.planDao().insertPlanBlock(
                PlanBlockEntity(
                    planDayId = day,
                    position = 0,
                    kind = BlockKind.RAVNE,
                    sets = 3,
                    restKind = RestKind.FIKSNA,
                    restSec = 90,
                ),
            )
        repeat(count) { index ->
            db.planDao().insertPlanItem(
                PlanItemEntity(planBlockId = block, position = index, exerciseCode = "sklek", reps = 10 + index),
            )
        }
    }

    suspend fun session(
        status: SessionStatus,
        date: LocalDate = today,
    ): SessionEntity {
        val id =
            db.sessionDao().insertSession(
                SessionEntity(
                    cycleId = cycle,
                    localDate = date,
                    planDayId = day,
                    status = status,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        return checkNotNull(db.sessionDao().session(id))
    }

    suspend fun checkIn(date: LocalDate = today) {
        db.sessionDao().insertReadinessLog(
            ReadinessLogEntity(
                localDate = date,
                status = ReadinessStatus.GREEN,
                inputCompletenessPct = 100,
                engineVersion = "fixture",
                ruleConfigId = rule,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    suspend fun safetyEvent() {
        db.injuryDao().insertSafetyEvent(
            SafetyEventEntity(
                occurredAt = now,
                localDate = today,
                symptomsJson = "[\"sharp_pain\"]",
                action = SafetyAction.STOP_AFFECTED,
                adviceCode = "advice_stop_affected",
            ),
        )
    }

    suspend fun injury(status: InjuryStatus = InjuryStatus.ACTIVE): Long =
        db.injuryDao().insertInjuryState(
            InjuryStateEntity(
                region = BodyRegion.ELBOW,
                status = status,
                activationSource = InjuryActivationSource.REPORT_PROBLEM,
                activatedOn = today,
                activatedAt = now,
                createdAt = now,
                updatedAt = now,
            ),
        )

    suspend fun painLog(
        date: LocalDate,
        moment: PainMoment,
        score: Int,
        injuryId: Long,
    ) {
        db.injuryDao().insertPainLog(
            PainLogEntity(
                referenceDate = date,
                moment = moment,
                region = BodyRegion.ELBOW,
                side = Side.DESNI,
                location = PainLocation.SPOLJA,
                score = score,
                injuryStateId = injuryId,
                loggedAt = now,
                updatedAt = now,
            ),
        )
    }

    /** Otvoren predlog plana za aktivan ciklus; [basedOn] je `cycle.version` u trenutku računanja. */
    suspend fun planProposal(basedOn: Int = 1): Long =
        db.planDao().insertPlanVersion(planVersion(revisionNo = 2, status = DecisionStatus.PROPOSED, basedOn = basedOn))

    suspend fun wizardDraft(step: WizardStep) {
        db.profileDao().insertWizardDraft(
            WizardDraftEntity(step = step, completionKey = "draft-1", startedAt = now, updatedAt = now),
        )
    }

    suspend fun adjustment(
        reason: ReasonCode,
        session: SessionEntity,
    ) {
        db.sessionDao().insertPlanAdjustment(
            PlanAdjustmentEntity(
                sessionId = session.id,
                scope = AdjustmentScope.SESSION,
                action = AdjustmentAction.REDUCE_SETS,
                reasonCode = reason,
                source = ChangeSource.ENGINE,
                createdAt = now,
            ),
        )
    }

    private fun macrocycleRevision(
        revisionNo: Int,
        status: DecisionStatus,
    ) = MacrocycleRevisionEntity(
        macrocycleId = macrocycle,
        revisionNo = revisionNo,
        status = status,
        reasonCode = ReasonCode.INITIAL_PLAN,
        source = ChangeSource.ENGINE,
        priorityMaxPct = 100,
        priorityIzdrzljivostPct = 0,
        priorityIzgledPct = 0,
        horizonWeeks = 26,
        plannedEndDate = today.plusWeeks(26),
        plannedCyclesJson = "[]",
        explanation = "Fixture",
        engineVersion = "fixture",
        ruleConfigId = rule,
        inputsJson = "{}",
        inputsHash = "a".repeat(HASH_LENGTH),
        basedOnVersion = 1,
        openMarker = EntityMarkers.openProposal(status),
        proposedAt = now,
    )

    private fun planVersion(
        revisionNo: Int,
        status: DecisionStatus,
        basedOn: Int,
    ) = PlanVersionEntity(
        cycleId = cycle,
        revisionNo = revisionNo,
        kind = if (revisionNo == 1) PlanVersionKind.BASELINE else PlanVersionKind.REVISION,
        status = status,
        effectiveFrom = today,
        reasonCode = ReasonCode.INITIAL_PLAN,
        source = ChangeSource.ENGINE,
        engineVersion = "fixture",
        templateVersion = "fixture_v1",
        ruleConfigId = rule,
        inputsJson = "{}",
        inputsHash = "a".repeat(HASH_LENGTH),
        outputHash = "b".repeat(HASH_LENGTH),
        basedOnVersion = basedOn,
        proposedAt = now,
    )

    companion object {
        val today: LocalDate = LocalDate.of(2026, 11, 16)
        private const val HASH_LENGTH = 64
    }
}
