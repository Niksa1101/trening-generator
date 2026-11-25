package dev.trening.engine.trainingmax

import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.TmReason
import dev.trening.engine.model.WeekKind
import dev.trening.engine.readiness.PostWorkoutFacts
import dev.trening.engine.readiness.SessionTolerance
import dev.trening.engine.rules.RuleConfig
import kotlin.math.floor

/** RIR gap (actual minus target) and rep ratio refer to the same base, not to the whole workout. */
data class TrainingMaxEvidence(
    val session: SessionTolerance,
    val weekKind: WeekKind?,
    val readiness: ReadinessStatus?,
    val facts: PostWorkoutFacts,
    val rirGap: Int?,
)

data class TrainingMaxChange(
    val value: Int,
    val reason: TmReason,
)

fun maxTrainingMaxIncrease(
    current: Int,
    config: RuleConfig,
): Int =
    maxOf(
        floor(current * config.trainingMax.revisionMaxIncreaseFraction).toInt(),
        config.trainingMax.revisionMaxIncreaseReps,
    )

/** Use two out of three comparable training exposures. The latest must itself support the direction. */
fun proposeTrainingMaxRevision(
    current: Int,
    evidence: List<TrainingMaxEvidence>,
    config: RuleConfig,
): TrainingMaxChange? {
    if (current !in 1..500) return null
    val sorted = evidence.sortedByDescending { it.session.date }.distinctBy { it.session.date }
    val latest = sorted.firstOrNull() ?: return null
    val key = latest.session.comparison ?: return null
    if (latest.weekKind != WeekKind.TRENING || latest.session.intentionallyModified) return null
    // A deliberate recovery exposure breaks the trend, even if older standard exposures were comparable.
    val comparable =
        sorted
            .takeWhile { it.weekKind == WeekKind.TRENING }
            .filter { !it.session.intentionallyModified && it.session.comparison == key }
            .take(config.trend.windowSessions)
    val needed = config.trend.badSessionsInWindow.coerceAtLeast(2)
    if (latest.isPoor(config) && comparable.count { it.isPoor(config) } >= needed && current > 1) {
        val reduction = (current * config.trend.performanceDropFraction).toInt().coerceAtLeast(1)
        return TrainingMaxChange((current - reduction).coerceAtLeast(1), TmReason.TREND_DOWN)
    }
    if (
        latest.hasReserve() && comparable.count { it.hasReserve() } >= needed &&
        comparable.none { it.isPoor(config) } && current < 500
    ) {
        return TrainingMaxChange(
            (current + maxTrainingMaxIncrease(current, config)).coerceAtMost(500),
            TmReason.TREND_UP,
        )
    }
    return null
}

private fun TrainingMaxEvidence.hasReserve(): Boolean =
    readiness == ReadinessStatus.GREEN && facts.confirmedTolerated &&
        (rirGap ?: Int.MIN_VALUE) >= 2 && (session.performanceRatio ?: 0.0) >= 1.0

private fun TrainingMaxEvidence.isPoor(config: RuleConfig): Boolean {
    if (readiness == null || readiness == ReadinessStatus.MISSING || (rirGap ?: 0) >= 0) return false
    val drop = session.performanceRatio?.let { it <= 1.0 - config.trend.performanceDropFraction } == true
    return drop || (facts.hasEvidence && !facts.toleratedWell)
}
