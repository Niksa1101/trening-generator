package dev.trening.app.feature.backup

import android.app.Activity
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import dev.trening.app.time.AppClock
import dev.trening.data.backup.BackupFileName
import dev.trening.data.prefs.AppPreferences
import kotlinx.coroutines.flow.first

/** Predlog za `ACTION_CREATE_DOCUMENT`: datirano ime i poslednja lokacija kao početak pickera (TECH 7.3). */
data class BackupDocumentRequest(
    val suggestedName: String,
    val initialUri: String?,
)

/** Sastavlja [BackupDocumentRequest] iz sata i poslednje lokacije; ime je isto kao u folder režimu (`BackupFileName`). */
class BackupDocuments(
    private val preferences: AppPreferences,
    private val clock: AppClock,
) {
    suspend fun request(): BackupDocumentRequest =
        BackupDocumentRequest(
            suggestedName = BackupFileName.generate(clock.now(), clock.zone(), emptySet()),
            initialUri = preferences.backupLastLocationUri.first(),
        )
}

/** Trajna dozvola za izabrani folder (`takePersistableUriPermission`, TECH 7.3). Imena i tekst su samo URI. */
interface FolderAccess {
    /** `false` kad sistem odbije trajnu dozvolu; folder se tada ne pamti. */
    fun persist(uri: String): Boolean

    /** Otpušta dozvolu za folder koji se više ne koristi; greške se ignorišu. */
    fun release(uri: String)
}

class SafFolderAccess(
    private val resolver: ContentResolver,
) : FolderAccess {
    override fun persist(uri: String): Boolean =
        try {
            resolver.takePersistableUriPermission(
                Uri.parse(uri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            true
        } catch (_: SecurityException) {
            false
        }

    override fun release(uri: String) {
        try {
            resolver.releasePersistableUriPermission(
                Uri.parse(uri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (_: SecurityException) {
            // dozvola je već nestala
        } catch (_: IllegalArgumentException) {
            // adresa nije stabilna; nema šta da se otpusti
        }
    }
}

/** `ACTION_OPEN_DOCUMENT_TREE` sa zahtevom za trajnu dozvolu čitanja i upisa. */
class OpenBackupFolder : ActivityResultContracts.OpenDocumentTree() {
    override fun createIntent(
        context: Context,
        input: Uri?,
    ): Intent =
        super.createIntent(context, input).addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                Intent.FLAG_GRANT_PREFIX_URI_PERMISSION,
        )
}

/** `ACTION_CREATE_DOCUMENT` sa predloženim imenom i početnom lokacijom; rezultat je `null` kad korisnik odustane. */
class CreateBackupDocument : ActivityResultContract<BackupDocumentRequest, Uri?>() {
    override fun createIntent(
        context: Context,
        input: BackupDocumentRequest,
    ): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(MIME_TYPE)
            .putExtra(Intent.EXTRA_TITLE, input.suggestedName)
            .apply { input.initialUri?.let { putExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri.parse(it)) } }

    override fun parseResult(
        resultCode: Int,
        intent: Intent?,
    ): Uri? = if (resultCode == Activity.RESULT_OK) intent?.data else null

    private companion object {
        const val MIME_TYPE = "application/octet-stream"
    }
}

/** Pokretač pickera foldera; [onPick] dobija `null` kad korisnik odustane. */
@Composable
fun rememberBackupFolderPicker(onPick: (Uri?) -> Unit): () -> Unit {
    val callback by rememberUpdatedState(onPick)
    val launcher = rememberLauncherForActivityResult(OpenBackupFolder()) { callback(it) }
    return { launcher.launch(null) }
}

/** Pokretač pickera za novi backup fajl; [onPick] dobija `null` kad korisnik odustane. */
@Composable
fun rememberBackupDocumentPicker(onPick: (Uri?) -> Unit): (BackupDocumentRequest) -> Unit {
    val callback by rememberUpdatedState(onPick)
    val launcher = rememberLauncherForActivityResult(CreateBackupDocument()) { callback(it) }
    return { launcher.launch(it) }
}
