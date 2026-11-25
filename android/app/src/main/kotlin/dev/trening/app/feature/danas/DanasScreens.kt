package dev.trening.app.feature.danas

import androidx.compose.foundation.background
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
import dev.trening.app.feature.lakat.Lakat
import dev.trening.app.feature.lakat.PrijaviProblem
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
import dev.trening.data.repo.BackupFacts
import dev.trening.data.repo.TodayCycle
import dev.trening.data.repo.TodayView
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgBadge
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgEmptyState
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.DayType
import dev.trening.engine.today.BannerKind

const val DANAS_SCREEN_TAG = "danas_screen"
const val DANAS_ACTION_TAG = "danas_action"
const val DANAS_BANNERS_TAG = "danas_banners"
const val DANAS_ELBOW_TAG = "danas_elbow"
const val DANAS_CYCLE_TAG = "danas_cycle"
const val DANAS_CHANGE_TAG = "danas_change"
const val DANAS_BACKUP_CARD_TAG = "danas_backup_card"
const val DANAS_BACKUP_SAVE_TAG = "danas_backup_save"
const val DANAS_READINESS_TAG = "danas_readiness"
const val DANAS_READINESS_REVIEW_TAG = "danas_readiness_review"
const val DANAS_REPORT_TAG = "danas_report_problem"

/** Najviše izmena dana koje se nabrajaju (ostale su na ekranu dana). */
private const val MAX_CHANGES_SHOWN = 3

/**
 * Početni ekran (PRD F4.1, F13.1, F22): jedna dominantna akcija (56dp, uvek vidljiva uz dno), baneri iznad nje,
 * cilj i faza ciklusa, današnja promena sa razlogom i dan odmora sa sledećim treningom. Nikad ne generiše plan.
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
            is DanasContent.Ready -> ReadyBody(content.data, title, onOpen, backupSave, onSaveBackup)
        }
    }
}

@Composable
private fun LoadingBody(title: String) {
    Column(
        modifier = Modifier.padding(TgTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) {
        Heading(title)
        Text(
            text = stringResource(R.string.danas_loading),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Heading(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun ReadyBody(
    data: DanasData,
    title: String,
    onOpen: (DanasDestination) -> Unit,
    backupSave: DanasBackupSave,
    onSaveBackup: () -> Unit,
) {
    val view = data.state.view
    val action = NextActionText.of(data.action)
    Column(modifier = Modifier.fillMaxSize()) {
        ScrollContent(data, title, onOpen, backupSave, onSaveBackup, Modifier.weight(1f))
        // Glavna akcija je zakucana uz dno: vidljiva je i kad sadržaj iznad raste (fontScale 2.0, više banera).
        TgButton(
            text = action.cta,
            onClick = { onOpen(actionDestination(data.action, view)) },
            size = TgButtonSize.Large,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TgTheme.spacing.gutter, vertical = TgTheme.spacing.md)
                    .testTag(DANAS_ACTION_TAG),
        )
    }
}

@Composable
private fun ScrollContent(
    data: DanasData,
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
                .padding(horizontal = TgTheme.spacing.gutter, vertical = TgTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) {
        Heading(title)
        Text(
            text = DateFormat.format(view.date, DateStyle.LONG),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Banners(data.action.banners, view, data.backup, onOpen)
        // Bezbednosni ulaz je uvek jedan tap od "Danas" (T079, PRD F7.1); ne menja glavnu akciju.
        TgButton(
            text = stringResource(R.string.problem_entry),
            onClick = { onOpen(DanasDestination.Route(PrijaviProblem)) },
            variant = TgButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth().testTag(DANAS_REPORT_TAG),
        )
        if (data.state.snapshot.elbowMode) {
            TgButton(
                text = stringResource(R.string.lakat_title),
                onClick = { onOpen(DanasDestination.Route(Lakat)) },
                variant = TgButtonVariant.Outline,
                modifier = Modifier.fillMaxWidth().testTag(DANAS_ELBOW_TAG),
            )
        }
        if (data.backup.fileDue) BackupDueCard(backupSave, onSaveBackup)
        DanasReminders(data, onOpen)
        ActionCard(NextActionText.of(data.action))
        view.cycle?.let { CycleCard(it, view) }
        DayCard(view)
        ChangeCard(view)
        ReadinessCard(view, onOpen)
    }
}

@Composable
private fun Banners(
    banners: List<BannerKind>,
    view: TodayView,
    backup: BackupFacts,
    onOpen: (DanasDestination) -> Unit,
) {
    if (banners.isEmpty()) return
    Column(
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        modifier = Modifier.testTag(DANAS_BANNERS_TAG),
    ) {
        for (kind in banners) {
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
        Text(
            text = BackupText.FILE_DUE_BODY,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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

@Composable
private fun ActionCard(action: ActionText) {
    TgCard {
        Text(
            text = stringResource(R.string.danas_next_step),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = action.title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        action.detail?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CycleCard(
    cycle: TodayCycle,
    view: TodayView,
) {
    val phase = stringResource(phaseText(cycle))
    val remaining = DanasText.remaining(view.date, cycle.plannedEndDate)
    val end = DanasText.shortDate(cycle.plannedEndDate)
    TgCard(modifier = Modifier.testTag(DANAS_CYCLE_TAG)) {
        Text(
            text = stringResource(R.string.danas_cycle_title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "${Labels.goal(cycle.goal)} · ${Labels.template(cycle.templateId)}",
            style = MaterialTheme.typography.titleMedium,
        )
        Text(text = stringResource(R.string.danas_cycle_phase, phase), style = MaterialTheme.typography.bodyMedium)
        val week = cycle.weekIndex
        if (week != null && week > 0) {
            Text(text = stringResource(R.string.danas_cycle_week, week), style = MaterialTheme.typography.bodyMedium)
        }
        Text(
            text =
                when {
                    remaining != null -> stringResource(R.string.danas_cycle_remaining, remaining, end)
                    cycle.plannedEndDate == view.date -> stringResource(R.string.danas_cycle_ends_today)
                    else -> stringResource(R.string.danas_cycle_past_end, end)
                },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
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

/** Današnji dan plana (tip i naslov); dan odmora je označen tekstom "Odmor", ne samo bojom. */
@Composable
private fun DayCard(view: TodayView) {
    val day = view.day ?: return
    TgCard {
        Text(
            text = stringResource(R.string.danas_day_title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TgBadge(text = Labels.dayType(day.dayType))
        if (day.dayType != DayType.ODMOR) {
            Text(text = day.title, style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** Izmene današnjeg dana sa razlogom ("Danas 2 serije manje zbog umora"). */
@Composable
private fun ChangeCard(view: TodayView) {
    if (view.adjustments.isEmpty()) return
    TgCard(modifier = Modifier.testTag(DANAS_CHANGE_TAG)) {
        Text(
            text = stringResource(R.string.danas_change_title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        for (change in view.adjustments.take(MAX_CHANGES_SHOWN)) {
            Text(text = ReasonText.of(change.reason, change.args), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Ocena današnje provere rečju, sa ulazom u pregled i izmenu pre početka treninga (T071, F16.2). */
@Composable
private fun ReadinessCard(
    view: TodayView,
    onOpen: (DanasDestination) -> Unit,
) {
    val status = view.readiness ?: return
    TgCard(modifier = Modifier.testTag(DANAS_READINESS_TAG)) {
        Text(
            text = stringResource(R.string.danas_readiness_title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = statusText(status, view.adjustments.isNotEmpty()), style = MaterialTheme.typography.titleMedium)
        TgButton(
            text = stringResource(R.string.danas_readiness_review),
            onClick = { onOpen(DanasDestination.Route(CheckIn)) },
            variant = TgButtonVariant.Outline,
            modifier = Modifier.testTag(DANAS_READINESS_REVIEW_TAG),
        )
    }
}
