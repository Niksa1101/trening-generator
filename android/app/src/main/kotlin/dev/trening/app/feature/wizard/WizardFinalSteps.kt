package dev.trening.app.feature.wizard

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.feature.backup.BackupDependencies
import dev.trening.app.feature.backup.BackupNotice
import dev.trening.app.feature.backup.BackupPasswordForm
import dev.trening.app.feature.backup.BackupViewModel
import dev.trening.app.feature.backup.folderLabel
import dev.trening.app.feature.backup.rememberBackupAuthenticator
import dev.trening.app.feature.backup.rememberBackupFolderPicker
import dev.trening.app.format.DateFormat
import dev.trening.app.format.DateStyle
import dev.trening.app.format.Labels
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgCardTone
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.Goal

@Composable
internal fun ProposalStep(
    state: WizardUiState.Ready,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
) {
    val payload = state.payload
    val proposal = state.proposal
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        if (proposal == null) {
            WizardBodyText(stringResource(R.string.wizard_proposal_invalid))
            return@Column
        }
        val first = proposal.plan.cycles.first()
        TgCard(modifier = Modifier.fillMaxWidth(), tone = TgCardTone.Highlight) {
            for ((goal, percentage) in proposal.plan.priorities) {
                WizardBodyText(stringResource(R.string.wizard_proposal_priority, Labels.goal(goal), percentage))
            }
            Text(
                text = stringResource(R.string.wizard_proposal_first, Labels.goal(first.goal)),
                style = MaterialTheme.typography.titleLarge,
            )
            WizardBodyText(
                stringResource(
                    if (proposal.calibrating) R.string.wizard_proposal_calibration else R.string.wizard_proposal_tests,
                    proposal.tests.size,
                ),
            )
        }
        if (proposal.tests.isEmpty() &&
            !proposal.deferTests
        ) {
            WizardBodyText(stringResource(R.string.wizard_no_allowed_tests))
        }
        if (proposal.deferTests) {
            TgAlert(
                title = stringResource(R.string.wizard_tests_deferred),
                description = stringResource(R.string.wizard_tests_deferred_body),
                variant = TgAlertVariant.Warning,
            )
        }
        for (cycle in proposal.plan.cycles) {
            WizardBodyText(
                stringResource(
                    R.string.wizard_proposal_cycle,
                    Labels.goal(cycle.goal),
                    DateFormat.format(cycle.startDate, DateStyle.LONG),
                    DateFormat.format(cycle.endDate, DateStyle.LONG),
                ),
            )
        }
        val alternatives = Goal.entries.filter { it != first.goal && payload.priorities.getOrDefault(it, 0) > 0 }
        if (alternatives.isNotEmpty()) {
            WizardBodyText(stringResource(R.string.wizard_proposal_alternatives))
            for (goal in alternatives) {
                TgButton(
                    text = stringResource(R.string.wizard_proposal_choose, Labels.goal(goal)),
                    onClick = { onUpdate { it.copy(firstGoal = goal, extendHorizon = false) } },
                    enabled = !state.busy,
                    variant = TgButtonVariant.Outline,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        proposal.plan.horizonWarning?.let { warning ->
            TgAlert(
                title = stringResource(R.string.wizard_horizon_warning),
                description =
                    stringResource(
                        if (warning.fittingCycles >
                            0
                        ) {
                            R.string.wizard_horizon_fewer
                        } else {
                            R.string.wizard_horizon_first_does_not_fit
                        },
                        warning.horizonWeeks,
                        warning.requiredWeeks,
                    ),
                variant = TgAlertVariant.Warning,
            )
            TgButton(
                text =
                    stringResource(
                        R.string.wizard_horizon_extend,
                        maxOf(warning.requiredWeeks, proposal.input.horizonWeeks),
                    ),
                onClick = { onUpdate { it.copy(extendHorizon = true) } },
                enabled = !state.busy,
                variant = TgButtonVariant.Outline,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (payload.extendHorizon) {
            TgButton(
                text = stringResource(R.string.wizard_horizon_keep_original),
                onClick = { onUpdate { it.copy(extendHorizon = false) } },
                enabled = !state.busy,
                variant = TgButtonVariant.Ghost,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun WizardBackupStep(
    dependencies: BackupDependencies,
    busy: Boolean,
    onFinish: (Boolean) -> Unit,
    model: BackupViewModel =
        viewModel(key = "wizard-backup") {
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
    val authenticator =
        rememberBackupAuthenticator(
            stringResource(R.string.backup_prompt_title),
            stringResource(R.string.backup_prompt_subtitle),
        )
    val pickFolder = rememberBackupFolderPicker { model.folderPicked(it?.toString()) }
    val context = LocalContext.current
    var confirmSkip by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            val configured = pending
            pending = null
            configured?.let(onFinish)
        }

    fun finish(configured: Boolean) {
        if (pending != null) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            onFinish(configured)
        } else {
            pending = configured
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val enabled = !busy && !state.savingPassword && pending == null
    val snapshot = state.snapshot
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        if (snapshot == null) {
            WizardBodyText(stringResource(R.string.wizard_loading))
            return@Column
        }
        val folder = snapshot.folderUri
        WizardBodyText(stringResource(R.string.wizard_backup_explanation))
        if (folder != null) WizardBodyText(stringResource(R.string.wizard_backup_folder, folderLabel(folder)))
        TgButton(
            text = stringResource(R.string.wizard_backup_pick),
            onClick = pickFolder,
            enabled = enabled,
            variant = TgButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth(),
        )
        val notice = state.notice
        if (notice == BackupNotice.FolderNotSaved || notice == BackupNotice.PasswordFailed ||
            notice == BackupNotice.PasswordNotConfirmed
        ) {
            WizardBodyText(stringResource(R.string.wizard_backup_failed))
        }
        if (snapshot.hasPassword) {
            WizardBodyText(stringResource(R.string.wizard_backup_password_saved))
        } else {
            BackupPasswordForm(
                state = model.passwordForm,
                submitLabel = stringResource(R.string.wizard_backup_save_password),
                onSubmit = { authenticator?.let(model::savePassword) },
                check = (notice as? BackupNotice.PasswordRejected)?.check,
                enabled = enabled && authenticator != null,
            )
        }
        WizardBodyText(stringResource(R.string.wizard_notifications_explanation))
        if (confirmSkip) {
            TgAlert(
                title = stringResource(R.string.wizard_backup_skip_title),
                description = stringResource(R.string.wizard_backup_skip_body),
                variant = TgAlertVariant.Warning,
            )
            Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
                TgButton(
                    text = stringResource(R.string.wizard_backup_skip_confirm),
                    onClick = { finish(false) },
                    enabled = enabled,
                    variant = TgButtonVariant.Outline,
                    modifier = Modifier.fillMaxWidth(),
                )
                TgButton(
                    text = stringResource(R.string.common_back),
                    onClick = { confirmSkip = false },
                    enabled = enabled,
                    variant = TgButtonVariant.Ghost,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            TgButton(
                text = stringResource(R.string.wizard_finish),
                onClick = { finish(true) },
                enabled = enabled && folder != null && snapshot.hasPassword,
                size = TgButtonSize.Large,
                modifier = Modifier.fillMaxWidth(),
            )
            TgButton(
                text = stringResource(R.string.wizard_backup_later),
                onClick = { confirmSkip = true },
                enabled = enabled,
                variant = TgButtonVariant.Ghost,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
