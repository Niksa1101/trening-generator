package dev.trening.app.feature.evaluacija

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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.format.DateFormat
import dev.trening.app.format.Labels
import dev.trening.data.repo.CycleEvaluation
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgCardHeader
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.fromCode
import dev.trening.engine.periodization.CycleCandidate

internal const val EVALUATION_SCREEN_TAG = "evaluation_screen"
internal const val EVALUATION_PRIMARY_TAG = "evaluation_primary"
internal const val EVALUATION_EDIT_TAG = "evaluation_edit"

@Composable
internal fun EvaluacijaRoute(
    route: Evaluacija,
    dependencies: EvaluacijaDependencies,
    onBack: () -> Unit,
    onDone: () -> Unit,
    onNewMacrocycle: () -> Unit,
    model: EvaluacijaViewModel = viewModel { EvaluacijaViewModel(route.cycleId, dependencies) },
) {
    val state by model.state.collectAsStateWithLifecycle()
    val finish by rememberUpdatedState(onDone)
    LaunchedEffect(state) {
        if (state == EvaluacijaState.Continued) finish()
    }
    val evaluation = (state as? EvaluacijaState.Ready)?.evaluation
    if (evaluation?.cycle?.status == CycleStatus.ABORTED &&
        evaluation.macrocycle.status in setOf(MacrocycleStatus.ACTIVE, MacrocycleStatus.REVIEW)
    ) {
        AbortEvaluationRoute(evaluation, dependencies, onBack, onDone)
    } else {
        EvaluacijaScreen(state, onBack, model::continueAfterRetest, model::complete, onNewMacrocycle)
    }
}

@Composable
internal fun EvaluacijaScreen(
    state: EvaluacijaState,
    onBack: () -> Unit,
    onContinue: (Goal?) -> Unit,
    onComplete: () -> Unit,
    onNewMacrocycle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = TgTheme.spacing
    val ready = state as? EvaluacijaState.Ready
    val evaluation = ready?.evaluation
    var editedGoal by rememberSaveable(evaluation?.cycle?.id) { mutableStateOf<String?>(null) }
    var editing by rememberSaveable(evaluation?.cycle?.id) { mutableStateOf(false) }
    val edited = editedGoal?.let { fromCode<Goal>(it) }
    val selected =
        evaluation?.recommendation?.candidates?.firstOrNull { it.allowed && it.goal == edited }
            ?: evaluation?.recommendation?.recommended
    val macroReview = evaluation?.macrocycleSummary
    val macroCompleted = evaluation?.macrocycle?.status == MacrocycleStatus.COMPLETED
    val title = if (macroReview == null) R.string.evaluacija_title else R.string.evaluacija_macro_title
    Column(
        modifier = modifier.fillMaxSize().testTag(EVALUATION_SCREEN_TAG).padding(spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            TgButton(text = stringResource(R.string.common_back), onClick = onBack, variant = TgButtonVariant.Ghost)
            Text(
                text = stringResource(title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            when (state) {
                EvaluacijaState.Loading, EvaluacijaState.Continued -> Text(stringResource(R.string.evaluacija_loading))
                EvaluacijaState.Unavailable -> Text(stringResource(R.string.evaluacija_unavailable))
                is EvaluacijaState.Ready -> {
                    if (state.saveFailed) {
                        TgAlert(
                            title = stringResource(R.string.evaluacija_save_failed),
                            variant = TgAlertVariant.Warning,
                        )
                    }
                    if (macroReview != null) MacrocycleSummary(macroReview)
                    if (evaluation?.plannedNext != null) {
                        RecommendedCycle(
                            evaluation = evaluation,
                            selected = selected,
                            editing = editing,
                            edited = edited != null,
                            enabled = !state.busy,
                            onEdit = { editing = !editing },
                            onSelect = { candidate ->
                                val isRecommended = candidate == evaluation.recommendation?.recommended
                                editedGoal = candidate.goal.code.takeUnless { isRecommended }
                                editing = false
                            },
                        )
                    }
                    CycleSummary(state.evaluation)
                }
            }
        }
        if (ready != null && (macroReview != null || ready.evaluation.cycle.status == CycleStatus.RETESTING)) {
            val action =
                when {
                    ready.busy -> R.string.evaluacija_saving
                    macroCompleted -> R.string.evaluacija_new_macro
                    macroReview != null -> R.string.evaluacija_complete_macro
                    else -> R.string.evaluacija_continue
                }
            TgButton(
                text = stringResource(action),
                modifier = Modifier.fillMaxWidth().testTag(EVALUATION_PRIMARY_TAG),
                size = TgButtonSize.Large,
                enabled = !ready.busy,
                onClick = {
                    when {
                        macroCompleted -> onNewMacrocycle()
                        macroReview != null -> onComplete()
                        else -> onContinue(selected?.goal)
                    }
                },
            )
        }
    }
}

@Composable
private fun RecommendedCycle(
    evaluation: CycleEvaluation,
    selected: CycleCandidate?,
    editing: Boolean,
    edited: Boolean,
    enabled: Boolean,
    onEdit: () -> Unit,
    onSelect: (CycleCandidate) -> Unit,
) {
    val recommendation = evaluation.recommendation
    val options = listOfNotNull(recommendation?.recommended) + recommendation?.alternatives.orEmpty()
    val title = if (edited) R.string.evaluacija_selected else R.string.evaluacija_recommendation
    TgCard(
        modifier = Modifier.fillMaxWidth(),
        header = {
            TgCardHeader(
                title = stringResource(title),
                description = selected?.let { Labels.goal(it.goal) } ?: stringResource(R.string.evaluacija_bridge),
            )
        },
    ) {
        if (selected == null) {
            Text(stringResource(R.string.evaluacija_bridge_details))
        } else {
            Consequences(selected, evaluation.plannedNext?.goal)
        }
        if (options.size > 1) {
            TgButton(
                text = stringResource(if (editing) R.string.common_back else R.string.evaluacija_edit),
                modifier = Modifier.testTag(EVALUATION_EDIT_TAG),
                variant = TgButtonVariant.Outline,
                enabled = enabled,
                onClick = onEdit,
            )
        }
        if (editing) {
            options.filter { it.goal != selected?.goal }.forEach { candidate ->
                TgButton(
                    text = Labels.goal(candidate.goal),
                    modifier = Modifier.fillMaxWidth(),
                    variant = TgButtonVariant.Outline,
                    enabled = enabled,
                    onClick = { onSelect(candidate) },
                )
                Consequences(candidate, evaluation.plannedNext?.goal)
            }
        }
    }
}

@Composable
private fun Consequences(
    candidate: CycleCandidate,
    planned: Goal?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        candidate.expectedEnd?.let { Text(stringResource(R.string.evaluacija_expected_end, DateFormat.format(it))) }
        if (planned != candidate.goal) Text(stringResource(R.string.evaluacija_change_goal))
        if (ReasonCode.MACROCYCLE_EXTEND in candidate.blockedBy) Text(stringResource(R.string.evaluacija_extend))
    }
}
