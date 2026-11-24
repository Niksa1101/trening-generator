package dev.trening.app.feature.backup

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.feature.podesavanja.RadioGroup
import dev.trening.app.feature.podesavanja.RadioOption
import dev.trening.app.format.BackupText
import dev.trening.app.format.DateFormat
import dev.trening.app.format.DateStyle
import dev.trening.app.lock.BiometricAuthenticator
import dev.trening.app.lock.CipherAuthenticator
import dev.trening.app.lock.PromptTexts
import dev.trening.data.backup.PasswordCheck
import dev.trening.data.prefs.BackupMode
import dev.trening.data.prefs.BackupOutcome
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgCardHeader
import dev.trening.designsystem.component.TgSwitch
import dev.trening.designsystem.theme.TgTheme
import java.time.Instant
import java.time.ZoneId

const val BACKUP_SCREEN_TAG = "backup_screen"
const val BACKUP_STATUS_TAG = "backup_status"
const val BACKUP_NOTICE_TAG = "backup_notice"
const val BACKUP_NOW_TAG = "backup_now"
const val BACKUP_AUTO_TAG = "backup_auto"
const val BACKUP_MODE_FOLDER_TAG = "backup_mode_folder"
const val BACKUP_MODE_FILE_TAG = "backup_mode_file"
const val BACKUP_FOLDER_BUTTON_TAG = "backup_folder_button"
const val BACKUP_PASSWORD_OPEN_TAG = "backup_password_open"
const val BACKUP_RESTORE_TAG = "backup_restore"

/**
 * Podešavanja backupa (PRD F11, F12.2–F12.6, TECH 7.3–7.5): status poslednjeg uspeha i pokušaja (uvek vidljiv),
 * odredište (folder ili "fajl po fajl"), backup lozinka (dvaput, bez oporavka), automatski nedeljni backup,
 * "Napravi backup sada" i ulaz u "Vrati iz backupa".
 */
@Composable
internal fun BackupScreen(
    dependencies: BackupDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onOpenRestore: () -> Unit = {},
    /** Potvrda identiteta za lozinku; `null` kad nema `FragmentActivity`-ja (testovi prosleđuju lažnu). */
    authenticator: CipherAuthenticator? =
        rememberBackupAuthenticator(
            stringResource(R.string.backup_prompt_title),
            stringResource(R.string.backup_prompt_subtitle),
        ),
    model: BackupViewModel =
        viewModel {
            BackupViewModel(
                preferences = dependencies.preferences,
                status = dependencies.status,
                runner = dependencies.runner,
                ensureScheduled = dependencies.scheduler::ensureWeekly,
                changePassword = dependencies.changeBackupPassword,
                auditDao = { dependencies.session.auditDao },
                folders = dependencies.folderAccess,
                documents = dependencies.documents,
            )
        },
) {
    val state by model.state.collectAsStateWithLifecycle()
    val zone = remember(dependencies) { dependencies.app.clock.zone() }
    val pickFolder = rememberBackupFolderPicker { uri -> model.folderPicked(uri?.toString()) }
    val pickDocument = rememberBackupDocumentPicker { uri -> model.documentPicked(uri?.toString()) }
    state.documentRequest?.let { request ->
        LaunchedEffect(request) {
            model.documentRequestHandled()
            pickDocument(request)
        }
    }
    var editingPassword by remember { mutableStateOf(false) }
    LaunchedEffect(state.notice) {
        if (state.notice == BackupNotice.PasswordSaved) editingPassword = false
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .testTag(BACKUP_SCREEN_TAG)
                .verticalScroll(rememberScrollState())
                .padding(TgTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) {
        TgButton(
            text = stringResource(R.string.common_back),
            variant = TgButtonVariant.Ghost,
            onClick = onBack,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.fillMaxWidth().semantics { heading() },
        )
        val facts = state.snapshot
        if (facts == null) {
            Body(stringResource(R.string.backup_loading))
        } else {
            StatusCard(facts, zone)
            state.notice?.let { Notice(it) }
            DestinationCard(facts = facts, onMode = model::setMode, onPickFolder = pickFolder)
            PasswordCard(
                hasPassword = facts.hasPassword,
                editing = editingPassword,
                saving = state.savingPassword,
                form = model.passwordForm,
                check = (state.notice as? BackupNotice.PasswordRejected)?.check,
                onToggle = { editingPassword = !editingPassword },
                onSubmit = { authenticator?.let(model::savePassword) },
            )
            TgSwitch(
                checked = facts.autoEnabled,
                onCheckedChange = model::setAutomatic,
                label = stringResource(R.string.backup_auto_label),
                description =
                    stringResource(
                        if (facts.mode == BackupMode.FOLDER) R.string.backup_auto_folder else R.string.backup_auto_file,
                    ),
                modifier = Modifier.testTag(BACKUP_AUTO_TAG),
            )
            TgButton(
                text = stringResource(if (state.running) R.string.backup_now_running else R.string.backup_now),
                onClick = model::makeBackupNow,
                enabled = !state.running && facts.hasPassword,
                size = TgButtonSize.Large,
                modifier = Modifier.fillMaxWidth().testTag(BACKUP_NOW_TAG),
            )
            if (!facts.hasPassword) Body(stringResource(R.string.backup_now_needs_password))
            TgButton(
                text = stringResource(R.string.backup_restore_entry),
                onClick = onOpenRestore,
                variant = TgButtonVariant.Outline,
                modifier = Modifier.fillMaxWidth().testTag(BACKUP_RESTORE_TAG),
            )
        }
    }
}

@Composable
private fun StatusCard(
    facts: BackupSnapshot,
    zone: ZoneId,
) {
    TgCard(
        header = { TgCardHeader(title = stringResource(R.string.backup_status_heading)) },
        modifier = Modifier.testTag(BACKUP_STATUS_TAG),
    ) {
        val success = facts.lastSuccessAtMs
        Body(
            if (success != null) {
                stringResource(R.string.backup_status_last_success, formatMoment(success, zone))
            } else {
                stringResource(R.string.backup_status_never)
            },
        )
        val attempt = facts.lastAttempt
        if (attempt == null) {
            Body(stringResource(R.string.backup_status_no_attempt))
        } else if (attempt.outcome == BackupOutcome.SUCCESS) {
            Body(stringResource(R.string.backup_status_attempt_ok, formatMoment(attempt.atEpochMs, zone)))
        } else {
            Body(stringResource(R.string.backup_status_attempt_failed, formatMoment(attempt.atEpochMs, zone)))
            TgAlert(
                title = BackupText.failureMessage(attempt.reason),
                variant = TgAlertVariant.Destructive,
            )
        }
    }
}

@Composable
private fun Notice(notice: BackupNotice) {
    val text =
        when (notice) {
            is BackupNotice.Exported -> stringResource(R.string.backup_notice_exported, notice.fileName)
            is BackupNotice.ExportFailed -> BackupText.failureMessage(notice.reasonCode)
            BackupNotice.ExportLocked -> stringResource(R.string.backup_notice_locked)
            BackupNotice.PasswordSaved -> stringResource(R.string.backup_notice_password_saved)
            is BackupNotice.PasswordRejected -> return
            BackupNotice.PasswordNotConfirmed -> stringResource(R.string.backup_notice_password_not_confirmed)
            BackupNotice.PasswordFailed -> stringResource(R.string.backup_notice_password_failed)
            BackupNotice.FolderSaved -> stringResource(R.string.backup_notice_folder_saved)
            BackupNotice.FolderNotSaved -> stringResource(R.string.backup_notice_folder_not_saved)
        }
    val bad =
        notice is BackupNotice.ExportFailed ||
            notice == BackupNotice.PasswordFailed ||
            notice == BackupNotice.FolderNotSaved
    TgAlert(
        title = text,
        variant = if (bad) TgAlertVariant.Destructive else TgAlertVariant.Default,
        modifier = Modifier.testTag(BACKUP_NOTICE_TAG).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun DestinationCard(
    facts: BackupSnapshot,
    onMode: (BackupMode) -> Unit,
    onPickFolder: () -> Unit,
) {
    TgCard(header = { TgCardHeader(title = stringResource(R.string.backup_destination_heading)) }) {
        RadioGroup {
            RadioOption(
                label = stringResource(R.string.backup_mode_folder),
                description = stringResource(R.string.backup_mode_folder_description),
                selected = facts.mode == BackupMode.FOLDER,
                onSelect = { onMode(BackupMode.FOLDER) },
                modifier = Modifier.testTag(BACKUP_MODE_FOLDER_TAG),
            )
            RadioOption(
                label = stringResource(R.string.backup_mode_file),
                description = stringResource(R.string.backup_mode_file_description),
                selected = facts.mode == BackupMode.FILE_BY_FILE,
                onSelect = { onMode(BackupMode.FILE_BY_FILE) },
                modifier = Modifier.testTag(BACKUP_MODE_FILE_TAG),
            )
        }
        if (facts.mode == BackupMode.FOLDER) {
            val folder = facts.folderUri
            Body(
                if (folder == null) {
                    stringResource(R.string.backup_folder_none)
                } else {
                    stringResource(R.string.backup_folder_current, folderLabel(folder))
                },
            )
            TgButton(
                text =
                    stringResource(
                        if (folder == null) R.string.backup_folder_choose else R.string.backup_folder_change,
                    ),
                onClick = onPickFolder,
                variant = TgButtonVariant.Outline,
                modifier = Modifier.fillMaxWidth().testTag(BACKUP_FOLDER_BUTTON_TAG),
            )
        }
    }
}

@Composable
private fun PasswordCard(
    hasPassword: Boolean,
    editing: Boolean,
    saving: Boolean,
    form: BackupPasswordFormState,
    check: PasswordCheck?,
    onToggle: () -> Unit,
    onSubmit: () -> Unit,
) {
    TgCard(header = { TgCardHeader(title = stringResource(R.string.backup_password_heading)) }) {
        Body(stringResource(if (hasPassword) R.string.backup_password_set else R.string.backup_password_not_set))
        if (editing) {
            BackupPasswordForm(
                state = form,
                submitLabel =
                    stringResource(if (saving) R.string.backup_password_saving else R.string.backup_password_save),
                onSubmit = onSubmit,
                check = check,
                enabled = !saving,
            )
        }
        TgButton(
            text =
                stringResource(
                    when {
                        editing -> R.string.backup_password_cancel
                        hasPassword -> R.string.backup_password_change
                        else -> R.string.backup_password_set_action
                    },
                ),
            onClick = {
                if (editing) form.clear()
                onToggle()
            },
            variant = TgButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth().testTag(BACKUP_PASSWORD_OPEN_TAG),
        )
    }
}

@Composable
private fun Body(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun formatMoment(
    epochMs: Long,
    zone: ZoneId,
): String {
    val moment = Instant.ofEpochMilli(epochMs).atZone(zone)
    return "${DateFormat.format(moment.toLocalDate(), DateStyle.LONG)}, %02d:%02d".format(moment.hour, moment.minute)
}

/** Čitljiva oznaka foldera iz `ACTION_OPEN_DOCUMENT_TREE` adrese (npr. `primary:Backup`); bez zdravstvenih podataka. */
internal fun folderLabel(uri: String): String = Uri.parse(uri).lastPathSegment ?: uri

/** Potvrda identiteta za postavljanje lozinke (jedan `BiometricPrompt`, TECH 6.3); `null` bez `FragmentActivity`-ja. */
@Composable
fun rememberBackupAuthenticator(
    title: String,
    subtitle: String?,
): CipherAuthenticator? {
    val context = LocalContext.current
    val texts = PromptTexts(title, subtitle)
    return remember(context, texts) { context.findFragmentActivity()?.let { BiometricAuthenticator(it, texts) } }
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? =
    when (this) {
        is FragmentActivity -> this
        is ContextWrapper -> baseContext.findFragmentActivity()
        else -> null
    }
