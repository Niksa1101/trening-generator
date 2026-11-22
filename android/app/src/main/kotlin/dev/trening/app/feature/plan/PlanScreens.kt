package dev.trening.app.feature.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.ui.semantics.stateDescription
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.format.DateFormat
import dev.trening.app.format.Labels
import dev.trening.app.format.capitalize
import dev.trening.data.repo.StoredPlanCycle
import dev.trening.data.repo.StoredPlanWeek
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgListItem
import dev.trening.designsystem.theme.TgTheme
import kotlinx.coroutines.flow.Flow

internal fun planScreenTag(route: String): String = "plan_screen_$route"

internal const val PLAN_READ_ONLY_TAG = "plan_read_only"

@Composable
internal fun PlanCycleScreen(
    title: String,
    state: PlanContent<StoredPlanCycle>,
    onWeek: (Long, Int) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    routeName: String = "PlanCycle",
    /** Otvara Istoriju (samo na tabu Plan, T065). */
    onHistory: (() -> Unit)? = null,
    readOnly: Boolean = false,
) {
    PlanPage(title, routeName, modifier, onBack, readOnly) {
        if (onHistory != null) {
            TgButton(
                text = stringResource(R.string.plan_history_open),
                variant = TgButtonVariant.Outline,
                onClick = onHistory,
            )
        }
        PlanResult(state, stringResource(R.string.plan_cycle_empty)) { overview ->
            val cycle = overview.cycle
            PlanHeading(Labels.template(cycle.templateId))
            Text(Labels.goal(cycle.goal))
            Text(
                stringResource(
                    R.string.plan_dates_planned,
                    DateFormat.range(cycle.plannedStartDate, cycle.plannedEndDate),
                ),
            )
            val end = cycle.endDate
            cycle.startDate?.let { start ->
                Text(
                    if (end == null) {
                        stringResource(R.string.plan_date_started, DateFormat.format(start))
                    } else {
                        stringResource(R.string.plan_dates_actual, DateFormat.range(start, end))
                    },
                )
            }
            if (overview.weeks.isEmpty()) {
                Text(stringResource(R.string.plan_weeks_empty))
            } else {
                Text(stringResource(R.string.plan_sessions_completed, overview.completedSessions))
            }
            for (week in overview.weeks) {
                TgListItem(
                    headline = weekTitle(week.weekIndex, Labels.weekKind(week.weekKind)),
                    supporting = DateFormat.range(week.startDate, week.endDate),
                    onClick = { onWeek(cycle.id, week.weekIndex) },
                )
            }
        }
    }
}

@Composable
internal fun PlanWeekScreen(
    state: PlanContent<StoredPlanWeek>,
    onDay: (PlanDay) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
) {
    PlanPage(stringResource(R.string.plan_week_title), "PlanWeek", modifier, onBack, readOnly) {
        PlanResult(state, stringResource(R.string.plan_week_empty)) { overview ->
            val week = overview.week
            PlanHeading(weekTitle(week.weekIndex, Labels.weekKind(week.weekKind)))
            val days = overview.days.associateBy { it.day.date }
            repeat(DAYS_PER_WEEK) { offset ->
                val date = week.startDate.plusDays(offset.toLong())
                val heading = capitalize(DateFormat.format(date))
                val day = days[date]
                if (day == null) {
                    TgListItem(headline = heading, supporting = stringResource(R.string.plan_day_empty))
                } else {
                    val status = day.status.planLabel()
                    TgListItem(
                        headline = heading,
                        supporting =
                            listOf(
                                day.day.title,
                                day.day.planPhaseLine(),
                                status,
                            ).distinct().joinToString("\n"),
                        modifier = Modifier.semantics { stateDescription = status },
                        onClick = { onDay(PlanDay(date.toString(), week.cycleId, readOnly)) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun PlanPage(
    title: String,
    routeName: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    /** Arhivski prikaz (Istorija): traka "samo za pregled" i bez [editActions]. */
    readOnly: Boolean = false,
    /** Akcije izmene plana; prikazuju se samo kad nije [readOnly] (F10, T065). */
    editActions: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .testTag(planScreenTag(routeName))
                .verticalScroll(rememberScrollState())
                .padding(TgTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) {
        if (onBack != null) {
            TgButton(
                text = stringResource(R.string.common_back),
                variant = TgButtonVariant.Ghost,
                onClick = onBack,
            )
        }
        PlanHeading(title, screenTitle = true)
        if (readOnly) {
            Text(
                text = stringResource(R.string.plan_read_only),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(PLAN_READ_ONLY_TAG),
            )
        }
        content()
        if (!readOnly) editActions?.invoke(this)
    }
}

@Composable
internal fun PlanHeading(
    title: String,
    screenTitle: Boolean = false,
) {
    Text(
        text = title,
        style = if (screenTitle) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
        modifier = Modifier.fillMaxWidth().semantics { heading() },
    )
}

@Composable
internal fun <T> PlanResult(
    state: PlanContent<T>,
    empty: String,
    content: @Composable (T) -> Unit,
) {
    when (state) {
        PlanContent.Loading -> Text(stringResource(R.string.plan_loading))
        PlanContent.Unavailable -> Text(stringResource(R.string.plan_unavailable))
        is PlanContent.Loaded -> {
            val data = state.value
            if (data == null) Text(empty) else content(data)
        }
    }
}

@Composable
internal fun <T> planContent(
    key: String,
    source: () -> Flow<T?>,
    model: PlanViewModel<T> = viewModel(key = key) { PlanViewModel(source()) },
): PlanContent<T> = model.content.collectAsStateWithLifecycle().value

@Composable
private fun weekTitle(
    index: Int,
    kind: String,
): String = if (index == 0) kind else stringResource(R.string.plan_week_name, index, kind)

private const val DAYS_PER_WEEK = 7
