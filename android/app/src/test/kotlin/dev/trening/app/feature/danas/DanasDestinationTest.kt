package dev.trening.app.feature.danas

import dev.trening.app.feature.backup.Backup
import dev.trening.app.feature.evaluacija.Evaluacija
import dev.trening.app.feature.lakat.Lakat
import dev.trening.app.feature.lakat.LakatBol
import dev.trening.app.feature.plan.PlanDay
import dev.trening.app.feature.wizard.Wizard
import dev.trening.app.nav.TopLevelTab
import dev.trening.data.repo.TodayView
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.PainMoment
import dev.trening.engine.today.BannerKind
import dev.trening.engine.today.NextAction
import dev.trening.engine.today.NextActionArgs
import dev.trening.engine.today.NextActionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class DanasDestinationTest {
    private val today = LocalDate.of(2026, 11, 16)

    private fun view(
        nextTestDate: LocalDate? = null,
        evaluationCycleId: Long? = null,
        openPlanVersionId: Long? = null,
    ) = TodayView(
        date = today,
        cycle = null,
        day = null,
        adjustments = emptyList(),
        nextTrainingDate = null,
        nextTestDate = nextTestDate,
        evaluationCycleId = evaluationCycleId,
        macrocyclePlannedEnd = null,
        openPlanVersionId = openPlanVersionId,
    )

    private fun destination(
        kind: NextActionKind,
        args: Map<String, String> = emptyMap(),
        view: TodayView = view(),
    ) = actionDestination(NextAction(kind, args), view)

    @Test
    fun `predlozi faze lakta vode na Lakat, oporavak i predlog plana na list, ostali na Plan`() {
        fun proposal(
            kind: String,
            view: TodayView = view(),
        ) = destination(NextActionKind.CONFIRM_PROPOSAL, mapOf(NextActionArgs.PROPOSAL_KIND to kind), view)

        assertEquals(DanasDestination.Revision(9), proposal("plan_version", view(openPlanVersionId = 9)))
        assertEquals(DanasDestination.Tab(TopLevelTab.PLAN), proposal("plan_version"))
        assertEquals(DanasDestination.Route(Lakat), proposal("phase_decision"))
        assertEquals(DanasDestination.Route(Lakat), proposal("recovery_phase"))
        // reaktivni deload (T076) je faza oporavka uz reviziju plana: list "Potvrdi promenu"
        assertEquals(DanasDestination.Revision(9), proposal("recovery_phase", view(openPlanVersionId = 9)))
        assertEquals(DanasDestination.Revision(9), proposal("training_max_revision", view(openPlanVersionId = 9)))
        listOf("training_max_revision", "accessory_progress", "macrocycle_revision").forEach {
            assertEquals(DanasDestination.Tab(TopLevelTab.PLAN), proposal(it))
        }
    }

    @Test
    fun `jutarnji unos otvara skalu za prvi nedostajući datum treninga`() {
        val first = today.minusDays(2)
        val dates = mapOf(NextActionArgs.DATES to "$first,${today.minusDays(1)}")
        assertEquals(
            DanasDestination.Route(LakatBol(first, PainMoment.SUTRADAN)),
            destination(NextActionKind.MORNING_PAIN_LOG, dates),
        )
    }

    @Test
    fun `nepoznat korak nacrta pada na prvi korak`() {
        assertEquals(
            DanasDestination.Route(Wizard("goals")),
            destination(NextActionKind.CONTINUE_SETUP, mapOf(NextActionArgs.STEP to "nepostojeci")),
        )
        assertEquals(DanasDestination.Route(Wizard("goals")), destination(NextActionKind.CONTINUE_SETUP))
        assertEquals(
            DanasDestination.Route(Wizard("horizon")),
            destination(NextActionKind.CONTINUE_SETUP, mapOf(NextActionArgs.STEP to "horizon")),
        )
    }

    @Test
    fun `retest i evaluacija bez ciklusa vode na Plan`() {
        val retest = mapOf(NextActionArgs.MODE to NextActionArgs.MODE_RETEST)
        val evaluation = mapOf(NextActionArgs.MODE to NextActionArgs.MODE_EVALUATION)

        assertEquals(DanasDestination.Tab(TopLevelTab.PLAN), destination(NextActionKind.RETEST_OR_EVALUATION, retest))
        assertEquals(
            DanasDestination.Tab(TopLevelTab.PLAN),
            destination(NextActionKind.RETEST_OR_EVALUATION, evaluation),
        )
        assertEquals(
            DanasDestination.Route(Evaluacija(7)),
            destination(NextActionKind.RETEST_OR_EVALUATION, evaluation, view(evaluationCycleId = 7)),
        )
    }

    @Test
    fun `baneri vode na ekran koji resava upozorenje`() {
        val view = view()
        assertEquals(DanasDestination.Route(Backup), bannerDestination(BannerKind.BACKUP_FAILED, view))
        assertEquals(DanasDestination.Route(Backup), bannerDestination(BannerKind.BACKUP_OVERDUE, view))
        assertEquals(DanasDestination.Route(Lakat), bannerDestination(BannerKind.ELBOW_WARNING, view))
        assertEquals(
            DanasDestination.Route(PlanDay(today.toString(), 0)),
            bannerDestination(BannerKind.PLAN_CHANGED, view),
        )
    }

    @Test
    fun `preostalo vreme ciklusa se zaokruzuje naviše na nedelje`() {
        assertEquals("1 nedelja", DanasText.remaining(today, today.plusDays(1)))
        assertEquals("1 nedelja", DanasText.remaining(today, today.plusDays(7)))
        assertEquals("2 nedelje", DanasText.remaining(today, today.plusDays(8)))
        assertEquals("5 nedelja", DanasText.remaining(today, today.plusWeeks(5)))
        assertNull(DanasText.remaining(today, today))
        assertNull(DanasText.remaining(today, today.minusDays(3)))
    }

    @Test
    fun `broj nedelja ciklusa postoji samo kad tekuca nedelja staje u njega`() {
        val end = today.plusWeeks(6).minusDays(1)
        assertEquals(6, DanasText.cycleWeeks(today, end, 1))
        assertEquals(6, DanasText.cycleWeeks(today, end, 6))
        assertEquals(7, DanasText.cycleWeeks(today, end.plusDays(1), 3))
        assertNull(DanasText.cycleWeeks(today, end, 7))
        assertNull(DanasText.cycleWeeks(today, end, null))
    }

    @Test
    fun `svaka faza ciklusa ima tekst`() {
        assertEquals(
            CycleStatus.entries.size,
            CycleStatus.entries
                .map(DanasText::phase)
                .toSet()
                .size,
        )
    }
}
