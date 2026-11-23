package dev.trening.app.feature.checkin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.domain.IdempotencyKeys
import dev.trening.app.ui.PlaceholderScreen
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgEmptyState
import dev.trening.designsystem.theme.TgTheme

const val CHECKIN_SCREEN_TAG = "checkin_screen"
const val CHECKIN_CLOSE_TAG = "checkin_close"
const val CHECKIN_SAVE_TAG = "checkin_save"
const val CHECKIN_MESSAGE_TAG = "checkin_message"
const val CHECKIN_MISSING_TAG = "checkin_missing"

/**
 * Provera spremnosti (T071, PRD F16.1-F16.2): forma od nekoliko jednotap pitanja, pa ishod sa promenom dana i
 * razlogom. Ceo ekran je lokalan (bez mreže). [onReport] vodi na bezbednosni tok (`PrijaviProblem`, T079).
 */
@Composable
internal fun CheckInScreen(
    dependencies: CheckInDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onReport: () -> Unit = {},
    viewModel: CheckInViewModel =
        viewModel(
            key = "checkin",
        ) { CheckInViewModel(dependencies.actions, IdempotencyKeys(createSavedStateHandle())) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CheckInView(
        state = state,
        title = title,
        handlers =
            CheckInHandlers(
                onClose = onBack,
                onReport = onReport,
                onUpdate = viewModel::update,
                onSave = viewModel::save,
                onReduce = viewModel::reduceFurther,
                onEdit = viewModel::edit,
                onRetry = viewModel::load,
            ),
        modifier = modifier,
    )
}

internal class CheckInHandlers(
    val onClose: () -> Unit,
    val onReport: () -> Unit,
    val onUpdate: ((CheckInDraft) -> CheckInDraft) -> Unit,
    val onSave: () -> Unit,
    val onReduce: () -> Unit,
    val onEdit: () -> Unit,
    val onRetry: () -> Unit,
)

@Composable
internal fun CheckInView(
    state: CheckInState,
    title: String,
    handlers: CheckInHandlers,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .safeDrawingPadding()
                .testTag(CHECKIN_SCREEN_TAG),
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
                modifier = Modifier.testTag(CHECKIN_CLOSE_TAG),
            )
        }
        when (state) {
            CheckInState.Loading ->
                Text(
                    text = stringResource(R.string.checkin_loading),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(TgTheme.spacing.gutter),
                )
            CheckInState.Failed ->
                TgEmptyState(
                    title = stringResource(R.string.checkin_error_title),
                    description = stringResource(R.string.checkin_error_body),
                    action = {
                        TgButton(
                            text = stringResource(R.string.checkin_retry),
                            onClick = handlers.onRetry,
                            size = TgButtonSize.Large,
                        )
                    },
                )
            is CheckInState.Form -> CheckInForm(state, handlers)
            is CheckInState.Result -> CheckInResultView(state, handlers)
        }
    }
}

/** Zajednički okvir: sadržaj se skroluje, a glavna akcija ostaje zakucana uz dno (vidljiva i na fontScale 2.0). */
@Composable
internal fun CheckInFrame(
    bottom: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = TgTheme.spacing.gutter, vertical = TgTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
        ) {
            content()
        }
        Column(
            modifier = Modifier.padding(horizontal = TgTheme.spacing.gutter, vertical = TgTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        ) {
            bottom()
        }
    }
}

@Composable
internal fun MessageAlert(message: CheckInMessage?) {
    if (message == null) return
    TgAlert(
        title =
            stringResource(
                if (message ==
                    CheckInMessage.LOCKED
                ) {
                    R.string.checkin_message_locked
                } else {
                    R.string.checkin_message_failed
                },
            ),
        variant = TgAlertVariant.Warning,
        modifier = Modifier.testTag(CHECKIN_MESSAGE_TAG),
    )
}

/** Placeholder za `PostWorkout` (T016); T076 ga zamenjuje pravim ekranom. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun PostWorkoutScreen(
    route: PostWorkout,
    dependencies: CheckInDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PlaceholderScreen(
        routeName = "PostWorkout",
        title = title,
        modifier = modifier,
        details = "dayDate: ${route.dayDate}",
        onBack = onBack,
    )
}
