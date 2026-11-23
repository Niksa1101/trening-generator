package dev.trening.app.feature.backup

import android.content.Context
import dev.trening.app.di.SessionContainer
import dev.trening.app.lock.AuthOutcome
import dev.trening.app.lock.CipherAuthenticator
import dev.trening.app.time.FakeAppClock
import dev.trening.data.db.TreningDatabase
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.security.BackupPasswordStore
import dev.trening.data.security.DbKeyEscrowStore
import dev.trening.data.security.DbOpenFailure
import dev.trening.data.security.OpenResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import java.io.File
import javax.crypto.Cipher

/** Lažno odobravanje foldera: pamti šta je uzeto i otpušteno. */
class FakeFolderAccess : FolderAccess {
    var allow = true
    val persisted = mutableListOf<String>()
    val released = mutableListOf<String>()

    override fun persist(uri: String): Boolean {
        if (allow) persisted += uri
        return allow
    }

    override fun release(uri: String) {
        released += uri
    }
}

/** Ključ baze bez Keystore-a; potvrdu daje [CipherAuthenticator] iz testa. */
class FakeDbKeys(
    private val key: ByteArray = ByteArray(32) { (it + 5).toByte() },
) : DbKeyProvider {
    var prompts = 0

    override suspend fun unwrapWithConfirmation(authenticator: CipherAuthenticator): OpenResult<ByteArray> {
        prompts++
        return when (authenticator.authenticate(Cipher.getInstance("AES/GCM/NoPadding"))) {
            is AuthOutcome.Success -> OpenResult.Success(key.copyOf())
            AuthOutcome.Failed -> OpenResult.Failure(DbOpenFailure.NotAuthenticated)
        }
    }
}

/** Sve što ekran Backup i "Danas" kartica koriste, sklopljeno iz lažnih delova (JVM, bez Keystore-a i SAF-a). */
class BackupFeatureWorld(
    context: Context,
    directory: File,
) {
    val db: TreningDatabase = inMemoryDatabase(context)
    val storage = FakeBackupStorage()
    val preferences = AppPreferences(InMemoryPreferencesStore())
    val clock = FakeAppClock()
    val passwordStore = BackupPasswordStore(File(directory, "keys/backup_pw.bin"), TestSecretWrapper())
    val escrowStore = DbKeyEscrowStore(File(directory, "keys/db_key_escrow.bin"))
    val alerts = RecordingAlerts()
    val sessions = FakeSessionAccess(SessionContainer(db))
    val folders = FakeFolderAccess()
    val dbKeys = FakeDbKeys()
    val automaticCalls = mutableListOf<Boolean>()
    private val scope = CoroutineScope(Job() + Dispatchers.Unconfined)

    val status = BackupStatusReader(preferences, passwordStore::exists)
    val documents = BackupDocuments(preferences, clock)

    val export =
        ExportBackupUseCase(
            sessions = sessions,
            readPassword = passwordStore::read,
            storage = storage,
            preferences = preferences,
            clock = clock,
            appVersion = "0.1.0 (1)",
            io = Dispatchers.Unconfined,
            kdf = FAST_KDF,
        )
    val runner = BackupExportRunner(export, preferences, alerts, scope)
    val changePassword =
        ChangeBackupPasswordUseCase(
            dbKeys = dbKeys,
            passwordStore = passwordStore,
            escrowStore = escrowStore,
            clock = clock,
            io = Dispatchers.Unconfined,
            kdf = FAST_KDF,
        )

    /** Potvrda identiteta koja uspeva. */
    val confirm = CipherAuthenticator { cipher -> AuthOutcome.Success(cipher) }

    internal fun viewModel(): BackupViewModel =
        BackupViewModel(
            preferences = preferences,
            status = status,
            runner = runner,
            scheduler = { automaticCalls += it },
            changePassword = changePassword,
            auditDao = { db.auditDao() },
            folders = folders,
            documents = documents,
            io = Dispatchers.Unconfined,
        )

    fun close() {
        scope.coroutineContext[Job]?.cancel()
        db.close()
    }
}
