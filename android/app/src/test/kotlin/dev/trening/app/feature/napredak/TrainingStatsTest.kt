package dev.trening.app.feature.napredak

import dev.trening.data.progress.CycleVolume
import dev.trening.data.progress.FamilyDose
import dev.trening.data.progress.ProgressSnapshot
import dev.trening.data.progress.SessionCounts
import dev.trening.data.progress.WeekVolume
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.Goal
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.WeekKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class TrainingStatsTest {
    private val start = LocalDate.parse("2026-11-02")

    private fun week(
        adjusted: Int,
        actual: Int,
        sessions: SessionCounts,
        inProgress: Boolean = false,
    ) = WeekVolume(
        cycleId = 1,
        weekIndex = 1,
        weekKind = WeekKind.entries.first(),
        startDate = start,
        endDate = start.plusDays(6),
        baseline = mapOf(Pattern.VUCA to FamilyDose(sets = 20)),
        adjusted = mapOf(Pattern.VUCA to FamilyDose(sets = adjusted)),
        actual = mapOf(Pattern.VUCA to FamilyDose(sets = actual)),
        sessions = sessions,
        inProgress = inProgress,
    )

    private fun snapshot(vararg cycles: List<WeekVolume>) =
        ProgressSnapshot(
            tests = emptyList(),
            trainingMaxes = emptyList(),
            pain = emptyList(),
            tolerated = emptyList(),
            volume =
                cycles.mapIndexed { index, weeks ->
                    CycleVolume(
                        cycleId = index + 1L,
                        goal = Goal.entries.first(),
                        templateId = TemplateId.entries.first(),
                        status = CycleStatus.entries.first(),
                        sequenceNo = index + 1,
                        weeks = weeks,
                    )
                },
            accessories = emptyList(),
            priorities = emptyList(),
        )

    @Test
    fun zbiraTreningeSvihCiklusaAProcenatSamoZavrsenihNedelja() {
        val stats =
            trainingStats(
                snapshot(
                    listOf(
                        week(10, 2, SessionCounts(completed = 1), inProgress = true),
                        week(10, 9, SessionCounts(completed = 3, partial = 1)),
                    ),
                    listOf(
                        week(20, 11, SessionCounts(completed = 2, skipped = 2)),
                        week(0, 4, SessionCounts(partial = 1)),
                    ),
                ),
            )
        assertEquals(TrainingStats(completed = 6, partial = 2, skipped = 2, planPct = 66), stats)
    }

    @Test
    fun bezZavrseneNedeljeNemaProcenta() {
        val stats = trainingStats(snapshot(listOf(week(10, 5, SessionCounts(partial = 1), inProgress = true))))
        assertEquals(TrainingStats(completed = 0, partial = 1, skipped = 0, planPct = null), stats)
        assertEquals(TrainingStats(0, 0, 0, null), trainingStats(snapshot()))
    }
}
