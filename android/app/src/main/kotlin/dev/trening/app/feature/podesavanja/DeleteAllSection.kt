package dev.trening.app.feature.podesavanja

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import dev.trening.app.R
import dev.trening.app.feature.kljuc.DataEraser
import dev.trening.app.lock.BiometricAuthenticator
import dev.trening.app.lock.CipherAuthenticator
import dev.trening.app.lock.PromptTexts
import dev.trening.app.lock.findFragmentActivity
import dev.trening.data.backup.BackupFailureReason
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgConfirmDialog
import dev.trening.designsystem.component.TgDialog
import dev.trening.designsystem.theme.TgTheme

internal const val DELETE_ALL_BUTTON_TAG = "podesavanja_podaci_delete_all"
internal const val DELETE_ALL_OFFER_TAG = "podesavanja_podaci_delete_offer"
internal const val DELETE_ALL_OFFER_BACKUP_TAG = "podesavanja_podaci_delete_offer_backup"
internal const val DELETE_ALL_OFFER_JSON_TAG = "podesavanja_podaci_delete_offer_json"
internal const val DELETE_ALL_OFFER_CONTINUE_TAG = "podesavanja_podaci_delete_offer_continue"
internal const val DELETE_ALL_STATUS_TAG = "podesavanja_podaci_delete_status"

private const val BACKUP_MIME_TYPE = "application/octet-stream"

/**
 * "Obriši sve podatke" (PRD F11, TECH 6.7, DB 7.3): prvo ponuda kopije (šifrovani backup ili JSON), zatim dijalog
 * koji kaže da se brisanje ne može vratiti i da fajlovi na Drive-u ostaju, kucanje "OBRIŠI" i biometrija.
 * [onExportJson] otvara postojeći tok JSON izvoza na ovom ekranu; [onConfirm] dobija potvrdu identiteta.
 */
@Composable
internal fun DeleteAllSection(
    state: DeleteAllState,
    suggestedBackupName: () -> String,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onPickBackupFile: (Uri?) -> Unit,
    onExportJson: () -> Unit,
    onContinue: () -> Unit,
    onConfirm: (CipherAuthenticator) -> Unit,
    modifier: Modifier = Modifier,
    authenticator: CipherAuthenticator? = rememberDeleteAuthenticator(),
) {
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BACKUP_MIME_TYPE), onPickBackupFile)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        PodesavanjaSectionHeading(stringResource(R.string.obrisi_heading))
        PodesavanjaBody(stringResource(R.string.obrisi_opis))
        TgButton(
            text = stringResource(R.string.obrisi_button),
            onClick = onStart,
            enabled = state is DeleteAllState.Idle || state is DeleteAllState.Failed,
            variant = TgButtonVariant.Destructive,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth().testTag(DELETE_ALL_BUTTON_TAG),
        )
        when (state) {
            DeleteAllState.Deleting ->
                TgAlert(
                    title = stringResource(R.string.obrisi_deleting),
                    modifier =
                        Modifier.testTag(DELETE_ALL_STATUS_TAG).semantics { liveRegion = LiveRegionMode.Polite },
                )
            is DeleteAllState.Failed ->
                TgAlert(
                    title = stringResource(R.string.obrisi_failed_title),
                    description = stringResource(failureMessage(state.reason)),
                    variant = TgAlertVariant.Destructive,
                    modifier =
                        Modifier.testTag(DELETE_ALL_STATUS_TAG).semantics { liveRegion = LiveRegionMode.Polite },
                )
            else -> Unit
        }
    }
    when (state) {
        is DeleteAllState.OfferingExport ->
            OfferDialog(
                export = state.export,
                onBackup = { picker.launch(suggestedBackupName()) },
                onJson = {
                    onCancel()
                    onExportJson()
                },
                onContinue = onContinue,
                onDismiss = onCancel,
            )
        DeleteAllState.Confirming ->
            TgConfirmDialog(
                title = stringResource(R.string.obrisi_confirm_title),
                message = stringResource(R.string.obrisi_confirm_body),
                confirmLabel = stringResource(R.string.obrisi_confirm_button),
                destructive = true,
                typedConfirmation = DataEraser.CONFIRMATION_WORD,
                onConfirm = { authenticator?.let(onConfirm) },
                onDismiss = onCancel,
            )
        else -> Unit
    }
}

@Composable
private fun OfferDialog(
    export: DeleteExport,
    onBackup: () -> Unit,
    onJson: () -> Unit,
    onContinue: () -> Unit,
    onDismiss: () -> Unit,
) {
    val writing = export == DeleteExport.Writing
    TgDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.obrisi_offer_title),
        modifier = Modifier.testTag(DELETE_ALL_OFFER_TAG),
        dismissButton = {
            TgButton(
                text = stringResource(R.string.obrisi_offer_cancel),
                onClick = onDismiss,
                enabled = !writing,
                variant = TgButtonVariant.Outline,
            )
        },
        confirmButton = {
            TgButton(
                text =
                    stringResource(
                        if (export == DeleteExport.Done) {
                            R.string.obrisi_offer_continue_saved
                        } else {
                            R.string.obrisi_offer_continue
                        },
                    ),
                onClick = onContinue,
                enabled = !writing,
                variant = if (export == DeleteExport.Done) TgButtonVariant.Default else TgButtonVariant.Destructive,
                modifier = Modifier.testTag(DELETE_ALL_OFFER_CONTINUE_TAG),
            )
        },
    ) {
        Text(stringResource(R.string.obrisi_offer_body))
        TgButton(
            text = stringResource(R.string.obrisi_offer_backup),
            onClick = onBackup,
            enabled = !writing,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth().testTag(DELETE_ALL_OFFER_BACKUP_TAG),
        )
        TgButton(
            text = stringResource(R.string.obrisi_offer_json),
            onClick = onJson,
            enabled = !writing,
            variant = TgButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth().testTag(DELETE_ALL_OFFER_JSON_TAG),
        )
        ExportStatus(export)
    }
}

@Composable
private fun ExportStatus(export: DeleteExport) {
    val modifier = Modifier.testTag(DELETE_ALL_STATUS_TAG).semantics { liveRegion = LiveRegionMode.Polite }
    when (export) {
        DeleteExport.None -> Unit
        DeleteExport.Writing -> TgAlert(title = stringResource(R.string.obrisi_export_writing), modifier = modifier)
        DeleteExport.Done ->
            TgAlert(
                title = stringResource(R.string.obrisi_export_done_title),
                description = stringResource(R.string.obrisi_export_done_body),
                modifier = modifier,
            )
        is DeleteExport.Failed ->
            TgAlert(
                title = stringResource(R.string.obrisi_export_failed_title),
                description =
                    stringResource(
                        when (export.reason) {
                            BackupFailureReason.NO_PASSWORD -> R.string.obrisi_export_failed_no_password
                            null -> R.string.obrisi_export_failed_locked
                            else -> R.string.obrisi_export_failed_other
                        },
                    ),
                variant = TgAlertVariant.Destructive,
                modifier = modifier,
            )
    }
}

internal fun failureMessage(reason: DeleteAllFailure): Int =
    when (reason) {
        DeleteAllFailure.NOT_AUTHENTICATED -> R.string.obrisi_failed_not_authenticated
        DeleteAllFailure.KEY_UNAVAILABLE -> R.string.obrisi_failed_key
        DeleteAllFailure.BUSY -> R.string.obrisi_failed_busy
        DeleteAllFailure.DATABASE_NOT_DELETED -> R.string.obrisi_failed_database
        DeleteAllFailure.KEYS_NOT_DELETED -> R.string.obrisi_failed_keys
    }

@Composable
private fun rememberDeleteAuthenticator(): CipherAuthenticator? {
    val context = LocalContext.current
    val texts =
        PromptTexts(stringResource(R.string.obrisi_prompt_title), stringResource(R.string.obrisi_prompt_subtitle))
    return remember(context, texts) { context.findFragmentActivity()?.let { BiometricAuthenticator(it, texts) } }
}
