package dev.trening.app.feature.backup

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.format.DateFormat
import dev.trening.app.format.DateStyle
import dev.trening.app.lock.BiometricAuthenticator
import dev.trening.app.lock.CipherAuthenticator
import dev.trening.app.lock.PromptTexts
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgCardHeader
import dev.trening.designsystem.component.TgTextField
import dev.trening.designsystem.theme.TgTheme
import java.time.Instant
import java.time.ZoneId

internal const val RESTORE_SCREEN_TAG = "restore_screen"
internal const val RESTORE_CHOOSE_TAG = "restore_choose_file"
internal const val RESTORE_PASSWORD_TAG = "restore_password"
internal const val RESTORE_CONTINUE_TAG = "restore_continue"
internal const val RESTORE_CONFIRM_TAG = "restore_confirm"
internal const val RESTORE_STATUS_TAG = "restore_status"

/** Mime tipovi za `ACTION_OPEN_DOCUMENT`: `.tgbak` nema registrovan tip, pa se nudi sve. */
private val BACKUP_MIME_TYPES = arrayOf("application/octet-stream", "*/*")

/**
 * "Vrati iz backupa" (PRD F12.7): izbor fajla (`ACTION_OPEN_DOCUMENT`), lozinka, pregled (datum, verzija,
 * broj ciklusa, poslednji trening) i potvrda sa potvrdom identiteta. Do potvrde se lokalni podaci ne menjaju.
 * Posle uspeha sesija se zamenjuje novom, pa ovaj ekran nestaje i otvara se Danas.
 */
@Composable
internal fun RestoreScreen(
    dependencies: BackupDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    RestoreContent(
        restore = dependencies.restoreBackup,
        zone = remember(dependencies) { dependencies.app.clock.zone() },
        title = title,
        modifier = modifier,
        onBack = onBack,
    )
}

/**
 * Sadržaj ekrana bez sesije: isti tok služi Podešavanjima, prvom startu ("Imam backup") i `KljucNevazi` (T070),
 * gde sesije nema. [recreateKek] pravi nov Keystore ključ umesto da koristi postojeći (samo kad stari ne važi).
 */
@Composable
internal fun RestoreContent(
    restore: RestoreBackupUseCase,
    zone: ZoneId,
    title: String,
    modifier: Modifier = Modifier,
    recreateKek: Boolean = false,
    onBack: () -> Unit = {},
    model: RestoreViewModel = viewModel { RestoreViewModel(restore, recreateKek) },
) {
    val state by model.state.collectAsStateWithLifecycle()
    val authenticator = rememberRestoreAuthenticator()
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> model.filePicked(uri) }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .testTag(RESTORE_SCREEN_TAG)
                .verticalScroll(rememberScrollState())
                .padding(TgTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) {
        TgButton(
            text = stringResource(R.string.common_back),
            variant = TgButtonVariant.Ghost,
            onClick = {
                if (state is RestoreUiState.Preview) model.cancelPreview()
                onBack()
            },
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.fillMaxWidth().semantics { heading() },
        )
        when (val current = state) {
            is RestoreUiState.Idle ->
                ChooseFile(
                    error = current.error,
                    onChoose = { picker.launch(BACKUP_MIME_TYPES) },
                )
            RestoreUiState.Inspecting ->
                Status(R.string.restore_inspecting_title, R.string.restore_inspecting_body)
            is RestoreUiState.NeedsPassword ->
                PasswordStep(
                    state = current,
                    zone = zone,
                    password = model.password,
                    onPasswordChange = model::onPasswordChange,
                    onContinue = model::continueWithPassword,
                    onOtherFile = model::reset,
                )
            RestoreUiState.Working -> Status(R.string.restore_working_title, R.string.restore_working_body)
            is RestoreUiState.Preview ->
                PreviewStep(
                    state = current,
                    zone = zone,
                    onConfirm = { authenticator?.let(model::confirm) },
                    onCancel = model::cancelPreview,
                )
            RestoreUiState.Restoring -> Status(R.string.restore_restoring_title, R.string.restore_restoring_body)
            is RestoreUiState.Failed -> Failure(current.error, onRetry = model::reset)
            RestoreUiState.Done -> Status(R.string.restore_restoring_title, R.string.restore_restoring_body)
        }
    }
}

@Composable
private fun rememberRestoreAuthenticator(): CipherAuthenticator? {
    val context = LocalContext.current
    val texts =
        PromptTexts(
            stringResource(R.string.restore_prompt_title),
            stringResource(R.string.restore_prompt_subtitle),
        )
    return remember(context, texts) { context.findFragmentActivity()?.let { BiometricAuthenticator(it, texts) } }
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? =
    when (this) {
        is FragmentActivity -> this
        is ContextWrapper -> baseContext.findFragmentActivity()
        else -> null
    }

@Composable
private fun ChooseFile(
    error: RestoreError?,
    onChoose: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        BodyText(stringResource(R.string.restore_intro))
        if (error != null) ErrorAlert(error)
        TgButton(
            text = stringResource(R.string.restore_choose_file),
            onClick = onChoose,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth().testTag(RESTORE_CHOOSE_TAG),
        )
    }
}

@Composable
private fun PasswordStep(
    state: RestoreUiState.NeedsPassword,
    zone: ZoneId,
    password: String,
    onPasswordChange: (String) -> Unit,
    onContinue: () -> Unit,
    onOtherFile: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        var visible by remember { mutableStateOf(false) }
        TgCard(header = { TgCardHeader(title = stringResource(R.string.restore_file_heading)) }) {
            BodyText(stringResource(R.string.restore_file_created, formatDate(state.createdAt, zone)))
            BodyText(stringResource(R.string.restore_file_schema, state.schemaVersion))
        }
        TgTextField(
            value = password,
            onValueChange = onPasswordChange,
            label = stringResource(R.string.restore_password_label),
            supportingText = stringResource(R.string.restore_password_hint),
            errorText = state.error?.let { stringResource(messageOf(it)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingContent = {
                TgButton(
                    text =
                        stringResource(
                            if (visible) R.string.restore_password_hide else R.string.restore_password_show,
                        ),
                    variant = TgButtonVariant.Ghost,
                    onClick = { visible = !visible },
                )
            },
            modifier = Modifier.testTag(RESTORE_PASSWORD_TAG),
        )
        TgButton(
            text = stringResource(R.string.restore_continue),
            onClick = onContinue,
            enabled = password.isNotEmpty(),
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth().testTag(RESTORE_CONTINUE_TAG),
        )
        TgButton(
            text = stringResource(R.string.restore_other_file),
            onClick = onOtherFile,
            variant = TgButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun PreviewStep(
    state: RestoreUiState.Preview,
    zone: ZoneId,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        val preview = state.prepared.preview
        TgCard(header = { TgCardHeader(title = stringResource(R.string.restore_preview_heading)) }) {
            BodyText(stringResource(R.string.restore_preview_created, formatDate(preview.backupCreatedAt, zone)))
            BodyText(stringResource(R.string.restore_preview_schema, preview.schemaVersion))
            BodyText(stringResource(R.string.restore_preview_cycles, preview.cycleCount))
            val last = preview.lastTrainingDate
            BodyText(
                if (last != null) {
                    stringResource(R.string.restore_preview_last_training, DateFormat.format(last, DateStyle.LONG))
                } else {
                    stringResource(R.string.restore_preview_no_training)
                },
            )
        }
        TgAlert(
            title = stringResource(R.string.restore_preview_warning_title),
            description = stringResource(R.string.restore_preview_warning_body),
            variant = TgAlertVariant.Destructive,
        )
        if (state.error != null) ErrorAlert(state.error)
        TgButton(
            text = stringResource(R.string.restore_confirm),
            onClick = onConfirm,
            variant = TgButtonVariant.Destructive,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth().testTag(RESTORE_CONFIRM_TAG),
        )
        TgButton(
            text = stringResource(R.string.restore_cancel),
            onClick = onCancel,
            variant = TgButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Status(
    title: Int,
    body: Int,
) {
    TgAlert(
        title = stringResource(title),
        description = stringResource(body),
        modifier = Modifier.testTag(RESTORE_STATUS_TAG).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun Failure(
    error: RestoreError,
    onRetry: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        ErrorAlert(error)
        TgButton(
            text = stringResource(R.string.restore_retry),
            onClick = onRetry,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ErrorAlert(error: RestoreError) {
    TgAlert(
        title = stringResource(R.string.restore_failed_title),
        description = stringResource(messageOf(error)),
        variant = TgAlertVariant.Destructive,
        modifier = Modifier.testTag(RESTORE_STATUS_TAG).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun BodyText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun formatDate(
    instant: Instant,
    zone: ZoneId,
): String = DateFormat.format(instant.atZone(zone).toLocalDate(), DateStyle.LONG)

/** Poruka za grešku (TECH 7.6; AT30: pogrešna lozinka i oštećen fajl su jedna poruka). */
internal fun messageOf(error: RestoreError): Int =
    when (error) {
        RestoreError.NEWER_VERSION -> R.string.restore_error_newer
        RestoreError.WRONG_PASSWORD_OR_CORRUPT -> R.string.restore_error_wrong_password
        RestoreError.UNREADABLE -> R.string.restore_error_unreadable
        RestoreError.INVALID_DATA -> R.string.restore_error_invalid
        RestoreError.STORAGE -> R.string.restore_error_storage
        RestoreError.BUSY -> R.string.restore_error_busy
        RestoreError.NOT_AUTHENTICATED -> R.string.restore_error_not_authenticated
        RestoreError.KEY_UNAVAILABLE -> R.string.restore_error_key
    }
