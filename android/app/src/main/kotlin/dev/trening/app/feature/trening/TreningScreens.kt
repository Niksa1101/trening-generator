package dev.trening.app.feature.trening

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.domain.IdempotencyKeys
import dev.trening.app.feature.test.SaveOutcome
import dev.trening.app.format.DateFormat
import dev.trening.app.timer.logic.TimerOwner
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgBadge
import dev.trening.designsystem.component.TgBadgeVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgConfirmDialog
import dev.trening.designsystem.component.TgEmptyState
import dev.trening.designsystem.component.TgProgress
import dev.trening.designsystem.theme.TgIcons
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.DayType
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.RehabKind
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SkipReason
import kotlinx.coroutines.launch

const val TRENING_SCREEN_TAG = "trening_screen"
const val TRENING_SAFETY_TAG = "trening_safety"
const val TRENING_FINISH_TAG = "trening_finish"
const val TRENING_SKIP_DAY_TAG = "trening_skip_day"
const val TRENING_POST_WORKOUT_TAG = "trening_post_workout"
const val TRENING_PROGRESS_TAG = "trening_progress"

/**
 * Ekran `Trening(dayDate)` (T054, PRD F5, F9, F22): stavke po redosledu, cekiranje serije jednim tapom,
 * razlog za svako preskakanje, rehab tekst sa neobaveznom dozom i uvek dostupan bezbednosni stop.
 * Stanje je baza (`TreningViewModel` ponovo cita dan posle svake komande), pa ga vraca i novi proces.
 */
@Composable
internal fun TreningScreen(
    route: Trening,
    dependencies: TreningDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onSafetyStop: () -> Unit = {},
    onPostWorkout: () -> Unit = {},
    viewModel: TreningViewModel =
        viewModel(key = "trening:${route.dayDate}") {
            TreningViewModel(
                date = route.localDate,
                repository = dependencies.repository,
                keys = IdempotencyKeys(createSavedStateHandle()),
                setChecked = dependencies.setChecked,
                timers = dependencies.timers,
            )
        },
) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    val content by viewModel.content.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val presentation =
        rememberTimerPresentation(
            dependencies.timers,
            (content as? TreningContent.Ready)?.day?.planDayId,
            TimerOwner.PLAN_DAY,
        )
    var beepLevel by rememberSaveable { mutableStateOf<Int?>(null) }
    var beepSaved by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    TreningView(
        content = content,
        message = message,
        title = title,
        beepLevel = beepLevel,
        beepSaved = beepSaved,
        timerSlot = { TimerBar(presentation) },
        callbacks =
            TreningCallbacks(
                onBack = onBack,
                onSafetyStop = onSafetyStop,
                onPostWorkout = onPostWorkout,
                onRetry = viewModel::refresh,
                onDismissMessage = viewModel::dismissMessage,
                onSquare = viewModel::onSquare,
                onEdit = viewModel::onEdit,
                onAccessoryEdit = viewModel::onAccessoryEdit,
                onPenaltyStep = viewModel::onPenaltyStep,
                onSkipNextSet = viewModel::onSkipNextSet,
                onSkipItem = viewModel::onSkipItem,
                onSkipDay = viewModel::onSkipDay,
                onFinish = viewModel::onFinish,
                onRehab = viewModel::onRehab,
                onStartEmom = viewModel::onStartEmom,
                onStartBeep = {
                    beepLevel = null
                    beepSaved = false
                    viewModel.onStartBeep(it)
                },
            ),
        modifier = modifier,
    )
    TreningTimerHost(
        app = dependencies.app,
        presentation = presentation,
        onSafetyStop = onSafetyStop,
        onCheckInterval = viewModel::onEmomCheck,
        onBeepResult = { timer, level ->
            // F2.3: poslednji zavrseni nivo se upisuje u bateriju testova automatski (ispravka je na ekranu testa).
            beepLevel = level
            scope.launch {
                beepSaved =
                    dependencies.testResults.recordBeep(route.localDate, timer.testCode, level) == SaveOutcome.SAVED
            }
        },
    )
}

/** Sve komande koje ekran moze da zatrazi; `TreningScreen` ih vezuje za ViewModel, test za stanje. */
internal class TreningCallbacks(
    val onBack: () -> Unit,
    val onSafetyStop: () -> Unit,
    val onPostWorkout: () -> Unit,
    val onRetry: () -> Unit,
    val onDismissMessage: () -> Unit,
    val onSquare: (ItemKey, Int) -> Unit,
    val onEdit: (ItemKey, Int, Int) -> Unit,
    val onAccessoryEdit: (ItemKey, Int, AccessorySet) -> Unit = { _, _, _ -> },
    val onPenaltyStep: (ItemKey, Int) -> Unit,
    val onSkipNextSet: (ItemKey, SkipReason) -> Unit,
    val onSkipItem: (ItemKey, SkipReason) -> Unit,
    val onSkipDay: (SkipReason?) -> Unit,
    val onFinish: () -> Unit,
    val onRehab: (RehabKind, Boolean, Int?, String?) -> Unit,
    val onStartEmom: (Int) -> Unit = {},
    val onStartBeep: (Int) -> Unit = {},
)

@Composable
internal fun TreningView(
    content: TreningContent,
    message: TreningMessage?,
    title: String,
    callbacks: TreningCallbacks,
    modifier: Modifier = Modifier,
    beepLevel: Int? = null,
    beepSaved: Boolean = false,
    timerSlot: @Composable () -> Unit = {},
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .testTag(TRENING_SCREEN_TAG),
    ) {
        TopBar(callbacks)
        timerSlot()
        when (content) {
            TreningContent.Loading ->
                Text(
                    text = stringResource(R.string.trening_loading),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(TgTheme.spacing.gutter),
                )
            TreningContent.NoPlan ->
                TgEmptyState(
                    title = stringResource(R.string.trening_no_plan_title),
                    description = stringResource(R.string.trening_no_plan_body),
                )
            TreningContent.Failed ->
                TgEmptyState(
                    title = stringResource(R.string.trening_error_title),
                    description = stringResource(R.string.trening_error_body),
                    action = {
                        TgButton(
                            text = stringResource(R.string.trening_retry),
                            onClick = callbacks.onRetry,
                            size = TgButtonSize.Large,
                        )
                    },
                )
            is TreningContent.Ready -> DayContent(content.day, message, beepLevel, beepSaved, title, callbacks)
        }
    }
}

/** Nazad i bezbednosni stop su uvek vidljivi (F22, F6.5); oba su kontrole treninga od 56dp. */
@Composable
private fun TopBar(
    callbacks: TreningCallbacks,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth().padding(horizontal = TgTheme.spacing.sm, vertical = TgTheme.spacing.sm),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
    ) {
        TgButton(
            text = stringResource(R.string.trening_top_back),
            onClick = callbacks.onBack,
            variant = TgButtonVariant.Ghost,
            size = TgButtonSize.Large,
            leadingIcon = TgIcons.chevronLeft,
        )
        TgButton(
            text = stringResource(R.string.trening_action_safety),
            onClick = callbacks.onSafetyStop,
            variant = TgButtonVariant.Outline,
            size = TgButtonSize.Large,
            leadingIcon = TgIcons.warning,
            modifier = Modifier.testTag(TRENING_SAFETY_TAG),
        )
    }
}

private sealed interface Overlay {
    data class Edit(
        val key: ItemKey,
        val index: Int,
    ) : Overlay

    data class Options(
        val key: ItemKey,
    ) : Overlay

    data class Reason(
        val target: ReasonTarget,
    ) : Overlay

    data class Dose(
        val kind: RehabKind,
    ) : Overlay

    data object FinishConfirm : Overlay
}

private sealed interface ReasonTarget {
    data class NextSet(
        val key: ItemKey,
    ) : ReasonTarget

    data class Item(
        val key: ItemKey,
    ) : ReasonTarget

    data object Day : ReasonTarget
}

@Composable
private fun ColumnScope.DayContent(
    day: DayModel,
    message: TreningMessage?,
    beepLevel: Int?,
    beepSaved: Boolean,
    title: String,
    callbacks: TreningCallbacks,
) {
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    val actions =
        remember(callbacks) {
            TreningActions(
                onSquare = { key, index ->
                    val item = day.item(key)
                    if (item?.accessory != null) {
                        if (item.squares.getOrNull(index)?.isLocked == false) overlay = Overlay.Edit(key, index)
                    } else {
                        callbacks.onSquare(key, index)
                    }
                },
                onEditRequest = { key, index -> overlay = Overlay.Edit(key, index) },
                onOptions = { overlay = Overlay.Options(it) },
                onPenaltyStep = callbacks.onPenaltyStep,
                onRehabToggle = { kind, done -> callbacks.onRehab(kind, done, null, null) },
                onRehabDose = { overlay = Overlay.Dose(it) },
                onStartEmom = callbacks.onStartEmom,
                onStartBeep = callbacks.onStartBeep,
            )
        }
    Column(
        modifier =
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TgTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) {
        Header(day, title)
        message?.let { MessageBanner(it, callbacks.onDismissMessage) }
        beepLevel?.let {
            val text = if (beepSaved) R.string.trening_beep_result_saved else R.string.trening_beep_result
            TgAlert(title = stringResource(text, it))
        }
        ClosedBanner(day)
        ReadinessBanner(day)
        day.notes.forEach {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (day.dayType == DayType.ODMOR) Text(stringResource(R.string.trening_day_type_rest))
        if (day.dayType == DayType.TEST) Text(stringResource(R.string.trening_day_type_test))
        day.blocks.forEach { BlockCard(it, day, actions) }
        Spacer(Modifier.height(TgTheme.spacing.sm))
    }
    BottomBar(
        day = day,
        callbacks = callbacks,
        onFinish = {
            if (day.progress.missing > 0) overlay = Overlay.FinishConfirm else callbacks.onFinish()
        },
        onSkipDay = { overlay = Overlay.Reason(ReasonTarget.Day) },
    )
    Overlays(day, overlay, callbacks, onClose = { overlay = null }, onOverlay = { overlay = it })
}

@Composable
private fun Header(
    day: DayModel,
    title: String,
    modifier: Modifier = Modifier,
) {
    TgCard(modifier = modifier) {
        Text(
            text = day.title.ifBlank { title },
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = DateFormat.format(day.date),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TgBadge(text = statusText(day.status), variant = statusVariant(day.status))
        if (day.hasSets) {
            val progress = day.progress
            val label = stringResource(R.string.trening_progress_done, progress.done, progress.required)
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.testTag(TRENING_PROGRESS_TAG).semantics { liveRegion = LiveRegionMode.Polite },
            )
            TgProgress(
                progress = if (progress.required > 0) progress.done.toFloat() / progress.required else 0f,
                contentDescription = label,
            )
            if (progress.cancelled > 0) {
                Text(
                    text = stringResource(R.string.trening_progress_cancelled, progress.cancelled),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun statusText(status: SessionStatus): String =
    stringResource(
        when (status) {
            SessionStatus.PLANNED, SessionStatus.READY, SessionStatus.ADJUSTED -> R.string.trening_status_planned
            SessionStatus.IN_PROGRESS -> R.string.trening_status_in_progress
            SessionStatus.COMPLETED -> R.string.trening_status_completed
            SessionStatus.PARTIAL -> R.string.trening_status_partial
            SessionStatus.SKIPPED -> R.string.trening_status_skipped
        },
    )

private fun statusVariant(status: SessionStatus): TgBadgeVariant =
    when (status) {
        SessionStatus.COMPLETED -> TgBadgeVariant.Default
        SessionStatus.PARTIAL -> TgBadgeVariant.Warning
        SessionStatus.IN_PROGRESS -> TgBadgeVariant.Secondary
        SessionStatus.PLANNED, SessionStatus.READY, SessionStatus.ADJUSTED, SessionStatus.SKIPPED ->
            TgBadgeVariant.Outline
    }

@Composable
private fun MessageBanner(
    message: TreningMessage,
    onDismiss: () -> Unit,
) {
    TgAlert(
        title =
            stringResource(
                when (message) {
                    TreningMessage.STALE -> R.string.trening_message_stale
                    TreningMessage.FAILED -> R.string.trening_message_failed
                    TreningMessage.NOT_ALLOWED -> R.string.trening_message_not_allowed
                },
            ),
        variant = if (message == TreningMessage.FAILED) TgAlertVariant.Destructive else TgAlertVariant.Warning,
        onDismiss = onDismiss,
    )
}

@Composable
private fun ClosedBanner(day: DayModel) {
    when (day.status) {
        SessionStatus.SKIPPED ->
            TgAlert(
                title = stringResource(R.string.trening_skipped_title),
                description =
                    day.skipReason?.let {
                        stringResource(R.string.trening_skipped_reason, stringResource(it.labelRes()))
                    },
            )
        SessionStatus.COMPLETED, SessionStatus.PARTIAL ->
            TgAlert(
                title = stringResource(R.string.trening_closed_title),
                description = stringResource(R.string.trening_closed_body),
            )
        else -> Unit
    }
}

/** Crvena provera spremnosti (T071, F16.2): bez intenzivnog rada, uz reč, a ne samo boju. */
@Composable
private fun ReadinessBanner(day: DayModel) {
    if (day.readiness != ReadinessStatus.RED || day.closed) return
    TgAlert(
        title = stringResource(R.string.checkin_status_red),
        description = stringResource(R.string.checkin_red_body),
        variant = TgAlertVariant.Destructive,
    )
}

/** Jedna primarna akcija po stanju dana (F22.2); "Gotovo" vraca na prethodni ekran. */
@Composable
private fun BottomBar(
    day: DayModel,
    callbacks: TreningCallbacks,
    onFinish: () -> Unit,
    onSkipDay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val open = !day.closed && day.status != SessionStatus.IN_PROGRESS
    val showFinish = day.status == SessionStatus.IN_PROGRESS && day.progress.done > 0
    val showSkip = open && day.hasSets && day.progress.done == 0
    val afterWorkout = day.status == SessionStatus.COMPLETED || day.status == SessionStatus.PARTIAL
    val showDone = day.closed || !day.hasSets
    if (!(showFinish || showSkip || showDone)) return
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = TgTheme.spacing.gutter, vertical = TgTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (showFinish) {
            TgButton(
                text = stringResource(R.string.trening_action_finish),
                onClick = onFinish,
                size = TgButtonSize.Large,
                modifier = Modifier.fillMaxWidth().testTag(TRENING_FINISH_TAG),
            )
        }
        if (showSkip) {
            TgButton(
                text = stringResource(R.string.trening_action_skip_day),
                onClick = onSkipDay,
                size = TgButtonSize.Large,
                variant = TgButtonVariant.Outline,
                modifier = Modifier.fillMaxWidth().testTag(TRENING_SKIP_DAY_TAG),
            )
        }
        if (afterWorkout) {
            TgButton(
                text = stringResource(R.string.trening_action_post_workout),
                onClick = callbacks.onPostWorkout,
                size = TgButtonSize.Large,
                modifier = Modifier.fillMaxWidth().testTag(TRENING_POST_WORKOUT_TAG),
            )
        }
        if (showDone) {
            TgButton(
                text = stringResource(R.string.trening_action_done),
                onClick = callbacks.onBack,
                size = TgButtonSize.Large,
                variant = if (afterWorkout) TgButtonVariant.Outline else TgButtonVariant.Default,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun Overlays(
    day: DayModel,
    overlay: Overlay?,
    callbacks: TreningCallbacks,
    onClose: () -> Unit,
    onOverlay: (Overlay) -> Unit,
) {
    when (overlay) {
        null -> Unit
        is Overlay.Edit -> {
            val item = day.item(overlay.key)
            val square = item?.squares?.getOrNull(overlay.index)
            if (item == null || square == null) {
                LaunchedEffect(overlay, onClose) { onClose() }
            } else if (item.accessory != null) {
                AccessorySetSheet(item, square, onSave = {
                    callbacks.onAccessoryEdit(overlay.key, overlay.index, it)
                    onClose()
                }, onDismiss = onClose)
            } else {
                EditSetSheet(
                    item = item,
                    square = square,
                    onSave = {
                        callbacks.onEdit(overlay.key, overlay.index, it)
                        onClose()
                    },
                    onDismiss = onClose,
                )
            }
        }
        is Overlay.Options -> {
            val item = day.item(overlay.key)
            if (item == null) {
                LaunchedEffect(overlay, onClose) { onClose() }
            } else {
                ItemOptionsSheet(
                    item = item,
                    onCant = { onOverlay(Overlay.Reason(ReasonTarget.NextSet(overlay.key))) },
                    onSkipItem = { onOverlay(Overlay.Reason(ReasonTarget.Item(overlay.key))) },
                    onPain = {
                        onClose()
                        callbacks.onSafetyStop()
                    },
                    onDismiss = onClose,
                )
            }
        }
        is Overlay.Reason ->
            SkipReasonSheet(
                title =
                    stringResource(
                        if (overlay.target == ReasonTarget.Day) {
                            R.string.trening_skip_day_title
                        } else {
                            R.string.trening_skip_title
                        },
                    ),
                onReason = { reason ->
                    when (val target = overlay.target) {
                        is ReasonTarget.NextSet -> callbacks.onSkipNextSet(target.key, reason)
                        is ReasonTarget.Item -> callbacks.onSkipItem(target.key, reason)
                        ReasonTarget.Day -> callbacks.onSkipDay(reason)
                    }
                    onClose()
                },
                onDismiss = onClose,
            )
        is Overlay.Dose -> {
            val block = day.blocks.firstOrNull { it.rehab?.kind == overlay.kind }
            val rehab = block?.rehab
            if (rehab == null) {
                LaunchedEffect(overlay, onClose) { onClose() }
            } else {
                RehabDoseSheet(
                    rehab = rehab,
                    name = block.title,
                    onSave = { minutes, note ->
                        callbacks.onRehab(overlay.kind, true, minutes, note)
                        onClose()
                    },
                    onDismiss = onClose,
                )
            }
        }
        Overlay.FinishConfirm ->
            TgConfirmDialog(
                title = stringResource(R.string.trening_finish_title),
                message = stringResource(R.string.trening_finish_body, day.progress.done, day.progress.required),
                confirmLabel = stringResource(R.string.trening_finish_confirm),
                dismissLabel = stringResource(R.string.trening_finish_continue),
                onConfirm = {
                    onClose()
                    callbacks.onFinish()
                },
                onDismiss = onClose,
            )
    }
}
