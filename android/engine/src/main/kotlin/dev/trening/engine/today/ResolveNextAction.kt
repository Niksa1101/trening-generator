package dev.trening.engine.today

import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.WizardStep
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Backup stariji od ovoliko dana (ili nikad posle onboarding-a) daje baner (TECH 7.5, AT34). */
const val BACKUP_OVERDUE_DAYS = 14L

/** Kljucevi argumenata u `NextAction.args` (tekst gradi `:app`, T036). */
object NextActionArgs {
    const val STEP = "step"
    const val DAY_TYPE = "dayType"
    const val DATE = "date"
    const val DATES = "dates"
    const val PROPOSAL_KIND = "proposalKind"
    const val PRIORITY = "priority"
    const val MODE = "mode"
    const val NEXT_TRAINING = "nextTrainingDate"

    const val MODE_BRIDGE = "bridge"
    const val MODE_RETEST = "retest"
    const val MODE_EVALUATION = "evaluation"
    const val MODE_TEST_REVIEW = "test_review"
}

/**
 * "Danas": jedna sledeca akcija, prvo pravilo koje vazi pobeduje (D101, pravila 1-12).
 * Cista funkcija nad cinjenicama; baneri nikad ne menjaju glavnu akciju.
 */
fun resolveNextAction(
    snapshot: TodaySnapshot,
    on: LocalDate,
): NextAction {
    val (kind, args) = mainAction(snapshot, on)
    return NextAction(kind, args, banners(snapshot, on))
}

private typealias Resolved = Pair<NextActionKind, Map<String, String>>

private fun act(
    kind: NextActionKind,
    vararg args: Pair<String, String>,
): Resolved = kind to args.toMap()

private val NOT_STARTED = setOf(SessionStatus.PLANNED, SessionStatus.READY, SessionStatus.ADJUSTED)
private val FINISHED = setOf(SessionStatus.COMPLETED, SessionStatus.PARTIAL)

private fun hasActiveMacrocycle(s: TodaySnapshot): Boolean =
    s.macrocycleStatus == MacrocycleStatus.ACTIVE || s.macrocycleStatus == MacrocycleStatus.REVIEW

private fun mainAction(
    s: TodaySnapshot,
    on: LocalDate,
): Resolved {
    val trainingDay = s.todayDayType == DayType.UPPER || s.todayDayType == DayType.NOGE
    val testDay = s.todayDayType == DayType.TEST
    // Dan jos nije zavrsen/preskocen: nema sesije ili je planirana/spremna/prilagodjena.
    val sessionOpen = s.todaySessionStatus == null || s.todaySessionStatus in NOT_STARTED
    val dayArg = s.todayDayType?.code.orEmpty()
    val missing = missingMorningDates(s, on)
    val proposal = s.openProposals.minWithOrNull(compareBy({ it.priority }, { it.kind }))

    return when {
        // 1: bezbednosni dogadjaj bez override-a
        s.unresolvedSafetyEvent -> act(NextActionKind.SAFETY_INSTRUCTIONS)
        // 2: procena (povreda ili ciklus)
        s.assessmentRequired || s.cycleStatus == CycleStatus.ASSESSMENT_REQUIRED ->
            act(NextActionKind.ASSESSMENT_REQUIRED)
        // 3: nema aktivnog makrociklusa ili postoji nacrt wizarda
        !hasActiveMacrocycle(s) || s.wizardStep != null ->
            act(NextActionKind.CONTINUE_SETUP, NextActionArgs.STEP to (s.wizardStep ?: WizardStep.GOALS).code)
        // 4: trening u toku
        s.todaySessionStatus == SessionStatus.IN_PROGRESS -> act(NextActionKind.CONTINUE_SESSION)
        // 5: otvoren predlog, prikazuje se jedan (najmanji prioritet)
        proposal != null ->
            act(
                NextActionKind.CONFIRM_PROPOSAL,
                NextActionArgs.PROPOSAL_KIND to proposal.kind,
                NextActionArgs.PRIORITY to proposal.priority.toString(),
            )
        // 6: lakat rezim, nedostaje jutarnji bol log (AT12)
        s.elbowMode && missing.isNotEmpty() ->
            act(NextActionKind.MORNING_PAIN_LOG, NextActionArgs.DATES to missing.joinToString(","))
        s.initialTestReviewDate != null ->
            act(
                NextActionKind.TEST,
                NextActionArgs.MODE to NextActionArgs.MODE_TEST_REVIEW,
                NextActionArgs.DATE to s.initialTestReviewDate.toString(),
            )
        s.initialTestScheduled && testDay && sessionOpen -> act(NextActionKind.TEST, NextActionArgs.DAY_TYPE to dayArg)
        // 7: check-in pre treninga ili testa
        (trainingDay || testDay) && sessionOpen && !s.checkInDone ->
            act(NextActionKind.READINESS_CHECK, NextActionArgs.DAY_TYPE to dayArg)
        // 8: test ili kalibracija
        testDay && sessionOpen -> act(NextActionKind.TEST, NextActionArgs.DAY_TYPE to dayArg)
        // 9: trening, check-in gotov, sesija nije pocela
        trainingDay && sessionOpen -> act(NextActionKind.START_SESSION, NextActionArgs.DAY_TYPE to dayArg)
        // 10: zavrsen ili delimican trening bez unosa posle treninga
        s.todaySessionStatus in FINISHED && !s.postWorkoutDone -> act(NextActionKind.POST_WORKOUT)
        s.bridgeReviewDue -> act(NextActionKind.RETEST_OR_EVALUATION, NextActionArgs.MODE to NextActionArgs.MODE_BRIDGE)
        // 11: kraj ciklusa
        s.retestReady -> act(NextActionKind.RETEST_OR_EVALUATION, NextActionArgs.MODE to NextActionArgs.MODE_RETEST)
        isCycleEnd(s) ->
            act(NextActionKind.RETEST_OR_EVALUATION, NextActionArgs.MODE to NextActionArgs.MODE_EVALUATION)
        // 12: odmor (i kad za danas nema plana) i sledeci trening
        else -> restAction(s)
    }
}

private fun isCycleEnd(s: TodaySnapshot): Boolean =
    s.cycleEndPending || s.cycleStatus == CycleStatus.COMPLETED || s.macrocycleStatus == MacrocycleStatus.REVIEW

private fun restAction(s: TodaySnapshot): Resolved =
    s.nextTrainingDate
        ?.let { act(NextActionKind.REST, NextActionArgs.NEXT_TRAINING to it.toString()) }
        ?: act(NextActionKind.REST)

/** Treninzi juce ili prekjuce (D101) bez `sutradan` loga, sortirano i bez duplikata. */
private fun missingMorningDates(
    s: TodaySnapshot,
    on: LocalDate,
): List<LocalDate> {
    val earliest = on.minusDays(2)
    return s.missingMorningPainDates
        .filter { !it.isBefore(earliest) && it.isBefore(on) }
        .distinct()
        .sorted()
}

private fun banners(
    s: TodaySnapshot,
    on: LocalDate,
): List<BannerKind> =
    buildList {
        if (s.backupFailed) add(BannerKind.BACKUP_FAILED)
        if (backupOverdue(s, on)) add(BannerKind.BACKUP_OVERDUE)
        if (s.elbowWarning) add(BannerKind.ELBOW_WARNING)
        if (s.planChangedToday) add(BannerKind.PLAN_CHANGED)
    }

/** Bez uspesnog backupa vise od 14 dana ili nikad posle onboarding-a (sam wizard jos nije gotov = bez banera). */
private fun backupOverdue(
    s: TodaySnapshot,
    on: LocalDate,
): Boolean {
    if (!hasActiveMacrocycle(s) || s.wizardStep != null) return false
    val last = s.lastBackupSuccess ?: return true
    return ChronoUnit.DAYS.between(last, on) > BACKUP_OVERDUE_DAYS
}
