package dev.trening.app.format

import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.WizardStep
import dev.trening.engine.today.BannerKind
import dev.trening.engine.today.NextActionKind
import dev.trening.engine.today.OpenProposal
import dev.trening.engine.today.TodaySnapshot
import dev.trening.engine.today.resolveNextAction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class DateAndActionTextTest {
    @Test
    fun `datumi sr-Latn bez pomeranja zone`() {
        assertEquals("sreda, 11. novembar 2026.", DateFormat.format("2026-11-11", DateStyle.LONG))
        assertEquals("sreda, 11. novembar", DateFormat.format("2026-11-11", DateStyle.MEDIUM))
        assertEquals("pon 16. nov", DateFormat.format("2026-11-16", DateStyle.SHORT))
        assertEquals("pon 16. nov", DateFormat.format(LocalDate.of(2026, 11, 16), DateStyle.SHORT))
        assertEquals("16. nov", DateFormat.format("2026-11-16", DateStyle.DAY_MONTH))
        assertEquals("nedelja", DateFormat.format("2026-11-22", DateStyle.WEEKDAY))
        assertEquals("16. nov – 22. nov", DateFormat.range("2026-11-16", "2026-11-22"))
    }

    @Test
    fun `svi dani i meseci imaju naziv`() {
        var d = LocalDate.of(2026, 1, 1)
        val seen = mutableSetOf<String>()
        while (d.year == 2026) {
            for (style in DateStyle.entries) assertTrue(DateFormat.format(d, style).isNotBlank())
            seen += DateFormat.format(d, DateStyle.DAY_MONTH).substringAfter(' ')
            d = d.plusDays(1)
        }
        assertEquals(12, seen.size)
        assertEquals("čet 5. mar", DateFormat.format("2026-03-05", DateStyle.SHORT))
    }

    private val on = LocalDate.of(2026, 11, 16)
    private val base =
        TodaySnapshot(
            macrocycleStatus = MacrocycleStatus.ACTIVE,
            cycleStatus = CycleStatus.TRAINING,
            todayDayType = DayType.UPPER,
            checkInDone = true,
        )

    private fun resolved(snapshot: TodaySnapshot) = NextActionText.of(resolveNextAction(snapshot, on))

    @Test
    fun `svaka glavna akcija ima naslov i tekst dugmeta`() {
        val snapshots =
            listOf(
                base.copy(unresolvedSafetyEvent = true),
                base.copy(assessmentRequired = true),
                base.copy(macrocycleStatus = null),
                base.copy(wizardStep = WizardStep.EQUIPMENT),
                base.copy(todaySessionStatus = SessionStatus.IN_PROGRESS),
                base.copy(openProposals = listOf(OpenProposal("phase_decision", 3))),
                base.copy(elbowMode = true, missingMorningPainDates = listOf(LocalDate.of(2026, 11, 15))),
                base.copy(checkInDone = false),
                base.copy(todayDayType = DayType.TEST, checkInDone = false),
                base.copy(todayDayType = DayType.TEST),
                base,
                base.copy(todaySessionStatus = SessionStatus.COMPLETED),
                base.copy(todayDayType = DayType.ODMOR, retestReady = true),
                base.copy(todayDayType = DayType.ODMOR, cycleEndPending = true),
                base.copy(todayDayType = DayType.ODMOR, nextTrainingDate = LocalDate.of(2026, 11, 17)),
                base.copy(todayDayType = null),
            )
        val kinds = snapshots.map { resolveNextAction(it, on).kind }.toSet()
        assertEquals(NextActionKind.entries.toSet(), kinds, "primeri moraju pokriti sve vrste akcija")
        for (snapshot in snapshots) {
            val text = resolved(snapshot)
            assertTrue(text.title.isNotBlank() && text.cta.isNotBlank())
            assertFalse("null" in text.title + text.detail.orEmpty())
        }
    }

    @Test
    fun `retest i evaluacija se razlikuju po argumentu mode`() {
        val retest = resolved(base.copy(todayDayType = DayType.ODMOR, retestReady = true))
        val evaluation = resolved(base.copy(todayDayType = DayType.ODMOR, cycleEndPending = true))
        assertEquals("Vreme je za retest", retest.title)
        assertEquals("Kraj ciklusa: pregled", evaluation.title)
    }

    @Test
    fun `argumenti akcija ulaze u tekst`() {
        assertEquals("Sledeći korak: oprema.", resolved(base.copy(wizardStep = WizardStep.EQUIPMENT)).detail)
        assertEquals("Počni trening: gornji deo", resolved(base).title)
        assertEquals(
            "Proveri stanje pre testova",
            resolved(base.copy(todayDayType = DayType.TEST, checkInDone = false)).title,
        )
        val pain = base.copy(elbowMode = true, missingMorningPainDates = listOf(LocalDate.of(2026, 11, 15)))
        assertEquals("Nedostaje unos za: ned 15. nov.", resolved(pain).detail)
        val rest = base.copy(todayDayType = DayType.ODMOR, nextTrainingDate = LocalDate.of(2026, 11, 17))
        assertEquals("Sledeći trening: uto 17. nov.", resolved(rest).detail)
        assertEquals("Nema zakazanog treninga.", resolved(base.copy(todayDayType = null)).detail)
    }

    @Test
    fun `baneri imaju tekst`() {
        val all =
            base.copy(
                backupFailed = true,
                elbowWarning = true,
                planChangedToday = true,
                lastBackupSuccess = LocalDate.of(2026, 1, 1),
            )
        val action = resolveNextAction(all, on)
        assertEquals(BannerKind.entries, action.banners)
        val texts = NextActionText.banners(action)
        assertTrue(texts.all { it.message.isNotBlank() && !it.cta.isNullOrBlank() })
        assertTrue("14 dana" in NextActionText.banner(BannerKind.BACKUP_OVERDUE).message)
    }
}
