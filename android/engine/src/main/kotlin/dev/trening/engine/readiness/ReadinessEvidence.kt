package dev.trening.engine.readiness

import dev.trening.engine.elbow.PainRule
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.rules.ReadinessRules
import dev.trening.engine.rules.RuleConfig
import java.time.LocalDate

private const val PERSONAL_BASELINE_MAX_DAYS = 14
private const val HEAVY_FATIGUE_DAYS = 3

internal fun CheckIn.isRed(): Boolean =
    unusualFatigue || functionLoss == FunctionLoss.SIGNIFICANT || newSymptoms.isNotEmpty()

internal fun CheckIn.verify(): CheckIn {
    if (sleepHours != null && sleepHours !in 0.0..24.0 ||
        listOfNotNull(sleepQuality, energy, fatigue, stress).any { it !in 1..5 } ||
        pain.any { it.score !in 0..PainRule.SCORE_MAX }
    ) {
        throw EngineException("invalid_input", "Unos spremnosti nije u dozvoljenom opsegu")
    }
    return this
}

internal fun CheckIn.systemicYellowSignals(rules: ReadinessRules): Int =
    listOf(
        sleepHours?.let { it < rules.sleepHoursYellowBelow } == true,
        energy?.let { it <= rules.energyYellowAtMost } == true,
        fatigue?.let { it >= rules.fatigueYellowAtLeast } == true,
        stress?.let { it >= rules.stressYellowAtLeast } == true,
    ).count { it }

internal fun elevatedRestingHeartRate(
    current: CheckIn,
    history: List<CheckIn>,
    rules: ReadinessRules,
): Boolean {
    val pulse = current.reliablePulse() ?: return false
    val first = history.minOfOrNull { it.date } ?: return false
    val end = first.plusDays(PERSONAL_BASELINE_MAX_DAYS.toLong())
    val readings = history.filter { it.date < end }.mapNotNull { it.reliablePulse() }
    return readings.size >= rules.personalBaselineMinDays && pulse > readings.max()
}

private fun CheckIn.reliablePulse(): Int? = restingHeartRate?.takeIf { restingHeartRateReliable && it > 0 }

internal fun comparableSessions(
    key: SessionComparisonKey?,
    sessions: List<SessionTolerance>,
    on: LocalDate,
    limit: Int,
): List<SessionTolerance> {
    if (key == null || key.templateVersion.isBlank() || key.templateDay <= 0 || key.movements.isEmpty()) {
        return emptyList()
    }
    return relevantSessions(sessions.filter { it.comparison == key }, on, limit)
}

internal fun relevantSessions(
    sessions: List<SessionTolerance>,
    on: LocalDate,
    limit: Int,
): List<SessionTolerance> =
    sessions
        .filter { it.date < on && !it.intentionallyModified }
        .sortedByDescending { it.date }
        .distinctBy { it.date }
        .take(limit)

internal fun SessionTolerance.confirmedPerformanceDrop(config: RuleConfig): Boolean =
    worseRir && performanceRatio?.let { it in 0.0..(1.0 - config.trend.performanceDropFraction) } == true

internal fun consecutiveFatigue(
    checkIns: List<CheckIn>,
    on: LocalDate,
    rules: ReadinessRules,
): Boolean {
    val byDate = checkIns.associateBy { it.date }
    val latest = if (on in byDate) on else on.minusDays(1)
    return (0 until HEAVY_FATIGUE_DAYS).all { offset ->
        val record = byDate[latest.minusDays(offset.toLong())]
        record?.unusualFatigue == true || record?.fatigue?.let { it in rules.fatigueYellowAtLeast..5 } == true
    }
}

internal fun currentlyPainfulRegions(current: CheckIn?): List<BodyRegion> =
    current
        ?.pain
        .orEmpty()
        .filter { it.score > 0 }
        .map { it.region }
        .distinct()

internal fun worseningPainRegions(
    current: CheckIn?,
    history: List<CheckIn>,
): List<BodyRegion> =
    current
        ?.pain
        .orEmpty()
        .filter { pain ->
            val previous =
                history.firstNotNullOfOrNull { entry ->
                    entry.pain.filter { it.region == pain.region && it.side == pain.side }.maxOfOrNull { it.score }
                }
            pain.score > PainRule.OK_MAX || previous?.let { pain.score - it >= PainRule.WORSE_ALL_DAY } == true
        }.map { it.region }
        .distinct()
