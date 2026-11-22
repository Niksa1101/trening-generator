package dev.trening.app.feature.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.format.DateFormat
import dev.trening.app.format.Labels
import dev.trening.app.format.plural
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgBadge
import dev.trening.designsystem.component.TgBadgeVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgCardHeader
import dev.trening.designsystem.component.TgConfirmDialog
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.WeekKind

internal const val PLAN_POSITION_TAG = "plan_position"
internal const val PLAN_NOTICE_TAG = "plan_notice"

internal fun planCycleCardTag(ordinal: Int): String = "plan_cycle_card_$ordinal"

internal fun planAbortTag(ordinal: Int): String = "plan_abort_$ordinal"

internal fun planDiscardTag(ordinal: Int): String = "plan_discard_$ordinal"

private const val ACTION_NONE = 0
private const val ACTION_ABORT = 1
private const val ACTION_DISCARD = 2

/** Koren taba Plan (T067): vremenska linija makrociklusa sa pozicijom, ciklusima i akcijama izmene. */
@Composable
internal fun PlanTimelineRoute(
    dependencies: PlanDependencies,
    onOpenCycle: (Long) -> Unit,
    onHistory: () -> Unit,
    modifier: Modifier = Modifier,
    model: PlanTimelineViewModel =
        viewModel(key = "planTimeline") { PlanTimelineViewModel(dependencies.timeline) },
) {
    PlanTimelineScreen(
        state = model.content.collectAsStateWithLifecycle().value,
        notice = model.notice.collectAsStateWithLifecycle().value,
        busy = model.busy.collectAsStateWithLifecycle().value,
        onOpenCycle = onOpenCycle,
        onHistory = onHistory,
        onAbort = model::abort,
        onDiscard = model::discard,
        onDismissNotice = model::dismissNotice,
        modifier = modifier,
    )
}

@Composable
internal fun PlanTimelineScreen(
    state: PlanContent<MacrocycleTimeline>,
    notice: TimelineNotice?,
    busy: Boolean,
    onOpenCycle: (Long) -> Unit,
    onHistory: () -> Unit,
    onAbort: (Long, Int) -> Unit,
    onDiscard: (Long, Int) -> Unit,
    onDismissNotice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Jedna potvrda po komandi: izbor se pamti kroz rotaciju, a dijalog se zatvara pre slanja komande.
    var action by rememberSaveable { mutableStateOf(ACTION_NONE) }
    var cycleId by rememberSaveable { mutableLongStateOf(0L) }
    val timeline = (state as? PlanContent.Loaded)?.value
    PlanPage(
        title = stringResource(R.string.plan_title),
        routeName = "Plan",
        modifier = modifier,
        editActions = {
            timeline?.let {
                EditActions(it, busy) { kind, id ->
                    action = kind
                    cycleId = id
                }
            }
        },
    ) {
        TgButton(
            text = stringResource(R.string.plan_history_open),
            variant = TgButtonVariant.Outline,
            onClick = onHistory,
        )
        notice?.let { Notice(it, onDismissNotice) }
        PlanResult(state, stringResource(R.string.plan_timeline_empty)) { loaded ->
            PositionCard(loaded)
            MacrocycleSummary(loaded)
            for (cycle in loaded.cycles) CycleCard(cycle, onOpen = { onOpenCycle(cycle.id) })
        }
    }
    val target = timeline?.cycles?.firstOrNull { it.id == cycleId }
    if (target != null && action == ACTION_ABORT && target.running) {
        val message = stringResource(R.string.plan_abort_message, target.ordinal, Labels.template(target.template))
        val trainingWarning =
            if (target.hasSessionInProgress) "\n\n" + stringResource(R.string.plan_abort_in_progress) else ""
        TgConfirmDialog(
            title = stringResource(R.string.plan_abort_title),
            message = message + trainingWarning,
            confirmLabel = stringResource(R.string.plan_abort_confirm),
            dismissLabel = stringResource(R.string.plan_abort_dismiss),
            destructive = true,
            onConfirm = {
                action = ACTION_NONE
                onAbort(target.id, target.version)
            },
            onDismiss = { action = ACTION_NONE },
        )
    } else if (target != null && action == ACTION_DISCARD && target.discardCount > 0) {
        val name = Labels.template(target.template)
        TgConfirmDialog(
            title = stringResource(R.string.plan_discard_title),
            message =
                if (target.discardCount == 1) {
                    stringResource(R.string.plan_discard_message_one, target.ordinal, name)
                } else {
                    stringResource(R.string.plan_discard_message_many, target.ordinal, name, target.discardCount)
                },
            confirmLabel = stringResource(R.string.plan_discard_confirm),
            dismissLabel = stringResource(R.string.plan_discard_dismiss),
            destructive = true,
            onConfirm = {
                action = ACTION_NONE
                onDiscard(target.id, target.version)
            },
            onDismiss = { action = ACTION_NONE },
        )
    }
}

@Composable
private fun Notice(
    notice: TimelineNotice,
    onDismiss: () -> Unit,
) {
    val (text, variant) =
        when (notice) {
            TimelineNotice.ABORTED -> R.string.plan_notice_aborted to TgAlertVariant.Default
            TimelineNotice.DISCARDED -> R.string.plan_notice_discarded to TgAlertVariant.Default
            TimelineNotice.STALE -> R.string.plan_notice_stale to TgAlertVariant.Warning
            TimelineNotice.NOT_ALLOWED -> R.string.plan_notice_not_allowed to TgAlertVariant.Warning
            TimelineNotice.FAILED -> R.string.plan_notice_failed to TgAlertVariant.Destructive
        }
    TgAlert(
        title = stringResource(text),
        variant = variant,
        onDismiss = onDismiss,
        modifier = Modifier.testTag(PLAN_NOTICE_TAG),
    )
}

/** Akcije izmene (F10): samo u prikazu koji nije arhivski, kroz `PlanPage(editActions)`. */
@Composable
private fun EditActions(
    timeline: MacrocycleTimeline,
    busy: Boolean,
    onPick: (Int, Long) -> Unit,
) {
    val running = timeline.cycles.filter { it.running }
    val discardable = timeline.cycles.filter { it.discardCount > 0 }
    if (running.isEmpty() && discardable.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        PlanHeading(stringResource(R.string.plan_actions_heading))
        EditButtons(running, discardable, busy, onPick)
    }
}

@Composable
private fun EditButtons(
    running: List<TimelineCycle>,
    discardable: List<TimelineCycle>,
    busy: Boolean,
    onPick: (Int, Long) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        for (cycle in running) {
            TgButton(
                text = stringResource(R.string.plan_action_abort, cycle.ordinal),
                variant = TgButtonVariant.Destructive,
                enabled = !busy,
                onClick = { onPick(ACTION_ABORT, cycle.id) },
                modifier = Modifier.fillMaxWidth().testTag(planAbortTag(cycle.ordinal)),
            )
        }
        for (cycle in discardable) {
            TgButton(
                text = stringResource(R.string.plan_action_discard, cycle.ordinal),
                variant = TgButtonVariant.Outline,
                enabled = !busy,
                onClick = { onPick(ACTION_DISCARD, cycle.id) },
                modifier = Modifier.fillMaxWidth().testTag(planDiscardTag(cycle.ordinal)),
            )
        }
    }
}

@Composable
private fun PositionCard(timeline: MacrocycleTimeline) {
    TgCard(modifier = Modifier.fillMaxWidth().testTag(PLAN_POSITION_TAG)) {
        TgCardHeader(title = stringResource(R.string.plan_position_heading))
        when (val position = timeline.position) {
            is TimelinePosition.Before ->
                Text(
                    stringResource(
                        R.string.plan_position_before,
                        DateFormat.format(position.start),
                        daysText(position.days),
                    ),
                )
            is TimelinePosition.Running -> RunningPosition(position)
            is TimelinePosition.Between -> {
                Text(stringResource(R.string.plan_position_between))
                position.next?.let {
                    Text(
                        stringResource(R.string.plan_position_between_next, DateFormat.format(it.start)),
                    )
                }
            }
            TimelinePosition.Finished -> Text(stringResource(R.string.plan_position_finished))
        }
    }
}

@Composable
private fun RunningPosition(position: TimelinePosition.Running) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        val cycle = position.cycle
        Text(
            stringResource(
                R.string.plan_position_running,
                cycle.ordinal,
                position.cycleCount,
                Labels.template(cycle.template),
            ),
            style = MaterialTheme.typography.titleMedium,
        )
        val phase = position.phase
        if (phase == null) {
            Text(stringResource(R.string.plan_position_no_phase, cycle.ordinal))
        } else {
            Text(
                stringResource(R.string.plan_position_phase, phaseLabel(phase.kind), position.weekInPhase, phase.weeks),
            )
            Text(stringResource(R.string.plan_position_phase_until, DateFormat.format(phase.end)))
        }
        val developmentWeek = position.developmentWeek
        val developmentWeeks = position.developmentWeeks
        if (developmentWeek != null && developmentWeeks != null) {
            Text(stringResource(R.string.plan_position_development, developmentWeek, developmentWeeks))
        }
        Text(stringResource(R.string.plan_position_macro, position.macroWeek, position.macroWeeks))
    }
}

@Composable
private fun MacrocycleSummary(timeline: MacrocycleTimeline) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs)) {
        val status =
            when (timeline.status) {
                MacrocycleStatus.DRAFT -> R.string.plan_macro_status_draft
                MacrocycleStatus.ACTIVE -> R.string.plan_macro_status_active
                MacrocycleStatus.REVIEW -> R.string.plan_macro_status_review
                MacrocycleStatus.COMPLETED -> R.string.plan_macro_status_completed
                MacrocycleStatus.ARCHIVED -> R.string.plan_macro_status_archived
            }
        PlanHeading(stringResource(status))
        Text(stringResource(R.string.plan_macro_dates, DateFormat.range(timeline.start, timeline.end)))
        if (timeline.priorities.isNotEmpty()) {
            val text = timeline.priorities.entries.joinToString(" · ") { (goal, pct) -> "${Labels.goal(goal)} $pct%" }
            Text(stringResource(R.string.plan_macro_priorities, text))
        }
    }
}

@Composable
private fun CycleCard(
    cycle: TimelineCycle,
    onOpen: () -> Unit,
) {
    TgCard(modifier = Modifier.fillMaxWidth().testTag(planCycleCardTag(cycle.ordinal))) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = TgTheme.spacing.touchTarget)
                    .clickable(
                        onClickLabel = stringResource(R.string.plan_action_open),
                        role = Role.Button,
                        onClick = onOpen,
                    ),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
        ) {
            TgCardHeader(
                title =
                    stringResource(R.string.plan_cycle_card_title, cycle.ordinal, Labels.template(cycle.template)),
            )
            val (stateText, variant) = stateOf(cycle)
            TgBadge(text = stateText, variant = variant)
            cycle.lockedGoal?.let { Text(stringResource(R.string.plan_goal_locked, Labels.goal(it))) }
            cycle.plannedGoal?.let { planned ->
                if (cycle.lockedGoal == null) {
                    Text(stringResource(R.string.plan_goal_planned, Labels.goal(planned)))
                    if (cycle.provisional) {
                        Text(
                            stringResource(R.string.plan_goal_planned_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Text(stringResource(R.string.plan_goal_planned_other, Labels.goal(planned)))
                }
            }
            Text(datesText(cycle))
            if (cycle.phases.isNotEmpty()) {
                PlanHeading(
                    stringResource(
                        if (cycle.provisional) {
                            R.string.plan_phases_heading_provisional
                        } else {
                            R.string.plan_phases_heading
                        },
                    ),
                )
                for (phase in cycle.phases) Text(phaseText(phase))
            }
        }
    }
}

@Composable
private fun stateOf(cycle: TimelineCycle): Pair<String, TgBadgeVariant> =
    when {
        cycle.status == CycleStatus.COMPLETED ->
            stringResource(R.string.plan_cycle_state_completed) to TgBadgeVariant.Secondary
        cycle.status == CycleStatus.ABORTED ->
            stringResource(R.string.plan_cycle_state_aborted) to TgBadgeVariant.Destructive
        cycle.running -> stringResource(R.string.plan_cycle_state_running) to TgBadgeVariant.Default
        cycle.provisional -> stringResource(R.string.plan_cycle_state_provisional) to TgBadgeVariant.Warning
        else -> stringResource(R.string.plan_cycle_state_next) to TgBadgeVariant.Outline
    }

@Composable
private fun datesText(cycle: TimelineCycle): String {
    val range = DateFormat.range(cycle.start, cycle.end)
    return when {
        cycle.status == CycleStatus.PROPOSED -> stringResource(R.string.plan_dates_provisional, range)
        cycle.status == CycleStatus.COMPLETED || cycle.status == CycleStatus.ABORTED ->
            stringResource(R.string.plan_dates_actual, range)
        else ->
            stringResource(R.string.plan_date_started, DateFormat.format(cycle.start)) + ". " +
                stringResource(R.string.plan_date_planned_end, DateFormat.format(cycle.end))
    }
}

@Composable
private fun phaseText(phase: TimelinePhase): String {
    val weeks = weeksText(phase.weeks)
    val detail =
        if (phase.elbowWeeks > 0) {
            stringResource(R.string.plan_phase_elbow_inside, weeks, phase.elbowWeeks)
        } else {
            weeks
        }
    val row =
        stringResource(
            R.string.plan_phase_row,
            phaseLabel(phase.kind),
            DateFormat.range(phase.start, phase.end),
            detail,
        )
    return when (phase.status) {
        PhaseStatus.CURRENT -> "$row · " + stringResource(R.string.plan_phase_now)
        PhaseStatus.DONE -> "$row · " + stringResource(R.string.plan_phase_done)
        PhaseStatus.UPCOMING -> row
    }
}

@Composable
private fun phaseLabel(kind: WeekKind): String =
    stringResource(
        when (kind) {
            WeekKind.TEST -> R.string.plan_phase_test
            WeekKind.TRENING -> R.string.plan_phase_development
            WeekKind.LAKAT_DELOAD -> R.string.plan_phase_elbow_deload
            WeekKind.DELOAD -> R.string.plan_phase_deload
            WeekKind.TAPER -> R.string.plan_phase_taper
            WeekKind.RETEST -> R.string.plan_phase_retest
            WeekKind.BRIDGE -> R.string.plan_phase_bridge
            WeekKind.REAKTIVNI_DELOAD -> R.string.plan_phase_reactive_deload
            WeekKind.PAUZA -> R.string.plan_phase_pause
            WeekKind.KALIBRACIJA -> R.string.plan_phase_calibration
        },
    )

private fun weeksText(weeks: Int): String = "$weeks ${plural(weeks, "nedelja", "nedelje", "nedelja")}"

private fun daysText(days: Int): String =
    when (days) {
        0 -> "to je danas"
        1 -> "to je sutra"
        else -> "za $days ${plural(days, "dan", "dana", "dana")}"
    }
