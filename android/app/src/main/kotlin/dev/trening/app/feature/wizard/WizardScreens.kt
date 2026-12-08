package dev.trening.app.feature.wizard

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.ui.isCompactScreen
import dev.trening.designsystem.component.TgBottomAction
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgScreenHeader
import dev.trening.designsystem.component.TgStepProgress
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.WizardStep

/**
 * Ekran wizarda (T057): okvir sa indikatorom "Korak N od M", nazad i dalje, i sadržaj trenutnog koraka. Korak
 * dolazi iz sačuvanog nacrta ([WizardViewModel]); [route] određuje samo prvi korak kad nacrta još nema.
 * T064 i T075 dodaju svoje korake u [WizardStepContent] i u [WizardFlow].
 */
@Composable
internal fun WizardScreen(
    route: Wizard,
    dependencies: WizardDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    model: WizardViewModel =
        viewModel(key = "wizard") {
            WizardViewModel(
                dependencies.draftRepository,
                dependencies.app.clock,
                WizardFlow.parse(route.step),
                dependencies.completionRepository,
                dependencies::enableFolderBackup,
            )
        },
) {
    val state by model.state.collectAsStateWithLifecycle()
    val exit by rememberUpdatedState(onBack)
    val complete = state == WizardUiState.Complete
    LaunchedEffect(complete) { if (complete) exit() }
    WizardContent(
        state = state,
        title = title,
        onUpdate = model::update,
        onNext = model::next,
        onBack = model::back,
        onExit = onBack,
        backupContent = { busy -> WizardBackupStep(dependencies.backup, busy, model::finishBackup) },
        modifier = modifier,
    )
}

@Composable
internal fun WizardContent(
    state: WizardUiState,
    title: String,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    backupContent: @Composable (Boolean) -> Unit = {},
) {
    val spacing = TgTheme.spacing
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .testTag(WIZARD_SCREEN_TAG),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        when (state) {
            WizardUiState.Loading, WizardUiState.Complete ->
                WizardBodyText(stringResource(R.string.wizard_loading), Modifier.padding(spacing.gutter))
            WizardUiState.Unavailable -> UnavailableContent(title, onExit)
            is WizardUiState.Ready -> ReadyContent(state, title, onUpdate, onNext, onBack, onExit, backupContent)
        }
    }
}

@Composable
private fun UnavailableContent(
    title: String,
    onExit: () -> Unit,
) {
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(TgTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) {
        TgScreenHeader(title)
        Text(
            text = stringResource(R.string.wizard_unavailable_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        WizardBodyText(stringResource(R.string.wizard_unavailable_body))
        TgButton(
            text = stringResource(R.string.common_back),
            onClick = onExit,
            variant = TgButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ColumnScope.ReadyContent(
    state: WizardUiState.Ready,
    title: String,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onExit: () -> Unit,
    backupContent: @Composable (Boolean) -> Unit,
) {
    val spacing = TgTheme.spacing
    // Sistemsko "nazad" vraća na prethodni korak; na prvom koraku ostaje podrazumevano ponašanje.
    BackHandler(enabled = state.hasPrevious, onBack = onBack)
    TgScreenHeader(title, Modifier.padding(horizontal = spacing.gutter))
    TgStepProgress(
        step = state.position,
        totalSteps = state.total,
        modifier = Modifier.padding(horizontal = spacing.gutter),
    )
    Column(
        modifier =
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .testTag(wizardStepTag(state.step.code))
                .padding(horizontal = spacing.gutter, vertical = spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.lg),
    ) {
        Text(
            text = stepTitle(state.step),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )
        if (state.failed) WizardBodyText(stringResource(R.string.wizard_completion_failed))
        if (state.step == WizardStep.BACKUP) backupContent(state.busy) else WizardStepContent(state, onUpdate)
    }
    if (state.step == WizardStep.BACKUP) return
    TgBottomAction {
        WizardNavButtons(state, onNext, onBack, onExit)
    }
}

@Composable
private fun WizardNavButtons(
    state: WizardUiState.Ready,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onExit: () -> Unit,
) {
    val spacing = TgTheme.spacing
    // Na velikom fontu "Nazad" zauzima koliko mu treba (reč se ne lomi), a "Dalje" dobija ostatak.
    val compact = isCompactScreen()
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
        // Jedna glavna akcija po koraku: "Dalje". "Nazad" je sporedno dugme (na prvom koraku izlazi iz wizarda).
        TgButton(
            text = stringResource(R.string.common_back),
            onClick = if (state.hasPrevious) onBack else onExit,
            enabled = !state.busy,
            variant = if (state.hasPrevious) TgButtonVariant.Outline else TgButtonVariant.Ghost,
            modifier = (if (compact) Modifier else Modifier.weight(1f)).testTag(WIZARD_BACK_TAG),
        )
        TgButton(
            text =
                stringResource(
                    if (state.step ==
                        WizardStep.PROPOSAL
                    ) {
                        R.string.wizard_proposal_confirm
                    } else {
                        R.string.wizard_next
                    },
                ),
            onClick = onNext,
            enabled = state.hasNext,
            size = TgButtonSize.Large,
            modifier = Modifier.weight(if (compact) 1f else 2f).testTag(WIZARD_NEXT_TAG),
        )
    }
}

/** Sadržaj koraka; koraci iz T075 još pokazuju napomenu (njihovi odgovori ostaju sačuvani). */
@Composable
private fun WizardStepContent(
    state: WizardUiState.Ready,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
) {
    when (state.step) {
        WizardStep.GOALS -> GoalsStep(state.payload, state.today, onUpdate)
        WizardStep.PRIORITIES -> PrioritiesStep(state.payload, onUpdate)
        WizardStep.STATE -> StateStep(state.payload, onUpdate)
        WizardStep.TOLERATED -> ToleratedStep(state.payload, onUpdate)
        WizardStep.EQUIPMENT -> EquipmentStep(state.payload, onUpdate)
        WizardStep.MUSCLES -> MusclesStep(state.payload, onUpdate)
        WizardStep.SCHEDULE -> ScheduleStep(state.payload, onUpdate)
        WizardStep.HORIZON -> HorizonStep(state.payload, state.today, onUpdate)
        WizardStep.PROPOSAL -> ProposalStep(state, onUpdate)
        WizardStep.BACKUP -> Unit
    }
}

@Composable
private fun stepTitle(step: WizardStep): String =
    stringResource(
        when (step) {
            WizardStep.GOALS -> R.string.wizard_step_goals
            WizardStep.PRIORITIES -> R.string.wizard_step_priorities
            WizardStep.STATE -> R.string.wizard_step_state
            WizardStep.TOLERATED -> R.string.wizard_step_tolerated
            WizardStep.EQUIPMENT -> R.string.wizard_step_equipment
            WizardStep.MUSCLES -> R.string.wizard_step_muscles
            WizardStep.SCHEDULE -> R.string.wizard_step_schedule
            WizardStep.HORIZON -> R.string.wizard_step_horizon
            WizardStep.PROPOSAL -> R.string.wizard_step_proposal
            WizardStep.BACKUP -> R.string.wizard_step_backup
        },
    )
