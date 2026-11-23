package dev.trening.app.feature.backup

import android.system.ErrnoException
import android.system.OsConstants
import dev.trening.app.di.SessionContainer
import dev.trening.app.lock.SessionManager
import dev.trening.app.log.Logx
import dev.trening.app.time.AppClock
import dev.trening.data.backup.BackupContainer
import dev.trening.data.backup.BackupDatabaseSnapshot
import dev.trening.data.backup.BackupException
import dev.trening.data.backup.BackupFailureReason
import dev.trening.data.backup.BackupFileName
import dev.trening.data.backup.BackupPayload
import dev.trening.data.backup.KdfParams
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.AuditLogEntity
import dev.trening.data.db.mapper.AuditDetails
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.security.PasswordRead
import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.ChangeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.FileNotFoundException
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import java.security.SecureRandom
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Ko je pokrenuo izvoz; ulazi u audit kao kod (`manual` ili `scheduled`). */
enum class BackupTrigger(
    val code: String,
) {
    MANUAL("manual"),
    SCHEDULED("scheduled"),
}

/** Ishod [ExportBackupUseCase.export]. */
sealed interface BackupResult {
    /** Fajl je upisan i proveren (header i GCM tag). */
    data class Success(
        val fileName: String,
        val sizeBytes: Long,
    ) : BackupResult

    /** Izvoz nije uspeo; status je upisan u DataStore. [fileName] je fajl koji je nastao (ostaje, app ne briše). */
    data class Failure(
        val reason: BackupFailureReason,
        val fileName: String? = null,
    ) : BackupResult

    /** Sesija ili uređaj su zaključani: izvoz nije ni počeo, `backupDue` je upisan (TECH 7.4). */
    data object Locked : BackupResult
}

/** Pozajmica otvorene sesije za izvoz; produkcija je [SessionManager.withSession] (TECH 7.4, D159). */
interface BackupSessionAccess {
    /** `null` kad je zaključano. Prekid zaključavanja posle čekanja baca [CancellationException]. */
    suspend fun <T> withSession(block: suspend (SessionContainer) -> T): T?
}

class ManagerBackupSessionAccess(
    private val manager: SessionManager,
) : BackupSessionAccess {
    override suspend fun <T> withSession(block: suspend (SessionContainer) -> T): T? = manager.withSession(block)
}

/**
 * Isto što [ManagerBackupSessionAccess], ali manager se traži tek pri upotrebi: `AppContainer` tako povezuje
 * održavanje i raspored backupa bez kružnog pravljenja (`SessionManager` → hook → raspored → održavanje).
 */
class LazyBackupSessionAccess(
    private val manager: () -> SessionManager,
) : BackupSessionAccess {
    override suspend fun <T> withSession(block: suspend (SessionContainer) -> T): T? = manager().withSession(block)
}

/**
 * Izvoz šifrovanog backupa (TECH 7.1–7.5, PRD F12.2–F12.5):
 * 1. pozajmljuje sesiju ([BackupSessionAccess]);
 * 2. čita sve tabele u jednoj transakciji i ne-tajna podešavanja;
 * 3. upisuje `.tgbak` kao tok u **novi** fajl (folder) ili u prazan dokument koji je dao UI;
 * 4. ponovo čita fajl i proverava header i GCM tag ([BackupContainer.verify]);
 * 5. tek tada je uspeh: status u DataStore, audit `backup_exported`, uklanjanje zadržane kopije pre migracije.
 *
 * Nikad ne prepisuje ni briše postojeći fajl. Lozinka dolazi iz [dev.trening.data.security.BackupPasswordStore]
 * i ne ulazi ni u jednu poruku ni log. Argon2id (upis i provera) i I/O idu na [io].
 */
class ExportBackupUseCase(
    private val sessions: BackupSessionAccess,
    private val readPassword: () -> PasswordRead,
    private val storage: BackupStorage,
    private val preferences: AppPreferences,
    private val clock: AppClock,
    /** `"<versionName> (<versionCode>)"` (D99). */
    private val appVersion: String,
    private val io: CoroutineDispatcher,
    private val deleteMigrationCopies: () -> Unit = {},
    private val kdf: KdfParams = KdfParams.PRODUCTION,
    private val random: SecureRandom = SecureRandom(),
    private val readSnapshot: suspend (SessionContainer) -> BackupDatabaseSnapshot = { it.backupReader().read() },
) {
    /**
     * @param destination `null` = folder iz podešavanja (`backup_folder_uri`)
     */
    suspend fun export(
        destination: BackupDestination? = null,
        trigger: BackupTrigger = BackupTrigger.MANUAL,
    ): BackupResult {
        // Header nosi `created_at` u milisekundama; sat uređaja može imati i mikrosekunde.
        val startedAt = clock.now().truncatedTo(ChronoUnit.MILLIS)
        val result =
            try {
                sessions.withSession { session ->
                    val password =
                        when (val read = withContext(io) { readPassword() }) {
                            is PasswordRead.Present -> read.password
                            PasswordRead.DeviceLocked -> return@withSession BackupResult.Locked
                            PasswordRead.Missing, PasswordRead.Unreadable ->
                                return@withSession BackupResult.Failure(BackupFailureReason.NO_PASSWORD)
                        }
                    val target =
                        destination
                            ?: preferences.backupFolderUri.first()?.let { BackupDestination.Folder(it) }
                            ?: return@withSession BackupResult.Failure(BackupFailureReason.NO_DESTINATION)
                    exportInSession(session, password, target, startedAt, trigger)
                } ?: BackupResult.Locked
            } catch (e: CancellationException) {
                if (!currentCoroutineContext().isActive) throw e
                // Zaključavanje je prekinulo izvoz posle čekanja; ponavlja se posle sledećeg otključavanja.
                preferences.setBackupDue(true)
                BackupResult.Failure(BackupFailureReason.INTERRUPTED)
            }
        when (result) {
            is BackupResult.Success -> preferences.recordBackupSuccess(startedAt.toEpochMilli(), result.fileName)
            is BackupResult.Failure ->
                preferences.recordBackupFailure(startedAt.toEpochMilli(), result.reason.code, result.fileName)
            BackupResult.Locked -> preferences.setBackupDue(true)
        }
        return result
    }

    private suspend fun exportInSession(
        session: SessionContainer,
        password: String,
        target: BackupDestination,
        startedAt: Instant,
        trigger: BackupTrigger,
    ): BackupResult {
        val snapshot =
            try {
                readSnapshot(session)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logx.e(TAG, "backup_read_failed", e)
                return BackupResult.Failure(BackupFailureReason.READ_FAILED)
            }
        val payload =
            BackupPayload(
                schemaVersion = TreningDatabase.VERSION,
                appVersion = appVersion,
                engineVersion = ENGINE_VERSION,
                createdAtEpochMs = startedAt.toEpochMilli(),
                sourceInstallationId = snapshot.installationId,
                preferences = preferences.backedUpSnapshot(),
                tables = snapshot.tables,
            )

        var file: StoredBackupFile? = null
        val failure =
            withContext(io) {
                try {
                    val created = createTarget(target, startedAt).also { file = it }
                    val written = write(created, payload, password)
                    verify(created, password, startedAt)
                    file = created.copy(sizeBytes = written)
                    null
                } catch (e: FileNotEmpty) {
                    BackupFailureReason.FILE_NOT_EMPTY
                } catch (e: VerificationFailed) {
                    Logx.w(TAG, "backup_verification_failed", e)
                    BackupFailureReason.VERIFICATION_FAILED
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    val reason = BackupIoErrors.classify(e)
                    Logx.w(TAG, "backup_write_failed_${reason.code}", e)
                    reason
                } catch (e: OutOfMemoryError) {
                    // Argon2id traži 64 MiB; bez memorije izvoz ne uspeva, a app ne pada.
                    Logx.e(TAG, "backup_out_of_memory")
                    BackupFailureReason.UNKNOWN
                }
            }
        val stored = file
        if (failure != null) return BackupResult.Failure(failure, stored?.name)
        checkNotNull(stored) { "Uspeh bez fajla" }

        auditExport(session, startedAt, trigger, target)
        try {
            deleteMigrationCopies()
        } catch (e: Exception) {
            Logx.w(TAG, "migration_copy_cleanup_failed", e)
        }
        return BackupResult.Success(stored.name, stored.sizeBytes ?: 0L)
    }

    /** Folder: novo ime koje ne postoji. Dokument: mora da bude prazan (nikad prepisivanje). */
    private fun createTarget(
        target: BackupDestination,
        startedAt: Instant,
    ): StoredBackupFile =
        when (target) {
            is BackupDestination.Folder -> {
                val name = BackupFileName.generate(startedAt, clock.zone(), storage.listNames(target.treeUri))
                storage.createFile(target.treeUri, name)
            }
            is BackupDestination.Document -> {
                val document = storage.inspect(target.uri)
                if ((document.sizeBytes ?: 0L) > 0L) throw FileNotEmpty()
                document
            }
        }

    /** Vraća broj upisanih bajtova. */
    private fun write(
        file: StoredBackupFile,
        payload: BackupPayload,
        password: String,
    ): Long {
        var counter: CountingOutputStream? = null
        BufferedOutputStream(storage.openOutput(file.uri), BUFFER_BYTES).use { out ->
            val counting = CountingOutputStream(out).also { counter = it }
            BackupContainer.writeTo(counting, payload, password, kdf, random)
            counting.flush()
        }
        return counter?.count ?: 0L
    }

    /** Ponovo otvara fajl i proverava header i GCM tag; greške čitanja dozvole prolaze kao izuzetak. */
    private fun verify(
        file: StoredBackupFile,
        password: String,
        startedAt: Instant,
    ) {
        val header =
            try {
                BufferedInputStream(storage.openInput(file.uri), BUFFER_BYTES).use { input ->
                    BackupContainer.verify(input, password, TreningDatabase.VERSION)
                }
            } catch (e: BackupException) {
                throw VerificationFailed(e)
            } catch (e: IOException) {
                // Ne čita se ponovo, ali nije ni opozvana dozvola ni nedostupnost: fajl nije proveren.
                if (e is FileNotFoundException) throw e
                throw VerificationFailed(e)
            }
        if (header.schemaVersion != TreningDatabase.VERSION || header.createdAt != startedAt.toString()) {
            throw VerificationFailed(null)
        }
    }

    private suspend fun auditExport(
        session: SessionContainer,
        startedAt: Instant,
        trigger: BackupTrigger,
        target: BackupDestination,
    ) {
        try {
            val details =
                AuditDetails.of {
                    code("trigger", trigger.code)
                    code("destination", if (target is BackupDestination.Folder) "folder" else "document")
                }
            session.auditDao.insertAuditLog(
                AuditLogEntity(
                    entityType = AuditEntity.APP,
                    entityId = APP_ENTITY_ID,
                    event = EVENT_EXPORTED,
                    source = if (trigger == BackupTrigger.MANUAL) ChangeSource.USER else ChangeSource.SYSTEM,
                    detailsJson = details.json,
                    occurredAt = startedAt,
                    localDate = startedAt.atZone(clock.zone()).toLocalDate(),
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Fajl je već proveren i važi; propust audita se samo beleži kodom.
            Logx.w(TAG, "backup_audit_failed", e)
        }
    }

    private class FileNotEmpty : Exception()

    private class VerificationFailed(
        cause: Throwable?,
    ) : Exception(cause)

    /** Broji bajtove koji prođu; ne zatvara ništa dodatno. */
    private class CountingOutputStream(
        out: OutputStream,
    ) : FilterOutputStream(out) {
        var count = 0L
            private set

        override fun write(b: Int) {
            out.write(b)
            count++
        }

        override fun write(
            b: ByteArray,
            off: Int,
            len: Int,
        ) {
            out.write(b, off, len)
            count += len
        }
    }

    companion object {
        const val EVENT_EXPORTED = "backup_exported"
        const val APP_ENTITY_ID = 1L
        private const val TAG = "Backup"
        private const val BUFFER_BYTES = 64 * 1024
    }
}

/** Prevodi izuzetke upisa i čitanja SAF fajla u razlog neuspeha (TECH 7.3, 7.5). */
object BackupIoErrors {
    fun classify(error: Throwable): BackupFailureReason =
        when {
            error is SecurityException -> BackupFailureReason.PERMISSION_REVOKED
            hasNoSpace(error) -> BackupFailureReason.NO_SPACE
            error is FileNotFoundException || error is IllegalArgumentException ->
                BackupFailureReason.FOLDER_UNAVAILABLE
            else -> BackupFailureReason.UNKNOWN
        }

    private fun hasNoSpace(error: Throwable): Boolean =
        generateSequence(error) { it.cause }.take(MAX_CAUSE_DEPTH).any { cause ->
            (cause is ErrnoException && cause.errno == OsConstants.ENOSPC) ||
                cause.message?.contains("ENOSPC") == true ||
                cause.message?.contains("No space left", ignoreCase = true) == true
        }

    private const val MAX_CAUSE_DEPTH = 8
}
