package dev.trening.app.feature.checkin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.data.repo.ReactiveResult
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgEmptyState
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.BodyRegion

const val POSTWORKOUT_SCREEN_TAG = "postworkout_screen"
const val POSTWORKOUT_CLOSE_TAG = "postworkout_close"
const val POSTWORKOUT_SAVE_TAG = "postworkout_save"
const val POSTWORKOUT_MISSING_TAG = "postworkout_missing"
const val POSTWORKOUT_MESSAGE_TAG = "postworkout_message"
const val POSTWORKOUT_SAVED_TAG = "postworkout_saved"
const val POSTWORKOUT_PROPOSAL_TAG = "postworkout_proposal"
const val POSTWORKOUT_DONE_TAG = "postworkout_done"
const val POSTWORKOUT_NOT_FINISHED_TAG = "postworkout_not_finished"

/**
 * Unos posle treninga (T076, PRD F5.5, F16.1): session RPE, RIR glavnih vežbi, EMOM tehnika, bol, trajanje i razlog
 * za nezabeležene serije. Svako glavno polje je jedan tap. Posle upisa ekran kaže da li je trend napravio predlog
 * koji čeka potvrdu na "Danas".
 */
@Composable
internal fun PostWorkoutScreen(
    route: PostWorkout,
    dependencies: CheckInDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onElbowPain: () -> Unit = {},
    viewModel: PostWorkoutViewModel =
        viewModel(
            key = "postworkout:${route.dayDate}",
        ) { PostWorkoutViewModel(dependencies.postWorkout, route.localDate) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    PostWorkoutView(
        state = state,
        title = title,
        handlers =
            PostWorkoutHandlers(
                onClose = onBack,
                onUpdate = viewModel::update,
                onSave = viewModel::save,
                onRetry = viewModel::load,
                onElbowPain = onElbowPain,
            ),
        modifier = modifier,
    )
}

internal class PostWorkoutHandlers(
    val onClose: () -> Unit,
    val onUpdate: ((PostWorkoutDraft) -> PostWorkoutDraft) -> Unit,
    val onSave: () -> Unit,
    val onRetry: () -> Unit,
    val onElbowPain: () -> Unit = {},
)

@Composable
internal fun PostWorkoutView(
    state: PostWorkoutState,
    title: String,
    handlers: PostWorkoutHandlers,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .safeDrawingPadding()
                .testTag(POSTWORKOUT_SCREEN_TAG),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = TgTheme.spacing.gutter, end = TgTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            TgButton(
                text = stringResource(R.string.checkin_close),
                onClick = handlers.onClose,
                variant = TgButtonVariant.Ghost,
                modifier = Modifier.testTag(POSTWORKOUT_CLOSE_TAG),
            )
        }
        when (state) {
            PostWorkoutState.Loading ->
                Text(
                    text = stringResource(R.string.postworkout_loading),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(TgTheme.spacing.gutter),
                )
            PostWorkoutState.Failed ->
                TgEmptyState(
                    title = stringResource(R.string.postworkout_error_title),
                    description = stringResource(R.string.postworkout_error_body),
                    action = {
                        TgButton(
                            text = stringResource(R.string.checkin_retry),
                            onClick = handlers.onRetry,
                            size = TgButtonSize.Large,
                        )
                    },
                )
            is PostWorkoutState.Form -> PostWorkoutForm(state, handlers)
            is PostWorkoutState.Saved -> PostWorkoutSaved(state, handlers)
            is PostWorkoutState.NotFinished ->
                TgEmptyState(
                    title = stringResource(R.string.postworkout_not_finished_title),
                    description = stringResource(R.string.postworkout_not_finished_body),
                    modifier = Modifier.testTag(POSTWORKOUT_NOT_FINISHED_TAG),
                    action = {
                        TgButton(
                            text = stringResource(R.string.postworkout_done),
                            onClick = handlers.onClose,
                            size = TgButtonSize.Large,
                        )
                    },
                )
        }
    }
}

@Composable
private fun PostWorkoutSaved(
    state: PostWorkoutState.Saved,
    handlers: PostWorkoutHandlers,
) {
    CheckInFrame(
        bottom = {
            if (state.setup.pain.any { it.region == BodyRegion.ELBOW && it.required }) {
                TgButton(
                    text = stringResource(R.string.lakat_pain_post_workout),
                    onClick = handlers.onElbowPain,
                    size = TgButtonSize.Large,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            TgButton(
                text = stringResource(R.string.postworkout_done),
                onClick = handlers.onClose,
                size = TgButtonSize.Large,
                modifier = Modifier.fillMaxWidth().testTag(POSTWORKOUT_DONE_TAG),
            )
        },
    ) {
        TgAlert(
            title = stringResource(R.string.postworkout_saved_title),
            description = stringResource(R.string.postworkout_saved_body),
            modifier = Modifier.testTag(POSTWORKOUT_SAVED_TAG),
        )
        val proposed = state.reactive as? ReactiveResult.Proposed
        if (proposed != null) {
            TgAlert(
                title = stringResource(R.string.postworkout_proposal_title),
                description = stringResource(proposalText(proposed.pause)),
                variant = TgAlertVariant.Warning,
                modifier = Modifier.testTag(POSTWORKOUT_PROPOSAL_TAG),
            )
        }
    }
}

private fun proposalText(pause: Boolean): Int =
    if (pause) R.string.postworkout_proposal_pause else R.string.postworkout_proposal_deload
