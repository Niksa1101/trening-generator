package dev.trening.app.feature.test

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.feature.trening.TimerBar
import dev.trening.app.feature.trening.TreningTimerHost
import dev.trening.app.feature.trening.rememberTimerPresentation
import dev.trening.app.format.DateFormat
import dev.trening.app.format.Labels
import dev.trening.app.timer.logic.TimerOwner
import dev.trening.data.repo.isRetest
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgBadge
import dev.trening.designsystem.component.TgBadgeVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgEmptyState
import dev.trening.designsystem.component.TgProgress
import dev.trening.designsystem.component.TgTextField
import dev.trening.designsystem.theme.TgIcons
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import java.util.Locale
import kotlin.math.roundToInt

const val TEST_DAN_SCREEN_TAG = "test_dan_screen"
const val TEST_DAN_LOCKED_TAG = "test_dan_locked"
const val TEST_DAN_ELBOW_TAG = "test_dan_elbow"
const val TEST_DAN_PROGRESS_TAG = "test_dan_progress"
const val TEST_DAN_MASS_FIELD_TAG = "test_dan_mass_field"
const val TEST_DAN_MASS_SAVE_TAG = "test_dan_mass_save"
const val TEST_DAN_SAFETY_TAG = "test_dan_safety"

fun testCardTag(code: String): String = "test_card:$code"

fun testEnterTag(code: String): String = "test_enter:$code"

fun testBeepStartTag(code: String): String = "test_beep_start:$code"

fun testBandRetestTag(code: String): String = "test_band_retest:$code"

private const val MASS_UNIT_G = 1000.0
private const val MASS_MAX_CHARS = 6

/**
 * Ekran `TestDan(date)` (T063, PRD F2, F19): testovi dana sa uputstvima, unos rezultata (`observed`, u lakat varijanti i
 * prijavljeni RIR), beep tajmer sa automatskim upisom nivoa, upozorenje o gumi, izvedene vrednosti i neobavezna masa.
 * Izmena je moguća do zaključavanja, koje čuva rezultate i otvara trening (T082).
 */
@Composable
internal fun TestDanScreen(
    route: TestDan,
    dependencies: TestDanDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onSafetyStop: () -> Unit = {},
    onPlanReady: () -> Unit = {},
    onCheckIn: () -> Unit = {},
    onReview: () -> Unit = {},
    viewModel: TestDanViewModel =
        viewModel(key = "test_dan:${route.date}:${route.review}") {
            TestDanViewModel(route.localDate, dependencies.repository, dependencies.timers, route.review)
        },
) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    val content by viewModel.content.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val locking by viewModel.locking.collectAsStateWithLifecycle()
    val planReady by viewModel.planReady.collectAsStateWithLifecycle()
    val currentOnPlanReady by rememberUpdatedState(onPlanReady)
    LaunchedEffect(planReady) {
        if (planReady) currentOnPlanReady()
    }
    val batteryId = (content as? TestDanContent.Ready)?.model?.batteryId
    val presentation = rememberTimerPresentation(dependencies.timers, batteryId, TimerOwner.TEST_BATTERY)
    TestDanView(
        content = content,
        message = message,
        title = title,
        callbacks =
            TestDanCallbacks(
                onBack = onBack,
                onSafetyStop = onSafetyStop,
                onRetry = viewModel::refresh,
                onDismissMessage = viewModel::dismissMessage,
                onSave = viewModel::saveResult,
                onStartBeep = viewModel::startBeep,
                onSaveMass = viewModel::saveBodyMass,
                onLockResults = { viewModel.lockResults() },
                onCheckIn = onCheckIn,
                onReview = onReview,
                onDeferRemaining = { viewModel.lockResults(deferRemaining = true) },
            ),
        timerSlot = { TimerBar(presentation) },
        modifier = modifier,
        locking = locking,
        beepActive = presentation.active != null,
    )
    TreningTimerHost(
        app = dependencies.app,
        presentation = presentation,
        onSafetyStop = onSafetyStop,
        onCheckInterval = { _, _ -> },
        // F2.3: poslednji zavrseni nivo se upisuje automatski; ispravka je ponovni unos dok baterija nije zakljucana.
        onBeepResult = { timer, level -> viewModel.onBeepResult(timer.testCode, level) },
    )
}

internal class TestDanCallbacks(
    val onBack: () -> Unit,
    val onSafetyStop: () -> Unit,
    val onRetry: () -> Unit,
    val onDismissMessage: () -> Unit,
    val onSave: (TestCard, ResultEntry) -> Unit,
    val onStartBeep: (TestCard) -> Unit,
    val onSaveMass: (Int) -> Unit,
    val onLockResults: () -> Unit,
    val onCheckIn: () -> Unit = {},
    val onReview: () -> Unit = {},
    val onDeferRemaining: () -> Unit = {},
)

@Composable
internal fun TestDanView(
    content: TestDanContent,
    message: TestDanMessage?,
    title: String,
    callbacks: TestDanCallbacks,
    modifier: Modifier = Modifier,
    timerSlot: @Composable () -> Unit = {},
    locking: Boolean = false,
    beepActive: Boolean = false,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .testTag(TEST_DAN_SCREEN_TAG),
    ) {
        TopBar(callbacks)
        when (content) {
            TestDanContent.Loading ->
                Text(
                    text = stringResource(R.string.test_dan_loading),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(TgTheme.spacing.gutter),
                )
            TestDanContent.NoBattery ->
                TgEmptyState(
                    title = stringResource(R.string.test_dan_no_battery_title),
                    description = stringResource(R.string.test_dan_no_battery_body),
                )
            TestDanContent.Problem ->
                TgEmptyState(
                    title = stringResource(R.string.test_dan_problem_title),
                    description = stringResource(R.string.test_dan_problem_body),
                )
            TestDanContent.Failed ->
                TgEmptyState(
                    title = stringResource(R.string.test_dan_error_title),
                    description = stringResource(R.string.test_dan_error_body),
                    action = {
                        TgButton(
                            text = stringResource(R.string.test_dan_retry),
                            onClick = callbacks.onRetry,
                            size = TgButtonSize.Large,
                        )
                    },
                )
            is TestDanContent.Ready -> {
                timerSlot()
                DayContent(content.model, content.blockedTests, message, title, callbacks, locking, beepActive)
            }
        }
    }
}

/** Nazad i "Prijavi bol" su uvek vidljivi (F22, F6.5); oba su kontrole od 56dp. */
@Composable
private fun TopBar(
    callbacks: TestDanCallbacks,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth().padding(horizontal = TgTheme.spacing.sm, vertical = TgTheme.spacing.sm),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
    ) {
        TgButton(
            text = stringResource(R.string.test_dan_top_back),
            onClick = callbacks.onBack,
            variant = TgButtonVariant.Ghost,
            size = TgButtonSize.Large,
            leadingIcon = TgIcons.chevronLeft,
        )
        TgButton(
            text = stringResource(R.string.test_dan_top_safety),
            onClick = callbacks.onSafetyStop,
            variant = TgButtonVariant.Outline,
            size = TgButtonSize.Large,
            leadingIcon = TgIcons.warning,
            modifier = Modifier.testTag(TEST_DAN_SAFETY_TAG),
        )
    }
}

/** Sta se unosi u listu: test i da li je to ponovni test sa gumom (prazno polje ponavljanja). */
private data class EditTarget(
    val code: TestCode,
    val fresh: Boolean,
)

@Composable
private fun ColumnScope.DayContent(
    model: TestDayModel,
    blockedTests: Set<TestCode>,
    message: TestDanMessage?,
    title: String,
    callbacks: TestDanCallbacks,
    locking: Boolean,
    beepActive: Boolean,
) {
    var editing by remember { mutableStateOf<EditTarget?>(null) }
    Column(
        modifier =
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TgTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) {
        Header(model, title)
        val canReassess = model.kind.isRetest && !model.locked && model.missingTests.any { it in blockedTests }
        if (canReassess || model.cards.any { it.code in blockedTests }) {
            TgAlert(
                title =
                    stringResource(
                        if (model.kind.isRetest) R.string.test_dan_retest_blocked else R.string.test_dan_safety_blocked,
                    ),
                variant = TgAlertVariant.Warning,
            )
        }
        if (canReassess) {
            TgButton(
                text = stringResource(R.string.test_dan_retest_reassess),
                onClick = callbacks.onCheckIn,
                enabled = !locking,
            )
            if (model.entered > 0 && !model.reviewDay) {
                TgButton(
                    text = stringResource(R.string.test_dan_retest_review),
                    onClick = callbacks.onReview,
                    variant = TgButtonVariant.Secondary,
                )
            }
            DeferRetestAction(enabled = !locking && !beepActive, onDefer = callbacks.onDeferRemaining)
        }
        if (message != null && message != TestDanMessage.LOCK_FAILED) {
            MessageBanner(message, callbacks.onDismissMessage)
        }
        if (model.locked) {
            TgAlert(
                title = stringResource(R.string.test_dan_locked_title),
                description = stringResource(R.string.test_dan_locked_body),
                variant = TgAlertVariant.Warning,
                modifier = Modifier.testTag(TEST_DAN_LOCKED_TAG),
            )
        }
        if (model.elbowMode) {
            TgAlert(
                title = stringResource(R.string.test_dan_elbow_title),
                description = stringResource(R.string.test_dan_elbow_body),
                modifier = Modifier.testTag(TEST_DAN_ELBOW_TAG),
            )
        }
        if (model.reviewDay) {
            Text(
                text = stringResource(R.string.test_dan_review_body),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        model.cards.forEach { card ->
            TestCardView(
                card = card,
                locked = model.locked || model.entriesClosed || locking || card.code in blockedTests,
                onEnter = { editing = EditTarget(card.code, fresh = false) },
                onBandRetest = { editing = EditTarget(card.code, fresh = true) },
                onStartBeep = { callbacks.onStartBeep(card) },
            )
        }
        SkippedSection(model)
        DerivedSection(model)
        if (!model.locked && !model.entriesClosed && !locking) BodyMassCard(model, callbacks.onSaveMass)
        if (message == TestDanMessage.LOCK_FAILED) MessageBanner(message, callbacks.onDismissMessage)
        if (model.canLockResults) TestResultsLockAction(model, locking, beepActive, callbacks.onLockResults)
        Spacer(Modifier.height(TgTheme.spacing.lg))
    }
    val target = editing
    val card = target?.let { t -> model.cards.firstOrNull { it.code == t.code } }
    if (target != null && card != null && !model.locked && !model.entriesClosed && !locking &&
        card.code !in blockedTests
    ) {
        ResultSheet(
            card = card,
            fresh = target.fresh,
            onDismiss = { editing = null },
            onSave = { entry ->
                editing = null
                callbacks.onSave(card, entry)
            },
        )
    }
}

@Composable
private fun Header(
    model: TestDayModel,
    title: String,
    modifier: Modifier = Modifier,
) {
    TgCard(modifier = modifier) {
        Text(
            text = if (model.reviewDay) stringResource(R.string.test_dan_review_title) else title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = DateFormat.format(model.date),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        ) {
            TgBadge(text = kindText(model.kind), variant = TgBadgeVariant.Outline)
            TgBadge(text = statusText(model.status), variant = statusVariant(model.status))
            model.dayNumber?.let { TgBadge(text = stringResource(R.string.test_dan_day_number, it)) }
        }
        if (model.required > 0) {
            val label = stringResource(R.string.test_dan_progress, model.entered, model.required)
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.testTag(TEST_DAN_PROGRESS_TAG),
            )
            TgProgress(
                progress = model.entered.toFloat() / model.required,
                contentDescription = label,
            )
        }
    }
}

@Composable
private fun kindText(kind: TestBatteryKind): String =
    stringResource(
        when (kind) {
            TestBatteryKind.INITIAL -> R.string.test_dan_kind_initial
            TestBatteryKind.RETEST -> R.string.test_dan_kind_retest
            TestBatteryKind.PARTIAL_RETEST -> R.string.test_dan_kind_partial_retest
            TestBatteryKind.CALIBRATION -> R.string.test_dan_kind_calibration
        },
    )

@Composable
private fun statusText(status: TestBatteryStatus): String =
    stringResource(
        when (status) {
            TestBatteryStatus.PLANNED -> R.string.test_dan_status_planned
            TestBatteryStatus.IN_PROGRESS -> R.string.test_dan_status_in_progress
            TestBatteryStatus.LOCKED -> R.string.test_dan_status_locked
            TestBatteryStatus.CANCELLED -> R.string.test_dan_status_cancelled
        },
    )

private fun statusVariant(status: TestBatteryStatus): TgBadgeVariant =
    when (status) {
        TestBatteryStatus.LOCKED -> TgBadgeVariant.Default
        TestBatteryStatus.IN_PROGRESS -> TgBadgeVariant.Secondary
        TestBatteryStatus.PLANNED, TestBatteryStatus.CANCELLED -> TgBadgeVariant.Outline
    }

@Composable
private fun MessageBanner(
    message: TestDanMessage,
    onDismiss: () -> Unit,
) {
    TgAlert(
        title =
            stringResource(
                when (message) {
                    TestDanMessage.LOCKED -> R.string.test_dan_message_locked
                    TestDanMessage.INVALID -> R.string.test_dan_message_invalid
                    TestDanMessage.FAILED -> R.string.test_dan_message_failed
                    TestDanMessage.BEEP_FAILED -> R.string.test_dan_message_beep_failed
                    TestDanMessage.MASS_INVALID -> R.string.test_dan_message_mass_invalid
                    TestDanMessage.LOCK_FAILED -> R.string.test_dan_message_lock_failed
                },
            ),
        variant = if (message == TestDanMessage.FAILED) TgAlertVariant.Destructive else TgAlertVariant.Warning,
        onDismiss = onDismiss,
    )
}

@Composable
private fun TestCardView(
    card: TestCard,
    locked: Boolean,
    onEnter: () -> Unit,
    onBandRetest: () -> Unit,
    onStartBeep: () -> Unit,
) {
    val code = card.code.code
    TgCard(modifier = Modifier.testTag(testCardTag(code))) {
        Text(
            text = card.title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        ) {
            TgBadge(text = stateText(card.state), variant = stateVariant(card.state))
            protocolText(card.protocol)?.let { TgBadge(text = it, variant = TgBadgeVariant.Outline) }
        }
        Text(text = card.instructions, style = MaterialTheme.typography.bodyMedium)
        card.result?.let { ResultLines(it) }
        if (card.state == TestCardState.REUSED) {
            Text(text = stringResource(R.string.test_dan_reused), style = MaterialTheme.typography.bodyMedium)
        }
        if (card.bandRetest && !locked) {
            TgAlert(
                title = stringResource(R.string.test_dan_band_title),
                description = stringResource(R.string.test_dan_band_body, card.minimum ?: 0),
                variant = TgAlertVariant.Warning,
                action = {
                    TgButton(
                        text = stringResource(R.string.test_dan_band_action),
                        onClick = onBandRetest,
                        variant = TgButtonVariant.Secondary,
                        modifier = Modifier.testTag(testBandRetestTag(code)),
                    )
                },
            )
        }
        if (!locked && card.state != TestCardState.REUSED) Actions(card, onEnter, onStartBeep)
    }
}

@Composable
private fun Actions(
    card: TestCard,
    onEnter: () -> Unit,
    onStartBeep: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        val code = card.code.code
        val done = card.state == TestCardState.DONE
        if (card.isBeep && !done) {
            TgButton(
                text = stringResource(R.string.test_dan_action_beep),
                onClick = onStartBeep,
                size = TgButtonSize.Large,
                modifier = Modifier.fillMaxWidth().testTag(testBeepStartTag(code)),
            )
        }
        val enterText =
            when {
                done -> stringResource(R.string.test_dan_action_edit)
                card.isBeep -> stringResource(R.string.test_dan_action_beep_manual)
                else -> stringResource(R.string.test_dan_action_enter)
            }
        val description =
            stringResource(
                if (done) R.string.test_dan_action_edit_for else R.string.test_dan_action_enter_for,
                card.title,
            )
        TgButton(
            text = enterText,
            onClick = onEnter,
            size = if (done || card.isBeep) TgButtonSize.Default else TgButtonSize.Large,
            variant = if (done || card.isBeep) TgButtonVariant.Outline else TgButtonVariant.Default,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag(testEnterTag(code))
                    .semantics { contentDescription = description },
        )
    }
}

@Composable
private fun ResultLines(result: TestResultView) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        val style = MaterialTheme.typography.titleMedium
        result.reps?.let { Text(stringResource(R.string.test_dan_result_reps, it), style = style) }
        result.level?.let { Text(stringResource(R.string.test_dan_result_level, it), style = style) }
        result.rir?.let { Text(stringResource(R.string.test_dan_result_rir, it), style = style) }
        // Procena nikad nije predstavljena kao izmeren rekord (F19.2).
        result.estimated?.let {
            Text(
                text = stringResource(R.string.test_dan_result_estimated, it),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        result.bandLabel?.let { Text(stringResource(R.string.test_dan_result_band, it), style = style) }
    }
}

@Composable
private fun stateText(state: TestCardState): String =
    stringResource(
        when (state) {
            TestCardState.TODO -> R.string.test_dan_state_todo
            TestCardState.DONE -> R.string.test_dan_state_done
            TestCardState.REUSED -> R.string.test_dan_state_reused
            TestCardState.DEFERRED -> R.string.test_dan_state_deferred
        },
    )

private fun stateVariant(state: TestCardState): TgBadgeVariant =
    when (state) {
        TestCardState.DONE -> TgBadgeVariant.Default
        TestCardState.REUSED -> TgBadgeVariant.Secondary
        TestCardState.DEFERRED -> TgBadgeVariant.Warning
        TestCardState.TODO -> TgBadgeVariant.Outline
    }

@Composable
private fun protocolText(protocol: TestProtocol): String? =
    when (protocol) {
        TestProtocol.SUBMAKS_RIR -> stringResource(R.string.test_dan_protocol_submax)
        TestProtocol.BEEP -> stringResource(R.string.test_dan_protocol_beep)
        TestProtocol.MAX_60S -> stringResource(R.string.test_dan_protocol_60s)
        TestProtocol.KALIBRACIJA -> stringResource(R.string.test_dan_protocol_calibration)
        TestProtocol.MAX -> null
    }

/** Odlozeni i izostavljeni testovi su samo oznaceni, bez unosa (F18.2, F2.6). */
@Composable
private fun SkippedSection(model: TestDayModel) {
    if (model.deferred.isEmpty() && model.notTested.isEmpty()) return
    TgCard {
        if (model.deferred.isNotEmpty()) {
            Text(
                text = stringResource(R.string.test_dan_deferred_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            model.deferred.forEach {
                Text(
                    text =
                        stringResource(
                            R.string.test_dan_deferred_line,
                            Labels.base(it.code),
                            it.note.orEmpty(),
                        ).trim(),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (model.notTested.isNotEmpty()) {
            Text(
                text = stringResource(R.string.test_dan_not_tested, model.notTested.joinToString { Labels.base(it) }),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Izvedene vrednosti (F2.5) su uvek oznacene kao izvedene, nikad kao izmereni rekord. */
@Composable
private fun DerivedSection(model: TestDayModel) {
    if (model.derived.isEmpty()) return
    TgCard {
        Text(
            text = stringResource(R.string.test_dan_derived_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        model.derived.forEach {
            val text =
                if (it.fromPrevious) {
                    stringResource(R.string.test_dan_derived_previous, Labels.base(it.code), it.value)
                } else {
                    stringResource(R.string.test_dan_derived_line, Labels.base(it.code), it.value, Labels.base(it.from))
                }
            Text(text = text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Neobavezna telesna masa dana (F19.1): `body_metric`, uz rezultate jer utice na bodyweight performanse. */
@Composable
private fun BodyMassCard(
    model: TestDayModel,
    onSave: (Int) -> Unit,
) {
    var text by rememberSaveable(model.bodyMassG) { mutableStateOf(model.bodyMassG?.let(::formatKg).orEmpty()) }
    val grams = parseKg(text)
    TgCard {
        Text(
            text = stringResource(R.string.test_dan_mass_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(R.string.test_dan_mass_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TgTextField(
            value = text,
            onValueChange = { text = it.take(MASS_MAX_CHARS) },
            label = stringResource(R.string.test_dan_mass_field),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.testTag(TEST_DAN_MASS_FIELD_TAG),
        )
        model.bodyMassG?.let {
            Text(
                text = stringResource(R.string.test_dan_mass_saved, formatKg(it)),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        TgButton(
            text = stringResource(R.string.test_dan_mass_save),
            onClick = { grams?.let(onSave) },
            enabled = grams != null,
            variant = TgButtonVariant.Secondary,
            modifier = Modifier.fillMaxWidth().testTag(TEST_DAN_MASS_SAVE_TAG),
        )
    }
}

/** `82500` g -> "82,5". */
internal fun formatKg(grams: Int): String = String.format(Locale.forLanguageTag("sr-Latn"), "%.1f", grams / MASS_UNIT_G)

/** "82,5" ili "82.5" -> gramima; `null` kad nije broj. Opseg proverava repozitorijum. */
internal fun parseKg(text: String): Int? =
    text
        .trim()
        .replace(',', '.')
        .toDoubleOrNull()
        ?.takeIf { it > 0 }
        ?.let { (it * MASS_UNIT_G).roundToInt() }
