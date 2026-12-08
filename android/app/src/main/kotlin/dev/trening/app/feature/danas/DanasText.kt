package dev.trening.app.feature.danas

import dev.trening.app.format.DateFormat
import dev.trening.app.format.DateStyle
import dev.trening.app.format.plural
import dev.trening.engine.model.CycleStatus
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Čiste funkcije teksta za karticu ciklusa (PRD F22: cilj, faza i očekivano trajanje). */
internal object DanasText {
    private const val DAYS_PER_WEEK = 7L

    /** Preostalo do kraja ciklusa u nedeljama, zaokruženo naviše ("3 nedelje"); `null` kad je kraj danas ili prošao. */
    fun remaining(
        today: LocalDate,
        plannedEnd: LocalDate,
    ): String? {
        val days = ChronoUnit.DAYS.between(today, plannedEnd)
        if (days <= 0) return null
        val weeks = ((days + DAYS_PER_WEEK - 1) / DAYS_PER_WEEK).toInt()
        return "$weeks ${plural(weeks, "nedelja", "nedelje", "nedelja")}"
    }

    fun shortDate(date: LocalDate): String = DateFormat.format(date, DateStyle.DAY_MONTH)

    /**
     * Ukupno nedelja ciklusa (od testa do retesta) za "nedelja X od Y"; `null` kad Y ne bi imao smisla
     * (nema plana za danas ili je plan prerastao planirani kraj).
     */
    fun cycleWeeks(
        start: LocalDate,
        plannedEnd: LocalDate,
        weekIndex: Int?,
    ): Int? {
        if (weekIndex == null || weekIndex <= 0) return null
        val weeks = ((ChronoUnit.DAYS.between(start, plannedEnd) + DAYS_PER_WEEK) / DAYS_PER_WEEK).toInt()
        return weeks.takeIf { weekIndex <= it }
    }

    fun phase(status: CycleStatus): PhaseKey =
        when (status) {
            CycleStatus.PROPOSED -> PhaseKey.PROPOSED
            CycleStatus.TESTING -> PhaseKey.TESTING
            CycleStatus.CALIBRATING -> PhaseKey.CALIBRATING
            CycleStatus.TRAINING -> PhaseKey.TRAINING
            CycleStatus.DELOAD -> PhaseKey.DELOAD
            CycleStatus.TAPER -> PhaseKey.TAPER
            CycleStatus.RETESTING -> PhaseKey.RETESTING
            CycleStatus.BRIDGE -> PhaseKey.BRIDGE
            CycleStatus.PAUSED -> PhaseKey.PAUSED
            CycleStatus.ASSESSMENT_REQUIRED -> PhaseKey.ASSESSMENT
            CycleStatus.COMPLETED -> PhaseKey.COMPLETED
            CycleStatus.ABORTED -> PhaseKey.ABORTED
            CycleStatus.DISCARDED -> PhaseKey.DISCARDED
        }
}

/** Faza ciklusa za prikaz; svaka ima svoj string (`danas_phase_*`). */
internal enum class PhaseKey {
    PROPOSED,
    TESTING,
    CALIBRATING,
    TRAINING,
    DELOAD,
    TAPER,
    RETESTING,
    BRIDGE,
    PAUSED,
    ASSESSMENT,
    COMPLETED,
    ABORTED,
    DISCARDED,
}
