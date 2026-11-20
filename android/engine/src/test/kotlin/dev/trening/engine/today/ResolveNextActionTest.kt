package dev.trening.engine.today

import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.WizardStep
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class ResolveNextActionTest {
    private val on = LocalDate.of(2026, 11, 17)

    /** Zdrav aktivan plan: trening danas, nista otvoreno; testovi menjaju samo ono sto ih zanima. */
    private val base =
        TodaySnapshot(
            macrocycleStatus = MacrocycleStatus.ACTIVE,
            cycleStatus = CycleStatus.TRAINING,
            todayDayType = DayType.UPPER,
            lastBackupSuccess = on.minusDays(1),
        )

    private fun kind(s: TodaySnapshot) = resolveNextAction(s, on).kind

    private fun args(s: TodaySnapshot) = resolveNextAction(s, on).args

    private fun banners(s: TodaySnapshot) = resolveNextAction(s, on).banners

    // --- po jedno pravilo (D101 1-12) ---

    @Test
    fun `pravilo 1 nerazresen bezbednosni dogadjaj`() {
        assertEquals(NextActionKind.SAFETY_INSTRUCTIONS, kind(base.copy(unresolvedSafetyEvent = true)))
        assertEquals(emptyMap<String, String>(), args(base.copy(unresolvedSafetyEvent = true)))
    }

    @Test
    fun `pravilo 2 procena povrede ili ciklusa`() {
        assertEquals(NextActionKind.ASSESSMENT_REQUIRED, kind(base.copy(assessmentRequired = true)))
        assertEquals(
            NextActionKind.ASSESSMENT_REQUIRED,
            kind(base.copy(cycleStatus = CycleStatus.ASSESSMENT_REQUIRED)),
        )
    }

    @Test
    fun `pravilo 3 nema makrociklusa vodi na prvi korak`() {
        val statuses =
            listOf<MacrocycleStatus?>(
                null,
                MacrocycleStatus.DRAFT,
                MacrocycleStatus.COMPLETED,
                MacrocycleStatus.ARCHIVED,
            )
        for (m in statuses) {
            val s = base.copy(macrocycleStatus = m)
            assertEquals(NextActionKind.CONTINUE_SETUP, kind(s))
            assertEquals(mapOf(NextActionArgs.STEP to "goals"), args(s))
        }
    }

    @Test
    fun `pravilo 3 nacrt wizarda vodi na njegov korak, i uz aktivan makrociklus`() {
        val s = base.copy(wizardStep = WizardStep.BACKUP)
        assertEquals(NextActionKind.CONTINUE_SETUP, kind(s))
        assertEquals(mapOf(NextActionArgs.STEP to "backup"), args(s))
    }

    @Test
    fun `pravilo 4 sesija u toku`() {
        assertEquals(NextActionKind.CONTINUE_SESSION, kind(base.copy(todaySessionStatus = SessionStatus.IN_PROGRESS)))
    }

    @Test
    fun `pravilo 5 otvoren predlog, jedan sa najmanjim prioritetom`() {
        val s =
            base.copy(
                openProposals =
                    listOf(
                        OpenProposal("plan_version", 4),
                        OpenProposal("training_max_revision", 3),
                        OpenProposal("accessory_progress", 5),
                    ),
            )
        assertEquals(NextActionKind.CONFIRM_PROPOSAL, kind(s))
        assertEquals(
            mapOf(NextActionArgs.PROPOSAL_KIND to "training_max_revision", NextActionArgs.PRIORITY to "3"),
            args(s),
        )
    }

    @Test
    fun `pravilo 5 isti prioritet se razresava po vrsti, ne po redosledu liste`() {
        val a = OpenProposal("b_kind", 2)
        val b = OpenProposal("a_kind", 2)
        assertEquals(args(base.copy(openProposals = listOf(a, b))), args(base.copy(openProposals = listOf(b, a))))
        assertEquals("a_kind", args(base.copy(openProposals = listOf(a, b)))[NextActionArgs.PROPOSAL_KIND])
    }

    @Test
    fun `pravilo 6 lakat rezim bez jutarnjeg bol loga (AT12)`() {
        val s = base.copy(elbowMode = true, missingMorningPainDates = listOf(on.minusDays(1)))
        assertEquals(NextActionKind.MORNING_PAIN_LOG, kind(s))
        assertEquals(mapOf(NextActionArgs.DATES to "2026-11-16"), args(s))
    }

    @Test
    fun `pravilo 6 datumi su sortirani i samo juce i prekjuce`() {
        val s =
            base.copy(
                elbowMode = true,
                missingMorningPainDates =
                    listOf(on.minusDays(1), on.minusDays(3), on, on.minusDays(2), on.minusDays(1), on.plusDays(1)),
            )
        assertEquals(mapOf(NextActionArgs.DATES to "2026-11-15,2026-11-16"), args(s))
    }

    @Test
    fun `pravilo 6 ne vazi bez lakat rezima ili bez relevantnog datuma`() {
        assertEquals(NextActionKind.READINESS_CHECK, kind(base.copy(missingMorningPainDates = listOf(on.minusDays(1)))))
        val old = base.copy(elbowMode = true, missingMorningPainDates = listOf(on.minusDays(5), on))
        assertEquals(NextActionKind.READINESS_CHECK, kind(old))
    }

    @Test
    fun `pravilo 7 check-in pre treninga i pre testa`() {
        for (d in listOf(DayType.UPPER, DayType.NOGE, DayType.TEST)) {
            val s = base.copy(todayDayType = d)
            assertEquals(NextActionKind.READINESS_CHECK, kind(s))
            assertEquals(mapOf(NextActionArgs.DAY_TYPE to d.code), args(s))
        }
    }

    @Test
    fun `pravilo 7 vazi i kad je sesija vec planirana, spremna ili prilagodjena`() {
        for (st in listOf(SessionStatus.PLANNED, SessionStatus.READY, SessionStatus.ADJUSTED)) {
            assertEquals(NextActionKind.READINESS_CHECK, kind(base.copy(todaySessionStatus = st)))
        }
    }

    @Test
    fun `pravilo 8 dan testa sa check-inom`() {
        val s = base.copy(todayDayType = DayType.TEST, checkInDone = true)
        assertEquals(NextActionKind.TEST, kind(s))
        assertEquals(mapOf(NextActionArgs.DAY_TYPE to "test"), args(s))
        assertEquals(NextActionKind.TEST, kind(s.copy(cycleStatus = CycleStatus.CALIBRATING)))
    }

    @Test
    fun `pravilo 9 pocni trening`() {
        for (d in listOf(DayType.UPPER, DayType.NOGE)) {
            val s = base.copy(todayDayType = d, checkInDone = true, todaySessionStatus = SessionStatus.READY)
            assertEquals(NextActionKind.START_SESSION, kind(s))
            assertEquals(mapOf(NextActionArgs.DAY_TYPE to d.code), args(s))
        }
    }

    @Test
    fun `pravilo 10 unos posle treninga za zavrsenu ili delimicnu sesiju`() {
        for (st in listOf(SessionStatus.COMPLETED, SessionStatus.PARTIAL)) {
            assertEquals(NextActionKind.POST_WORKOUT, kind(base.copy(todaySessionStatus = st, checkInDone = true)))
        }
        // zavrsena test sesija takodje
        val test = base.copy(todayDayType = DayType.TEST, todaySessionStatus = SessionStatus.COMPLETED)
        assertEquals(NextActionKind.POST_WORKOUT, kind(test))
    }

    @Test
    fun `pravilo 11 retest ili evaluacija`() {
        val rest = base.copy(todayDayType = DayType.ODMOR)
        val retest = rest.copy(retestReady = true)
        assertEquals(NextActionKind.RETEST_OR_EVALUATION, kind(retest))
        assertEquals(mapOf(NextActionArgs.MODE to "retest"), args(retest))
        val evaluations =
            listOf(
                rest.copy(cycleEndPending = true),
                rest.copy(cycleStatus = CycleStatus.COMPLETED),
                rest.copy(macrocycleStatus = MacrocycleStatus.REVIEW),
            )
        for (s in evaluations) {
            assertEquals(NextActionKind.RETEST_OR_EVALUATION, kind(s))
            assertEquals(mapOf(NextActionArgs.MODE to "evaluation"), args(s))
        }
    }

    @Test
    fun `pravilo 12 odmor i sledeci trening`() {
        val s = base.copy(todayDayType = DayType.ODMOR, nextTrainingDate = on.plusDays(2))
        assertEquals(NextActionKind.REST, kind(s))
        assertEquals(mapOf(NextActionArgs.NEXT_TRAINING to "2026-11-19"), args(s))
        assertEquals(emptyMap<String, String>(), args(s.copy(nextTrainingDate = null)))
    }

    @Test
    fun `pravilo 12 je i rezerva kad za danas nema plana ili je trening preskocen`() {
        assertEquals(NextActionKind.REST, kind(base.copy(todayDayType = null)))
        val skipped = base.copy(todaySessionStatus = SessionStatus.SKIPPED)
        assertEquals(NextActionKind.REST, kind(skipped))
        assertEquals(NextActionKind.REST, kind(skipped.copy(todayDayType = DayType.TEST)))
    }

    // --- prednost susednih pravila ---

    @Test
    fun `1 pobedjuje 2`() {
        assertEquals(
            NextActionKind.SAFETY_INSTRUCTIONS,
            kind(base.copy(unresolvedSafetyEvent = true, assessmentRequired = true)),
        )
    }

    @Test
    fun `2 pobedjuje 3`() {
        val s = base.copy(assessmentRequired = true, macrocycleStatus = null, wizardStep = WizardStep.GOALS)
        assertEquals(NextActionKind.ASSESSMENT_REQUIRED, kind(s))
    }

    @Test
    fun `3 pobedjuje 4`() {
        val s = base.copy(wizardStep = WizardStep.EQUIPMENT, todaySessionStatus = SessionStatus.IN_PROGRESS)
        assertEquals(NextActionKind.CONTINUE_SETUP, kind(s))
    }

    @Test
    fun `4 pobedjuje 5`() {
        val s = base.copy(todaySessionStatus = SessionStatus.IN_PROGRESS, openProposals = listOf(OpenProposal("x", 1)))
        assertEquals(NextActionKind.CONTINUE_SESSION, kind(s))
    }

    @Test
    fun `5 pobedjuje 6`() {
        val s =
            base.copy(
                openProposals = listOf(OpenProposal("x", 1)),
                elbowMode = true,
                missingMorningPainDates = listOf(on.minusDays(1)),
            )
        assertEquals(NextActionKind.CONFIRM_PROPOSAL, kind(s))
    }

    @Test
    fun `6 pobedjuje 7`() {
        val s = base.copy(elbowMode = true, missingMorningPainDates = listOf(on.minusDays(1)), checkInDone = false)
        assertEquals(NextActionKind.MORNING_PAIN_LOG, kind(s))
    }

    @Test
    fun `7 pobedjuje 8`() {
        assertEquals(NextActionKind.READINESS_CHECK, kind(base.copy(todayDayType = DayType.TEST, checkInDone = false)))
    }

    @Test
    fun `8 pobedjuje 9, dan testa nikad ne pocinje trening`() {
        val test = base.copy(todayDayType = DayType.TEST, checkInDone = true)
        val training = test.copy(todayDayType = DayType.UPPER)
        assertEquals(NextActionKind.TEST, kind(test))
        assertEquals(NextActionKind.START_SESSION, kind(training))
    }

    @Test
    fun `9 pobedjuje 10, zavrsena sesija ne nudi ponovni pocetak`() {
        val s = base.copy(checkInDone = true, todaySessionStatus = SessionStatus.COMPLETED)
        assertEquals(NextActionKind.POST_WORKOUT, kind(s))
        assertEquals(NextActionKind.START_SESSION, kind(s.copy(todaySessionStatus = null)))
    }

    @Test
    fun `10 pobedjuje 11`() {
        val s = base.copy(todaySessionStatus = SessionStatus.PARTIAL, retestReady = true, cycleEndPending = true)
        assertEquals(NextActionKind.POST_WORKOUT, kind(s))
    }

    @Test
    fun `unos posle treninga gotov, retest pobedjuje odmor`() {
        val s = base.copy(todaySessionStatus = SessionStatus.COMPLETED, postWorkoutDone = true, retestReady = true)
        assertEquals(NextActionKind.RETEST_OR_EVALUATION, kind(s))
        assertEquals(NextActionKind.REST, kind(s.copy(retestReady = false)))
    }

    @Test
    fun `11 pobedjuje 12`() {
        val s = base.copy(todayDayType = DayType.ODMOR, retestReady = true)
        assertEquals(NextActionKind.RETEST_OR_EVALUATION, kind(s))
    }

    // --- baneri ---

    @Test
    fun `bez uslova nema banera`() {
        assertEquals(emptyList<BannerKind>(), banners(base))
    }

    @Test
    fun `backup neuspeh, kasni backup, lakat i izmena dana su baneri u stalnom redosledu`() {
        val s =
            base.copy(
                backupFailed = true,
                lastBackupSuccess = on.minusDays(30),
                elbowWarning = true,
                planChangedToday = true,
            )
        assertEquals(
            listOf(
                BannerKind.BACKUP_FAILED,
                BannerKind.BACKUP_OVERDUE,
                BannerKind.ELBOW_WARNING,
                BannerKind.PLAN_CHANGED,
            ),
            banners(s),
        )
    }

    @Test
    fun `backup je kasni tek posle 14 dana ili nikad posle onboarding-a`() {
        fun bannersFor(last: LocalDate?) = banners(base.copy(lastBackupSuccess = last))
        assertEquals(emptyList<BannerKind>(), bannersFor(on.minusDays(14)))
        assertEquals(listOf(BannerKind.BACKUP_OVERDUE), bannersFor(on.minusDays(15)))
        assertEquals(listOf(BannerKind.BACKUP_OVERDUE), bannersFor(null))
        assertEquals(emptyList<BannerKind>(), bannersFor(on.plusDays(1)))
    }

    @Test
    fun `backup baner ceka kraj onboarding-a`() {
        assertEquals(emptyList<BannerKind>(), banners(TodaySnapshot(wizardStep = WizardStep.GOALS)))
        assertEquals(
            emptyList<BannerKind>(),
            banners(base.copy(wizardStep = WizardStep.BACKUP, lastBackupSuccess = null)),
        )
    }

    @Test
    fun `baneri nikad ne menjaju glavnu akciju`() {
        val snapshots =
            listOf(
                base.copy(unresolvedSafetyEvent = true),
                base.copy(assessmentRequired = true),
                base.copy(macrocycleStatus = null),
                base.copy(todaySessionStatus = SessionStatus.IN_PROGRESS),
                base.copy(openProposals = listOf(OpenProposal("x", 1))),
                base.copy(elbowMode = true, missingMorningPainDates = listOf(on.minusDays(1))),
                base,
                base.copy(todayDayType = DayType.TEST, checkInDone = true),
                base.copy(checkInDone = true),
                base.copy(todaySessionStatus = SessionStatus.COMPLETED),
                base.copy(todayDayType = DayType.ODMOR, retestReady = true),
                base.copy(todayDayType = DayType.ODMOR, nextTrainingDate = on.plusDays(1)),
            )
        for (s in snapshots) {
            val without = resolveNextAction(s, on)
            val loud =
                s.copy(
                    backupFailed = true,
                    lastBackupSuccess = null,
                    elbowWarning = true,
                    planChangedToday = true,
                )
            val with = resolveNextAction(loud, on)
            assertEquals(without.kind, with.kind)
            assertEquals(without.args, with.args)
        }
    }

    @Test
    fun `baneri su vidljivi i uz bezbednosno uputstvo`() {
        val s = base.copy(unresolvedSafetyEvent = true, backupFailed = true)
        assertEquals(listOf(BannerKind.BACKUP_FAILED), banners(s))
        assertTrue(banners(s).isNotEmpty())
    }

    @Test
    fun `deterministicno, isti ulaz daje isti izlaz`() {
        val s = base.copy(openProposals = listOf(OpenProposal("a", 2), OpenProposal("b", 1)), planChangedToday = true)
        assertEquals(resolveNextAction(s, on), resolveNextAction(s, on))
    }
}
