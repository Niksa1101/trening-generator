package dev.trening.app.feature.podesavanja

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.feature.kljuc.DataEraser
import dev.trening.app.feature.podesavanja.export.JsonExportFailure
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgConfirmDialog

internal const val EXPORT_BUTTON_TAG = "podesavanja_podaci_export"
internal const val EXPORT_STATUS_TAG = "podesavanja_podaci_export_status"

/**
 * Podaci: nešifrovan JSON izvoz svih tabela (PRD F10, TECH 6.7). Dugme otvara upozorenje da fajl **nije
 * šifrovan**; tek posle jedne potvrde otvara se sistemski picker (`ACTION_CREATE_DOCUMENT`), a sadržaj se čita
 * i upisuje tek kad korisnik izabere fajl.
 */
@Composable
internal fun PodaciScreen(
    dependencies: PodesavanjaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    model: JsonExportViewModel =
        viewModel { JsonExportViewModel(dependencies.exportJson, dependencies::suggestedExportName) },
    deleteModel: DeleteAllViewModel =
        viewModel {
            DeleteAllViewModel(
                { dependencies.deleteAllData },
                dependencies::exportBackupTo,
                dependencies::suggestedBackupName,
            )
        },
) {
    val state = model.state.collectAsStateWithLifecycle().value
    val deleteState = deleteModel.state.collectAsStateWithLifecycle().value
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(JSON_MIME_TYPE)) { target ->
            model.filePicked(target)
        }
    if (state == JsonExportState.ChoosingFile) {
        LaunchedEffect(Unit) {
            model.pickerOpened()
            picker.launch(model.suggestedFileName())
        }
    }
    PodesavanjaPage(title = title, routeName = "Podaci", modifier = modifier, onBack = onBack) {
        PodesavanjaSectionHeading(stringResource(R.string.podesavanja_podaci_export_heading))
        PodesavanjaBody(stringResource(R.string.podesavanja_podaci_export_opis))
        TgButton(
            text = stringResource(R.string.podesavanja_podaci_export_button),
            onClick = model::request,
            enabled = state !is JsonExportState.Writing,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth().testTag(EXPORT_BUTTON_TAG),
        )
        ExportStatus(state)
        DeleteAllSection(
            state = deleteState,
            suggestedBackupName = deleteModel::suggestedBackupFileName,
            onStart = deleteModel::start,
            onCancel = deleteModel::cancel,
            onPickBackupFile = deleteModel::backupFilePicked,
            onExportJson = model::request,
            onContinue = deleteModel::continueToConfirmation,
            onConfirm = { deleteModel.confirm(DataEraser.CONFIRMATION_WORD, it) },
        )
    }
    if (state == JsonExportState.Confirming) {
        TgConfirmDialog(
            title = stringResource(R.string.podesavanja_podaci_export_warning_title),
            message = stringResource(R.string.podesavanja_podaci_export_warning_body),
            confirmLabel = stringResource(R.string.podesavanja_podaci_export_confirm),
            onConfirm = model::confirm,
            onDismiss = model::dismiss,
        )
    }
}

@Composable
private fun ExportStatus(state: JsonExportState) {
    val statusModifier = Modifier.testTag(EXPORT_STATUS_TAG).semantics { liveRegion = LiveRegionMode.Polite }
    when (state) {
        JsonExportState.Writing ->
            TgAlert(title = stringResource(R.string.podesavanja_podaci_export_writing), modifier = statusModifier)
        JsonExportState.Done ->
            TgAlert(
                title = stringResource(R.string.podesavanja_podaci_export_done_title),
                description = stringResource(R.string.podesavanja_podaci_export_done_body),
                modifier = statusModifier,
            )
        is JsonExportState.Failed ->
            TgAlert(
                title = stringResource(R.string.podesavanja_podaci_export_failed_title),
                description =
                    stringResource(
                        when (state.reason) {
                            JsonExportFailure.LOCKED -> R.string.podesavanja_podaci_export_failed_locked
                            JsonExportFailure.READ_FAILED -> R.string.podesavanja_podaci_export_failed_read
                            JsonExportFailure.WRITE_FAILED -> R.string.podesavanja_podaci_export_failed_write
                        },
                    ),
                variant = TgAlertVariant.Destructive,
                modifier = statusModifier,
            )
        else -> Unit
    }
}

private const val JSON_MIME_TYPE = "application/json"
