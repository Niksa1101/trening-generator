package dev.trening.app.feature.istorija

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.trening.app.R
import dev.trening.app.format.DateFormat
import dev.trening.app.format.History
import dev.trening.app.format.Labels
import dev.trening.app.format.MaxChange
import dev.trening.data.repo.HistoryCycle
import dev.trening.data.repo.HistoryMacrocycle
import dev.trening.data.repo.HistoryPriorities
import dev.trening.data.repo.HistoryResult
import dev.trening.data.repo.HistoryResultKind
import dev.trening.data.repo.HistorySets
import dev.trening.designsystem.component.TgBadge
import dev.trening.designsystem.component.TgBadgeVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgCardHeader
import dev.trening.designsystem.component.TgEmptyState
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MacrocycleStatus
import java.time.LocalDate

internal const val ISTORIJA_SCREEN_TAG = "istorija_screen"

/** Tag kartice završenog ciklusa (za testove i TalkBack redosled). */
internal fun istorijaCycleTag(cycleId: Long): String = "istorija_cycle_$cycleId"

@Composable
internal fun IstorijaScreen(
    state: IstorijaContent,
    onCycle: (Long) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .testTag(ISTORIJA_SCREEN_TAG)
                .verticalScroll(rememberScrollState())
                .padding(TgTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) {
        TgButton(text = stringResource(R.string.common_back), variant = TgButtonVariant.Ghost, onClick = onBack)
        Text(
            text = stringResource(R.string.istorija_title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.fillMaxWidth().semantics { heading() },
        )
        when (state) {
            IstorijaContent.Loading -> Text(stringResource(R.string.istorija_loading))
            IstorijaContent.Unavailable -> Text(stringResource(R.string.istorija_unavailable))
            is IstorijaContent.Loaded ->
                if (state.overview.macrocycles.isEmpty()) {
                    TgEmptyState(
                        title = stringResource(R.string.istorija_empty_title),
                        description = stringResource(R.string.istorija_empty_description),
                    )
                } else {
                    state.overview.macrocycles.forEach { MacrocycleSection(it, onCycle) }
                }
        }
    }
}

@Composable
private fun MacrocycleSection(
    item: HistoryMacrocycle,
    onCycle: (Long) -> Unit,
) {
    val macro = item.macrocycle
    val end = macro.actualEndDate ?: macro.plannedEndDate ?: macro.targetEndDate
    val status =
        when (macro.status) {
            MacrocycleStatus.COMPLETED -> R.string.istorija_macro_completed
            MacrocycleStatus.ARCHIVED -> R.string.istorija_macro_archived
            else -> R.string.istorija_macro_active
        }
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        TgCardHeader(
            title = stringResource(R.string.istorija_macrocycle, dateSpan(macro.startDate, end)),
            trailing = { TgBadge(text = stringResource(status), variant = TgBadgeVariant.Secondary) },
        )
        PrioritiesLine(item.priorities)
        DevelopmentWeeksLine(item.developmentWeeks)
        SetsLines(item.sets)
        item.cycles.forEach { CycleCard(it, onCycle) }
    }
}

@Composable
private fun CycleCard(
    item: HistoryCycle,
    onCycle: (Long) -> Unit,
) {
    val cycle = item.cycle
    val title =
        stringResource(R.string.istorija_cycle_title, Labels.goal(cycle.goal), Labels.template(cycle.templateId))
    val dates = dateSpan(cycle.startDate ?: cycle.plannedStartDate, cycle.endDate ?: cycle.plannedEndDate)
    val aborted = cycle.status == CycleStatus.ABORTED
    TgCard(
        modifier = Modifier.testTag(istorijaCycleTag(cycle.id)),
        onClick = { onCycle(cycle.id) },
        header = {
            TgCardHeader(
                title = title,
                description = stringResource(R.string.istorija_dates, dates),
                trailing = {
                    val label = if (aborted) R.string.istorija_cycle_aborted else R.string.istorija_cycle_completed
                    TgBadge(
                        text = stringResource(label),
                        variant = if (aborted) TgBadgeVariant.Destructive else TgBadgeVariant.Secondary,
                    )
                },
            )
        },
    ) {
        Text(stringResource(if (item.elbowMode) R.string.istorija_elbow_on else R.string.istorija_elbow_off))
        PrioritiesLine(item.priorities)
        DevelopmentWeeksLine(mapOf(cycle.goal to cycle.developmentWeeks).filterValues { it > 0 })
        SetsLines(item.sets)
        ResultLines(item.results)
        Text(
            text = stringResource(R.string.istorija_open_cycle),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun PrioritiesLine(priorities: HistoryPriorities?) {
    Text(
        if (priorities == null) {
            stringResource(R.string.istorija_priorities_unknown)
        } else {
            stringResource(
                R.string.istorija_priorities,
                priorities.maxPct,
                priorities.izdrzljivostPct,
                priorities.izgledPct,
            )
        },
    )
}

@Composable
private fun DevelopmentWeeksLine(weeks: Map<Goal, Int>) {
    if (weeks.isEmpty()) return
    val parts =
        weeks.map { (goal, count) -> stringResource(R.string.istorija_dev_weeks_goal, Labels.goal(goal), count) }
    Text(stringResource(R.string.istorija_dev_weeks, parts.joinToString(" · ")))
}

@Composable
private fun SetsLines(sets: HistorySets) {
    val lines =
        listOf(
            R.string.istorija_sets_baseline to History.setCompletion(sets.done, sets.baselineTotal, sets.baselinePct),
            R.string.istorija_sets_adjusted to History.setCompletion(sets.done, sets.adjustedTotal, sets.adjustedPct),
            R.string.istorija_sets_actual to History.setCompletion(sets.done, sets.performedTotal, sets.actualPct),
        )
    Column {
        Text(stringResource(R.string.istorija_sets_heading), style = MaterialTheme.typography.titleSmall)
        lines.forEach { (label, value) -> Text(stringResource(label, value)) }
    }
}

@Composable
private fun ResultLines(results: List<HistoryResult>) {
    Column {
        Text(stringResource(R.string.istorija_results_heading), style = MaterialTheme.typography.titleSmall)
        if (results.isEmpty()) Text(stringResource(R.string.istorija_results_empty))
        results.forEach { Text(resultText(it)) }
    }
}

@Composable
private fun resultText(result: HistoryResult): String {
    val name = Labels.test(result.code)
    return when (result.kind) {
        HistoryResultKind.COMPARED ->
            stringResource(
                R.string.istorija_result_compared,
                name,
                History.maxChange(MaxChange(result.before, result.after, result.diff, result.pct)),
            )
        HistoryResultKind.NEW_REFERENCE ->
            stringResource(R.string.istorija_result_new_reference, name, result.after ?: 0, result.before ?: 0)
        HistoryResultKind.NO_START -> stringResource(R.string.istorija_result_no_start, name, result.after ?: 0)
        HistoryResultKind.NOT_RETESTED ->
            stringResource(
                R.string.istorija_result_not_retested,
                name,
                History.maxChange(MaxChange(result.before, null, null, null)),
            )
    }
}

private fun dateSpan(
    from: LocalDate,
    to: LocalDate,
): String = "${DateFormat.range(from, to)} ${to.year}."
