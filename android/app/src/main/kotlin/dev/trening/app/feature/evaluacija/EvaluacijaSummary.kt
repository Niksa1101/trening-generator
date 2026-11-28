package dev.trening.app.feature.evaluacija

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.trening.app.R
import dev.trening.app.feature.checkin.statusText
import dev.trening.app.feature.wizard.muscleName
import dev.trening.app.feature.wizard.priorityName
import dev.trening.app.format.History
import dev.trening.app.format.Labels
import dev.trening.app.format.ReasonText
import dev.trening.app.format.TestStatusText
import dev.trening.data.repo.CycleEvaluation
import dev.trening.data.repo.EvaluationAccessory
import dev.trening.data.repo.EvaluationTestResult
import dev.trening.data.repo.HistoryResultKind
import dev.trening.data.repo.HistorySets
import dev.trening.data.repo.MacrocycleEvaluationSummary
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgCardHeader
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.fromCode

@Composable
internal fun CycleSummary(evaluation: CycleEvaluation) {
    val summary = evaluation.summary
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        TgCard(
            modifier = Modifier.fillMaxWidth(),
            header = { TgCardHeader(stringResource(R.string.evaluacija_tests)) },
        ) {
            if (summary.results.isEmpty()) Text(stringResource(R.string.evaluacija_no_results))
            summary.results.forEach { result -> TestResult(result) }
        }
        TgCard(
            modifier = Modifier.fillMaxWidth(),
            header = { TgCardHeader(stringResource(R.string.evaluacija_adherence)) },
        ) {
            Adherence(summary.sets)
        }
        TgCard(
            modifier = Modifier.fillMaxWidth(),
            header = { TgCardHeader(stringResource(R.string.evaluacija_recovery)) },
        ) {
            Text(stringResource(R.string.evaluacija_recovery_early), style = MaterialTheme.typography.titleSmall)
            RecoveryWindow(summary.recovery.early)
            Text(stringResource(R.string.evaluacija_recovery_recent), style = MaterialTheme.typography.titleSmall)
            RecoveryWindow(summary.recovery.recent)
        }
        TgCard(
            modifier = Modifier.fillMaxWidth(),
            header = { TgCardHeader(stringResource(R.string.evaluacija_specialization)) },
        ) {
            summary.targets.forEach { target ->
                val muscle = muscleName(target.muscle)
                val priority = priorityName(target.priority)
                Text(stringResource(R.string.evaluacija_target, muscle, priority))
            }
            if (summary.accessories.isEmpty()) Text(stringResource(R.string.evaluacija_no_accessories))
            summary.accessories.forEach { accessory -> AccessoryResult(accessory) }
        }
    }
}

@Composable
internal fun MacrocycleSummary(summary: MacrocycleEvaluationSummary) {
    TgCard(modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.evaluacija_completed_cycles, summary.completedCycles))
        Text(stringResource(R.string.evaluacija_aborted_cycles, summary.abortedCycles))
        summary.trainedWeeks.filterValues { it > 0 }.forEach { (goal, weeks) ->
            Text(stringResource(R.string.evaluacija_goal_weeks, Labels.goal(goal), weeks))
        }
        Adherence(summary.sets)
    }
}

@Composable
private fun TestResult(result: EvaluationTestResult) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        Text(Labels.test(result.code), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.evaluacija_before, testValue(result.before, result.beforeProtocol)))
        Text(stringResource(R.string.evaluacija_after, testValue(result.after, result.afterProtocol)))
        when (result.kind) {
            HistoryResultKind.COMPARED -> result.pct?.let { Text(History.pctChange(it)) }
            HistoryResultKind.NEW_REFERENCE, HistoryResultKind.NO_START ->
                Text(stringResource(R.string.evaluacija_new_reference))
            HistoryResultKind.NOT_RETESTED -> {
                Text(stringResource(R.string.evaluacija_omitted, TestStatusText.status(result.status)))
                result.reason?.let { Text(ReasonText.of(it)) }
            }
        }
    }
}

@Composable
private fun testValue(
    value: Int?,
    protocol: TestProtocol?,
): String {
    if (value == null) return stringResource(R.string.evaluacija_unavailable_value)
    val label =
        when (protocol) {
            TestProtocol.BEEP -> R.string.evaluacija_beep_value
            TestProtocol.MAX_60S -> R.string.evaluacija_timed_value
            TestProtocol.SUBMAKS_RIR -> R.string.evaluacija_submax_value
            TestProtocol.KALIBRACIJA -> R.string.evaluacija_calibration_value
            TestProtocol.MAX, null -> R.string.evaluacija_reps_value
        }
    return stringResource(label, value)
}

@Composable
private fun Adherence(sets: HistorySets) {
    val planned = History.setCompletion(sets.done, sets.baselineTotal, sets.baselinePct)
    val adjusted = History.setCompletion(sets.done, sets.adjustedTotal, sets.adjustedPct)
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        Text(stringResource(R.string.evaluacija_planned, planned))
        Text(stringResource(R.string.evaluacija_adjusted, adjusted))
    }
}

@Composable
private fun RecoveryWindow(counts: Map<ReadinessStatus, Int>) {
    if (counts.isEmpty()) Text(stringResource(R.string.evaluacija_no_readiness))
    ReadinessStatus.entries.forEach { status ->
        counts[status]?.let { count ->
            Text(stringResource(R.string.evaluacija_readiness_count, statusText(status, hasChanges = false), count))
        }
    }
}

@Composable
private fun AccessoryResult(accessory: EvaluationAccessory) {
    val label = fromCode<ExerciseCode>(accessory.exerciseCode)?.let(Labels::exercise) ?: accessory.exerciseCode
    val firstLoad = accessory.firstLoadG
    val lastLoad = accessory.lastLoadG
    val firstReps = accessory.firstRepsPerSet
    val lastReps = accessory.lastRepsPerSet
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.evaluacija_exposures, accessory.exposures, accessory.performedSets))
        accessory.bandLabel?.let { Text(stringResource(R.string.evaluacija_band, it)) }
        accessory.supportHeightCm?.let { Text(stringResource(R.string.evaluacija_height, it)) }
        if (firstLoad != null && lastLoad != null) {
            Text(stringResource(R.string.evaluacija_accessory_load, firstLoad / 1000.0, lastLoad / 1000.0))
        }
        if (firstReps != null && lastReps != null) {
            Text(stringResource(R.string.evaluacija_accessory_reps, firstReps, lastReps))
        }
        accessory.lastRir?.let { Text(stringResource(R.string.evaluacija_accessory_rir, it)) }
    }
}
