package dev.trening.app.feature.danas

import dev.trening.app.feature.backup.Backup
import dev.trening.app.feature.checkin.CheckIn
import dev.trening.app.feature.checkin.PostWorkout
import dev.trening.app.feature.evaluacija.BridgeReview
import dev.trening.app.feature.evaluacija.Evaluacija
import dev.trening.app.feature.lakat.Lakat
import dev.trening.app.feature.lakat.LakatBol
import dev.trening.app.feature.lakat.PrijaviProblem
import dev.trening.app.feature.plan.PlanDay
import dev.trening.app.feature.retest.Retest
import dev.trening.app.feature.test.TestDan
import dev.trening.app.feature.trening.Trening
import dev.trening.app.feature.wizard.Wizard
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.TopLevelTab
import dev.trening.data.repo.TodayView
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.WizardStep
import dev.trening.engine.model.fromCode
import dev.trening.engine.today.BannerKind
import dev.trening.engine.today.NextAction
import dev.trening.engine.today.NextActionArgs
import dev.trening.engine.today.NextActionKind
import java.time.LocalDate
import java.time.format.DateTimeParseException

/** Kuda vodi dugme na "Danas": ruta ili tab donje trake. */
internal sealed interface DanasDestination {
    data class Route(
        val route: AppRoute,
    ) : DanasDestination

    data class Tab(
        val tab: TopLevelTab,
    ) : DanasDestination

    /** List "Potvrdi promenu" (T059) za otvoren predlog plana; ekran ga otvara sam, bez rute. */
    data class Revision(
        val planVersionId: Long,
    ) : DanasDestination
}

private const val PROPOSAL_PHASE_DECISION = "phase_decision"
private const val PROPOSAL_RECOVERY_PHASE = "recovery_phase"
private const val PROPOSAL_PLAN_VERSION = "plan_version"
private const val PROPOSAL_TRAINING_MAX = "training_max_revision"
private const val PROPOSAL_ACCESSORY_PROGRESS = "accessory_progress"

/**
 * Ekran za glavnu akciju (D101). Ekrani koji još ne postoje su placeholderi iz T016 pod istom rutom, pa se
 * ovde menja samo ruta kad ih tiket oblasti zameni (npr. bol u T080); predlog plana otvara list T059 na samom ekranu.
 */
internal fun actionDestination(
    action: NextAction,
    view: TodayView,
): DanasDestination {
    val today = view.date
    return when (action.kind) {
        NextActionKind.SAFETY_INSTRUCTIONS -> route(PrijaviProblem)
        NextActionKind.ASSESSMENT_REQUIRED -> route(Lakat)
        NextActionKind.CONTINUE_SETUP -> route(Wizard(step = setupStep(action)))
        NextActionKind.CONTINUE_SESSION, NextActionKind.START_SESSION -> route(Trening(today))
        NextActionKind.CONFIRM_PROPOSAL -> proposal(action.args[NextActionArgs.PROPOSAL_KIND], view)
        NextActionKind.MORNING_PAIN_LOG -> route(morningPainRoute(action.args[NextActionArgs.DATES]))
        NextActionKind.READINESS_CHECK -> route(CheckIn)
        NextActionKind.TEST ->
            if (action.args[NextActionArgs.MODE] == NextActionArgs.MODE_TEST_REVIEW) {
                route(TestDan(action.args[NextActionArgs.DATE] ?: today.toString(), review = true))
            } else {
                route(TestDan(today))
            }
        NextActionKind.POST_WORKOUT -> route(PostWorkout(today))
        NextActionKind.RETEST_OR_EVALUATION -> retestOrEvaluation(action, view)
        NextActionKind.REST -> DanasDestination.Tab(TopLevelTab.PLAN)
    }
}

/** Dugme banera vodi na ekran koji rešava upozorenje. */
internal fun bannerDestination(
    kind: BannerKind,
    view: TodayView,
): DanasDestination =
    when (kind) {
        BannerKind.BACKUP_FAILED, BannerKind.BACKUP_OVERDUE -> route(Backup)
        BannerKind.ELBOW_WARNING -> route(Lakat)
        BannerKind.PLAN_CHANGED -> route(PlanDay(view.date.toString(), view.cycle?.id ?: 0))
    }

private fun morningPainRoute(dates: String?): AppRoute =
    try {
        dates?.substringBefore(',')?.let { LakatBol(LocalDate.parse(it), PainMoment.SUTRADAN) } ?: Lakat
    } catch (_: DateTimeParseException) {
        Lakat
    }

private fun route(route: AppRoute): DanasDestination = DanasDestination.Route(route)

private fun setupStep(action: NextAction): String =
    action.args[NextActionArgs.STEP]?.takeIf { fromCode<WizardStep>(it) != null } ?: WizardStep.GOALS.code

private fun proposal(
    kind: String?,
    view: TodayView,
): DanasDestination =
    when (kind) {
        PROPOSAL_PHASE_DECISION -> route(Lakat)
        // Predlog faze oporavka dolazi uz reviziju plana (reaktivni deload, T076): list "Potvrdi promenu".
        PROPOSAL_RECOVERY_PHASE ->
            view.openPlanVersionId?.let { DanasDestination.Revision(it) } ?: route(Lakat)
        PROPOSAL_PLAN_VERSION, PROPOSAL_TRAINING_MAX, PROPOSAL_ACCESSORY_PROGRESS ->
            view.openPlanVersionId?.let { DanasDestination.Revision(it) } ?: DanasDestination.Tab(TopLevelTab.PLAN)
        else -> DanasDestination.Tab(TopLevelTab.PLAN)
    }

private fun retestOrEvaluation(
    action: NextAction,
    view: TodayView,
): DanasDestination {
    if (action.args[NextActionArgs.MODE] == NextActionArgs.MODE_BRIDGE) {
        return view.cycle?.let { route(BridgeReview(it.id)) } ?: DanasDestination.Tab(TopLevelTab.PLAN)
    }
    if (action.args[NextActionArgs.MODE] == NextActionArgs.MODE_RETEST) {
        return view.cycle?.let { route(Retest(it.id)) } ?: DanasDestination.Tab(TopLevelTab.PLAN)
    }
    return view.evaluationCycleId?.let { route(Evaluacija(it)) } ?: DanasDestination.Tab(TopLevelTab.PLAN)
}
