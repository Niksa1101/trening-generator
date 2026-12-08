package dev.trening.app.feature.danas

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.feature.backup.rememberBackupDocumentPicker
import dev.trening.app.feature.checkin.CheckIn
import dev.trening.app.feature.checkin.statusText
import dev.trening.app.feature.lakat.PrijaviProblem
import dev.trening.app.feature.plan.PlanDay
import dev.trening.app.feature.plan.calendarDays
import dev.trening.app.feature.revision.RevisionDependencies
import dev.trening.app.feature.revision.RevisionSheetHost
import dev.trening.app.format.ActionText
import dev.trening.app.format.BackupText
import dev.trening.app.format.BannerText
import dev.trening.app.format.DateFormat
import dev.trening.app.format.DateStyle
import dev.trening.app.format.Labels
import dev.trening.app.format.NextActionText
import dev.trening.app.format.ReasonText
import dev.trening.app.format.plural
import dev.trening.app.nav.TopLevelTab
import dev.trening.data.repo.BackupFacts
import dev.trening.data.repo.TodayCycle
import dev.trening.data.repo.TodayDay
import dev.trening.data.repo.TodayView
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgBottomAction
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgCardTone
import dev.trening.designsystem.component.TgEmptyState
import dev.trening.designsystem.component.TgScreenHeader
import dev.trening.designsystem.component.TgStatus
import dev.trening.designsystem.component.TgStatusLabel
import dev.trening.designsystem.component.TgWeekStrip
import dev.trening.designsystem.component.tgStatusName
import dev.trening.designsystem.theme.TgIcon
import dev.trening.designsystem.theme.TgIcons
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.DayType
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.today.BannerKind

const val DANAS_SCREEN_TAG = "danas_screen"
const val DANAS_ACTION_TAG = "danas_action"
const val DANAS_BANNERS_TAG = "danas_banners"
const val DANAS_CYCLE_TAG = "danas_cycle"
const val DANAS_CHANGE_TAG = "danas_change"
const val DANAS_BACKUP_CARD_TAG = "danas_backup_card"
const val DANAS_BACKUP_SAVE_TAG = "danas_backup_save"
const val DANAS_READINESS_TAG = "danas_readiness"
const val DANAS_READINESS_REVIEW_TAG = "danas_readiness_review"
const val DANAS_REPORT_TAG = "danas_report_problem"
const val DANAS_WEEK_TAG = "danas_week"
const val DANAS_DAY_TAG = "danas_day"
const val DANAS_DAY_PLAN_TAG = "danas_day_plan"

/** Najviše razloga izmene u redu "Plan za danas je prilagođen" (ostali su na ekranu dana). */
private const val MAX_CHANGES_SHOWN = 3

/** Najviše vežbi u kratkom spisku na kartici dana. */
private const val MAX_EXERCISES_SHOWN = 4

/**
 * Početni ekran (PRD F4.1, F13.1, F22; D236-danas): nedeljna traka, pozicija u ciklusu, upozorenja, kartica
 * današnjeg dana i jedna dominantna akcija (56dp) zakačena uz dno, sa "Prijavi problem" ispod nje.
 * Nikad ne generiše plan.
 */
@Composable
internal fun DanasScreen(
    dependencies: DanasDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onOpen: (DanasDestination) -> Unit = {},
    viewModel: DanasViewModel =
        viewModel { DanasViewModel(dependencies.loader, dependencies.documents, dependencies.runner) },
) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    val content by viewModel.content.collectAsStateWithLifecycle()
    val backupSave by viewModel.backupSave.collectAsStateWithLifecycle()
    val saveRequested by dependencies.app.backupSaveRequests.pending
        .collectAsStateWithLifecycle()
    val ready = content as? DanasContent.Ready
    LaunchedEffect(saveRequested, ready?.data?.backup?.fileDue) {
        // Tap na obaveštenje: picker se otvara tek kad je "Danas" učitan i kartica stvarno dospela.
        if (saveRequested && ready != null) {
            dependencies.app.backupSaveRequests.clear()
            if (ready.data.backup.fileDue) viewModel.saveBackup()
        }
    }
    val pickBackupDocument = rememberBackupDocumentPicker { uri -> viewModel.backupDocumentPicked(uri?.toString()) }
    (backupSave as? DanasBackupSave.Choosing)?.let { choosing ->
        LaunchedEffect(choosing) {
            viewModel.backupPickerLaunched()
            pickBackupDocument(choosing.request)
        }
    }
    var sheetPlanVersion by remember { mutableStateOf<Long?>(null) }
    val revision = remember(dependencies) { RevisionDependencies(dependencies.app, dependencies.session) }
    val plan = ready?.let { danasPlan(dependencies, it.data.state.view) } ?: DanasPlan()
    DanasView(
        content = content,
        title = title,
        onOpen = { destination ->
            if (destination is DanasDestination.Revision) {
                sheetPlanVersion = destination.planVersionId
            } else {
                onOpen(
                    destination,
                )
            }
        },
        onRetry = viewModel::refresh,
        backupSave = backupSave,
        onSaveBackup = viewModel::saveBackup,
        modifier = modifier,
        plan = plan,
    )
    sheetPlanVersion?.let { id ->
        RevisionSheetHost(
            dependencies = revision,
            planVersionId = id,
            onDismiss = { sheetPlanVersion = null },
            onDecide = {
                sheetPlanVersion = null
                viewModel.refresh()
            },
        )
    }
}

@Composable
internal fun DanasView(
    content: DanasContent,
    title: String,
    onOpen: (DanasDestination) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    backupSave: DanasBackupSave = DanasBackupSave.Idle,
    onSaveBackup: () -> Unit = {},
    plan: DanasPlan = DanasPlan(),
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .testTag(DANAS_SCREEN_TAG),
    ) {
        when (content) {
            DanasContent.Loading -> LoadingBody(title)
            DanasContent.Failed ->
                TgEmptyState(
                    title = stringResource(R.string.danas_error_title),
                    description = stringResource(R.string.danas_error_body),
                    action = {
                        TgButton(
                            text = stringResource(R.string.danas_retry),
                            onClick = onRetry,
                            size = TgButtonSize.Large,
                        )
                    },
                )
            is DanasContent.Ready -> ReadyBody(content.data, plan, title, onOpen, backupSave, onSaveBackup)
        }
    }
}

@Composable
private fun LoadingBody(title: String) {
    Column(
        modifier = Modifier.padding(horizontal = TgTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) {
        TgScreenHeader(title = title)
        Text(
            text = stringResource(R.string.danas_loading),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ReadyBody(
    data: DanasData,
    plan: DanasPlan,
    title: String,
    onOpen: (DanasDestination) -> Unit,
    backupSave: DanasBackupSave,
    onSaveBackup: () -> Unit,
) {
    val view = data.state.view
    val action = NextActionText.of(data.action)
    Column(modifier = Modifier.fillMaxSize()) {
        ScrollContent(data, plan, title, onOpen, backupSave, onSaveBackup, Modifier.weight(1f))
        // Glavna akcija je zakucana uz dno: vidljiva je i kad sadržaj iznad raste (fontScale 2.0, više banera).
        TgBottomAction {
            TgButton(
                text = action.cta,
                onClick = { onOpen(actionDestination(data.action, view)) },
                size = TgButtonSize.Large,
                modifier = Modifier.fillMaxWidth().testTag(DANAS_ACTION_TAG),
            )
            // Bezbednosni ulaz je uvek jedan tap od "Danas" (T079, PRD F7.1); ne menja glavnu akciju.
            TgButton(
                text = stringResource(R.string.problem_entry),
                onClick = { onOpen(DanasDestination.Route(PrijaviProblem)) },
                variant = TgButtonVariant.Ghost,
                modifier = Modifier.fillMaxWidth().testTag(DANAS_REPORT_TAG),
            )
        }
    }
}

@Composable
private fun ScrollContent(
    data: DanasData,
    plan: DanasPlan,
    title: String,
    onOpen: (DanasDestination) -> Unit,
    backupSave: DanasBackupSave,
    onSaveBackup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = data.state.view
    Column(
        modifier =
            modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TgTheme.spacing.gutter)
                .padding(bottom = TgTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
    ) {
        Column {
            TgScreenHeader(title = title)
            Secondary(DateFormat.format(view.date, DateStyle.LONG))
        }
        WeekStrip(plan.week, view, onOpen)
        view.cycle?.let { CycleLine(it, view, onOpen) }
        // Upozorenja koja traže akciju stoje iznad kartice dana.
        Banners(data.action.banners, view, data.backup, onOpen)
        if (data.backup.fileDue) BackupDueCard(backupSave, onSaveBackup)
        DanasReminders(data, onOpen)
        ReadinessCard(view, onOpen)
        TodayCard(view, NextActionText.of(data.action), plan.exercises, onOpen)
    }
}

/** Ponedeljak–nedelja tekuće nedelje; dan sa planom otvara ekran dana. */
@Composable
private fun WeekStrip(
    week: DanasWeek,
    view: TodayView,
    onOpen: (DanasDestination) -> Unit,
) {
    val cells = weekCells(view.date, week)
    TgWeekStrip(
        days = calendarDays(cells).values.toList(),
        onDay = { date -> onOpen(DanasDestination.Route(PlanDay(date.toString(), resolveCycle = true))) },
        modifier = Modifier.testTag(DANAS_WEEK_TAG),
    )
}

/** Pozicija u ciklusu, cilj i očekivani kraj (PRD F22) u jednom redu; dodir otvara tab Plan. */
@Composable
private fun CycleLine(
    cycle: TodayCycle,
    view: TodayView,
    onOpen: (DanasDestination) -> Unit,
) {
    val phase = stringResource(phaseText(cycle))
    val week = cycle.weekIndex?.takeIf { it > 0 }
    val weeks = DanasText.cycleWeeks(cycle.startDate ?: cycle.plannedStartDate, cycle.plannedEndDate, week)
    val position =
        when {
            week == null -> stringResource(R.string.danas_cycle_line, cycle.sequenceNo, phase)
            weeks == null -> stringResource(R.string.danas_cycle_line_week, cycle.sequenceNo, week, phase)
            else -> stringResource(R.string.danas_cycle_line_of, cycle.sequenceNo, week, weeks, phase)
        }
    val remaining = DanasText.remaining(view.date, cycle.plannedEndDate)
    val end = DanasText.shortDate(cycle.plannedEndDate)
    val ending =
        when {
            remaining != null -> stringResource(R.string.danas_cycle_remaining, remaining, end)
            cycle.plannedEndDate == view.date -> stringResource(R.string.danas_cycle_ends_today)
            else -> stringResource(R.string.danas_cycle_past_end, end)
        }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = TgTheme.spacing.touchTarget)
                .clickable(
                    onClickLabel = stringResource(R.string.danas_cycle_open),
                    role = Role.Button,
                    onClick = { onOpen(DanasDestination.Tab(TopLevelTab.PLAN)) },
                ).testTag(DANAS_CYCLE_TAG)
                .padding(horizontal = TgTheme.spacing.xs, vertical = TgTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = position, style = MaterialTheme.typography.bodyLarge)
            Secondary("${Labels.goal(cycle.goal)} · ${Labels.template(cycle.templateId)} · $ending")
        }
        TgIcon(icon = TgIcons.chevronRight, contentDescription = null)
    }
}

@Composable
private fun Banners(
    banners: List<BannerKind>,
    view: TodayView,
    backup: BackupFacts,
    onOpen: (DanasDestination) -> Unit,
) {
    val changed = view.adjustments.isNotEmpty()
    // Baner o promeni plana i razlozi su jedan red (`ChangeRow`), da se ista stvar ne kaže dvaput.
    val alerts = banners.filterNot { changed && it == BannerKind.PLAN_CHANGED }
    if (alerts.isEmpty() && !changed) return
    Column(
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        modifier = Modifier.testTag(DANAS_BANNERS_TAG),
    ) {
        for (kind in alerts) {
            val text = bannerText(kind, backup)
            TgAlert(
                title = text.message,
                variant = bannerVariant(kind),
                action =
                    text.cta?.let { cta ->
                        {
                            TgButton(
                                text = cta,
                                onClick = { onOpen(bannerDestination(kind, view)) },
                                variant = TgButtonVariant.Outline,
                            )
                        }
                    },
            )
        }
        if (changed) ChangeRow(view, onOpen)
    }
}

/** Izmene današnjeg dana sa razlogom ("Danas 2 serije manje zbog umora"); dodir otvara ekran dana. */
@Composable
private fun ChangeRow(
    view: TodayView,
    onOpen: (DanasDestination) -> Unit,
) {
    TgCard(
        modifier = Modifier.fillMaxWidth().testTag(DANAS_CHANGE_TAG),
        onClick = { onOpen(bannerDestination(BannerKind.PLAN_CHANGED, view)) },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs)) {
                Text(
                    text = stringResource(R.string.danas_change_row, view.adjustments.size),
                    style = MaterialTheme.typography.titleSmall,
                    color = TgTheme.colors.warning,
                )
                for (change in view.adjustments.take(MAX_CHANGES_SHOWN)) {
                    Secondary(ReasonText.of(change.reason, change.args))
                }
            }
            TgIcon(icon = TgIcons.chevronRight, contentDescription = null)
        }
    }
}

/** Baner backupa nosi razlog neuspeha i tekst popravke (T069); ostali baneri su iz `NextActionText`. */
private fun bannerText(
    kind: BannerKind,
    backup: BackupFacts,
): BannerText =
    when (kind) {
        BannerKind.BACKUP_FAILED ->
            BannerText(BackupText.failureMessage(backup.failureReason), BackupText.failureFix(backup.failureReason))
        BannerKind.BACKUP_OVERDUE -> {
            val never = backup.lastSuccess == null
            BannerText(BackupText.overdueMessage(never), BackupText.overdueFix(never))
        }
        else -> NextActionText.banner(kind)
    }

/**
 * Kartica režima "fajl po fajl" (TECH 7.3): backup je dospeo, jedan dodir otvara `ACTION_CREATE_DOCUMENT` sa
 * datiranim imenom. Ne menja glavnu akciju i ne blokira trening.
 */
@Composable
private fun BackupDueCard(
    save: DanasBackupSave,
    onSave: () -> Unit,
) {
    val saving = save.isBusy
    TgCard(modifier = Modifier.testTag(DANAS_BACKUP_CARD_TAG)) {
        Text(
            text = BackupText.FILE_DUE_TITLE,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        Secondary(BackupText.FILE_DUE_BODY)
        if (save is DanasBackupSave.Failed) {
            TgAlert(title = BackupText.failureMessage(save.reasonCode), variant = TgAlertVariant.Destructive)
        }
        TgButton(
            text = stringResource(if (saving) R.string.backup_due_card_saving else R.string.backup_due_card_action),
            onClick = onSave,
            enabled = !saving,
            modifier = Modifier.fillMaxWidth().testTag(DANAS_BACKUP_SAVE_TAG),
        )
    }
}

private fun bannerVariant(kind: BannerKind): TgAlertVariant =
    when (kind) {
        BannerKind.BACKUP_FAILED -> TgAlertVariant.Destructive
        BannerKind.BACKUP_OVERDUE, BannerKind.ELBOW_WARNING -> TgAlertVariant.Warning
        BannerKind.PLAN_CHANGED -> TgAlertVariant.Default
    }

private fun phaseText(cycle: TodayCycle): Int =
    when (DanasText.phase(cycle.status)) {
        PhaseKey.PROPOSED -> R.string.danas_phase_proposed
        PhaseKey.TESTING -> R.string.danas_phase_testing
        PhaseKey.CALIBRATING -> R.string.danas_phase_calibrating
        PhaseKey.TRAINING -> R.string.danas_phase_training
        PhaseKey.DELOAD -> R.string.danas_phase_deload
        PhaseKey.TAPER -> R.string.danas_phase_taper
        PhaseKey.RETESTING -> R.string.danas_phase_retesting
        PhaseKey.BRIDGE -> R.string.danas_phase_bridge
        PhaseKey.PAUSED -> R.string.danas_phase_paused
        PhaseKey.ASSESSMENT -> R.string.danas_phase_assessment
        PhaseKey.COMPLETED -> R.string.danas_phase_completed
        PhaseKey.ABORTED -> R.string.danas_phase_aborted
        PhaseKey.DISCARDED -> R.string.danas_phase_discarded
    }

/**
 * Današnji dan i sledeći korak u jednoj kartici: tip i broj vežbi, naslov dana, opis akcije, kratak spisak
 * vežbi i ulaz u ceo plan dana. Dan odmora je označen rečju "Odmor", ne samo bojom.
 */
@Composable
private fun TodayCard(
    view: TodayView,
    action: ActionText,
    exercises: List<TodayExercise>,
    onOpen: (DanasDestination) -> Unit,
) {
    val day = view.day
    val training = day != null && day.dayType != DayType.ODMOR
    TgCard(modifier = Modifier.fillMaxWidth().testTag(DANAS_DAY_TAG), tone = TgCardTone.Highlight) {
        Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs)) {
            val count =
                exercises.size
                    .takeIf { training && it > 0 }
                    ?.let { "$it ${plural(it, "vežba", "vežbe", "vežbi")}" }
            val meta = listOfNotNull(day?.let { Labels.dayType(it.dayType) }, count)
            if (meta.isNotEmpty()) Secondary(meta.joinToString(" · "))
            if (training) {
                Text(text = day?.title.orEmpty(), style = MaterialTheme.typography.headlineSmall)
            }
            Text(
                text = action.title,
                style =
                    if (training) {
                        MaterialTheme.typography.titleMedium
                    } else {
                        MaterialTheme.typography.headlineSmall
                    },
                modifier = Modifier.semantics { heading() },
            )
            action.detail?.let { Secondary(it) }
            day?.let { SessionState(it) }
        }
        if (training) {
            if (exercises.isNotEmpty()) ExerciseList(exercises.take(MAX_EXERCISES_SHOWN))
            val more = exercises.size - MAX_EXERCISES_SHOWN
            TgButton(
                text =
                    if (more > 0) {
                        stringResource(R.string.danas_day_plan_more, more)
                    } else {
                        stringResource(R.string.danas_day_plan)
                    },
                onClick = {
                    onOpen(DanasDestination.Route(PlanDay(view.date.toString(), resolveCycle = true)))
                },
                variant = TgButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth().testTag(DANAS_DAY_PLAN_TAG),
            )
        }
    }
}

/** Stanje današnjeg treninga kad je počeo ili je zatvoren (isti oblik i reč kao u kalendaru). */
@Composable
private fun SessionState(day: TodayDay) {
    val status =
        when (day.sessionStatus) {
            SessionStatus.COMPLETED -> TgStatus.Done
            SessionStatus.PARTIAL -> TgStatus.Partial
            SessionStatus.SKIPPED -> TgStatus.Skipped
            SessionStatus.IN_PROGRESS -> TgStatus.Today
            SessionStatus.PLANNED, SessionStatus.READY, SessionStatus.ADJUSTED, null -> return
        }
    val text =
        if (status == TgStatus.Today) {
            stringResource(R.string.plan_calendar_in_progress)
        } else {
            tgStatusName(status)
        }
    TgStatusLabel(status = status, text = text)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExerciseList(exercises: List<TodayExercise>) {
    Column {
        for (exercise in exercises) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            FlowRow(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {}
                        .padding(vertical = TgTheme.spacing.xs),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = exercise.name,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(end = TgTheme.spacing.sm),
                )
                if (exercise.dose.isNotEmpty()) Text(text = exercise.dose, style = TgTheme.type.number)
            }
        }
    }
}

/** Ocena današnje provere rečju, sa ulazom u pregled i izmenu pre početka treninga (T071, F16.2). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadinessCard(
    view: TodayView,
    onOpen: (DanasDestination) -> Unit,
) {
    val status = view.readiness ?: return
    TgCard(modifier = Modifier.fillMaxWidth().testTag(DANAS_READINESS_TAG)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = statusText(status, view.adjustments.isNotEmpty()),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(end = TgTheme.spacing.sm),
            )
            TgButton(
                text = stringResource(R.string.danas_readiness_review),
                onClick = { onOpen(DanasDestination.Route(CheckIn)) },
                variant = TgButtonVariant.Outline,
                modifier = Modifier.testTag(DANAS_READINESS_REVIEW_TAG),
            )
        }
    }
}

@Composable
private fun Secondary(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
