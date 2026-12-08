package dev.trening.app.feature.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.format.DateFormat
import dev.trening.app.format.capitalize
import dev.trening.designsystem.component.TgCalendarDay
import dev.trening.designsystem.component.TgMenuItem
import dev.trening.designsystem.component.TgMonthCalendar
import dev.trening.designsystem.component.TgOverflowMenu
import dev.trening.designsystem.component.TgScreenHeader
import dev.trening.designsystem.component.TgStatus
import dev.trening.designsystem.component.tgStatusName
import dev.trening.designsystem.theme.TgIcon
import dev.trening.designsystem.theme.TgIcons
import dev.trening.designsystem.theme.TgTheme
import java.time.LocalDate

internal const val PLAN_CALENDAR_STRIP_TAG = "plan_calendar_strip"
internal const val PLAN_MENU_CYCLES_TAG = "plan_menu_cycles"
internal const val PLAN_MENU_HISTORY_TAG = "plan_menu_history"
internal const val PLAN_MENU_ABORT_TAG = "plan_menu_abort"
internal const val PLAN_MENU_DISCARD_TAG = "plan_menu_discard"

private val WeekBarHeight = 6.dp
private val WeekBarGap = 3.dp

/** Koren taba Plan (D235-plan): mesečni kalendar celog makrociklusa, traka ciklusa i akcije izmene u meniju ⋮. */
@Composable
internal fun PlanCalendarRoute(
    dependencies: PlanDependencies,
    onDay: (PlanDay) -> Unit,
    onCycles: () -> Unit,
    onHistory: () -> Unit,
    modifier: Modifier = Modifier,
    timelineModel: PlanTimelineViewModel =
        viewModel(key = "planTimeline") { PlanTimelineViewModel(dependencies.timeline) },
    model: PlanCalendarViewModel =
        viewModel(key = "planCalendar") {
            PlanCalendarViewModel(
                timeline = timelineModel.content,
                source = { ids, from, to -> dependencies.repository.observeCalendar(ids, from, to) },
                today = dependencies.timeline.today(),
                saved = createSavedStateHandle(),
            )
        },
) {
    PlanCalendarScreen(
        state = model.content.collectAsStateWithLifecycle().value,
        notice = timelineModel.notice.collectAsStateWithLifecycle().value,
        busy = timelineModel.busy.collectAsStateWithLifecycle().value,
        today = dependencies.timeline.today(),
        onDay = onDay,
        onPrev = { model.move(-1) },
        onNext = { model.move(1) },
        onCycles = onCycles,
        onHistory = onHistory,
        onAbort = timelineModel::abort,
        onDiscard = timelineModel::discard,
        onDismissNotice = timelineModel::dismissNotice,
        modifier = modifier,
    )
}

@Composable
internal fun PlanCalendarScreen(
    state: PlanContent<CalendarMonth>,
    notice: TimelineNotice?,
    busy: Boolean,
    today: LocalDate,
    onDay: (PlanDay) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onCycles: () -> Unit,
    onHistory: () -> Unit,
    onAbort: (Long, Int) -> Unit,
    onDiscard: (Long, Int) -> Unit,
    onDismissNotice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Jedna potvrda po komandi, kao na ekranu svih ciklusa (CycleEditDialogs).
    var action by rememberSaveable { mutableStateOf(CYCLE_ACTION_NONE) }
    var cycleId by rememberSaveable { mutableLongStateOf(0L) }
    val timeline = (state as? PlanContent.Loaded)?.value?.timeline
    val running = timeline?.cycles?.firstOrNull { it.running }
    // Odbacivanje od prvog okvirnog ciklusa uklanja i sve posle njega.
    val discardable = timeline?.cycles?.firstOrNull { it.discardCount > 0 }
    val items =
        buildList {
            add(TgMenuItem(stringResource(R.string.plan_menu_cycles), onCycles, testTag = PLAN_MENU_CYCLES_TAG))
            add(TgMenuItem(stringResource(R.string.plan_history_open), onHistory, testTag = PLAN_MENU_HISTORY_TAG))
            if (running != null) {
                add(
                    TgMenuItem(
                        label = stringResource(R.string.plan_menu_abort),
                        onClick = {
                            action = CYCLE_ACTION_ABORT
                            cycleId = running.id
                        },
                        destructive = true,
                        enabled = !busy,
                        testTag = PLAN_MENU_ABORT_TAG,
                    ),
                )
            }
            if (discardable != null) {
                add(
                    TgMenuItem(
                        label = stringResource(R.string.plan_menu_discard),
                        onClick = {
                            action = CYCLE_ACTION_DISCARD
                            cycleId = discardable.id
                        },
                        destructive = true,
                        enabled = !busy,
                        testTag = PLAN_MENU_DISCARD_TAG,
                    ),
                )
            }
        }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .testTag(planScreenTag("Plan"))
                .verticalScroll(rememberScrollState())
                .padding(TgTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) {
        TgScreenHeader(title = stringResource(R.string.plan_title), actions = { TgOverflowMenu(items) })
        notice?.let { CycleNotice(it, onDismissNotice) }
        PlanResult(state, stringResource(R.string.plan_timeline_empty)) { month ->
            CycleStrip(month.timeline.position, onCycles)
            val cells = calendarCells(month.month, month.days, month.timeline.cycles, today)
            TgMonthCalendar(
                month = month.month,
                days = calendarDays(cells),
                onDay = { date ->
                    cells[date]?.cycleId?.let { onDay(PlanDay(date.toString(), it)) }
                },
                onPrev = onPrev,
                onNext = onNext,
                canPrev = month.canPrev,
                canNext = month.canNext,
            )
        }
    }
    CycleEditDialogs(
        timeline = timeline,
        action = action,
        cycleId = cycleId,
        onClose = { action = CYCLE_ACTION_NONE },
        onAbort = onAbort,
        onDiscard = onDiscard,
    )
}

/** Tanka traka iznad kalendara: pozicija u ciklusu jednim redom i nedelje ciklusa; dodir otvara sve cikluse. */
@Composable
private fun CycleStrip(
    position: TimelinePosition,
    onCycles: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs)) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = TgTheme.spacing.touchTarget)
                    .clickable(
                        onClickLabel = stringResource(R.string.plan_strip_open),
                        role = Role.Button,
                        onClick = onCycles,
                    ).testTag(PLAN_CALENDAR_STRIP_TAG)
                    .padding(horizontal = TgTheme.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        ) {
            Text(
                text = positionLine(position),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            TgIcon(icon = TgIcons.chevronRight, contentDescription = null)
        }
        if (position is TimelinePosition.Running) WeekBar(position)
    }
}

/** Nedelje ciklusa u toku (prošle, tekuća, buduće). Samo ukras: isti podatak je tekstom u traci iznad. */
@Composable
private fun WeekBar(position: TimelinePosition.Running) {
    val phases = position.cycle.phases
    val total = phases.sumOf { it.weeks }
    val phase = position.phase
    if (total <= 0 || phase == null) return
    val current = phases.takeWhile { it !== phase }.sumOf { it.weeks } + position.weekInPhase
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = TgTheme.spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(WeekBarGap),
    ) {
        repeat(total) { index ->
            val week = index + 1
            val color =
                when {
                    week < current -> TgTheme.colors.statusRest
                    week == current -> scheme.onSurface
                    else -> scheme.surfaceContainerHighest
                }
            Box(
                Modifier
                    .weight(1f)
                    .height(WeekBarHeight)
                    .clip(RoundedCornerShape(WeekBarHeight / 2))
                    .background(color),
            )
        }
    }
}

/** Ćelije za [TgMonthCalendar] i traku na Danas sa opisom za TalkBack: datum, "danas", status i naslov dana. */
@Composable
internal fun calendarDays(cells: Map<LocalDate, CalendarCell>): Map<LocalDate, TgCalendarDay> {
    val names = TgStatus.entries.associateWith { tgStatusName(it) }
    val todayWord = stringResource(R.string.plan_calendar_today)
    val noPlan = stringResource(R.string.plan_calendar_no_plan)
    val inProgress = stringResource(R.string.plan_calendar_in_progress)
    return cells.mapValues { (date, cell) ->
        val status = cell.status
        val parts = mutableListOf(capitalize(DateFormat.format(date)))
        if (cell.isToday) parts += todayWord
        when {
            status == null -> parts += noPlan
            status == TgStatus.Today -> if (!cell.isToday) parts += inProgress
            else -> parts += names.getValue(status)
        }
        cell.title?.takeIf { status != TgStatus.Rest }?.let { parts += it }
        TgCalendarDay(
            date = date,
            status = status,
            isToday = cell.isToday,
            clickable = cell.cycleId != null,
            a11yLabel = parts.joinToString(", "),
        )
    }
}
