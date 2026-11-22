package dev.trening.app.feature.backup

import dev.trening.app.di.SessionContainer
import dev.trening.app.lock.AuthOutcome
import dev.trening.app.lock.CipherAuthenticator
import dev.trening.app.lock.SessionManager
import dev.trening.app.lock.SessionSwap
import dev.trening.app.log.Logx
import dev.trening.app.time.AppClock
import dev.trening.data.backup.BackupContainer
import dev.trening.data.backup.BackupException
import dev.trening.data.backup.KdfParams
import dev.trening.data.db.TreningDatabase
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.restore.RestoreException
import dev.trening.data.restore.RestoreFailure
import dev.trening.data.restore.RestorePreview
import dev.trening.data.restore.RestoreStager
import dev.trening.data.restore.RestoreSwap
import dev.trening.data.security.BackupPasswordStore
import dev.trening.data.security.DbKeyEscrow
import dev.trening.data.security.DbKeyEscrowStore
import dev.trening.data.security.DbOpenFailure
import dev.trening.data.security.KeyManager
import dev.trening.data.security.OpenResult
import dev.trening.data.security.wipe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.time.Instant
import javax.crypto.Cipher

/** Zašto restore nije uspeo. Svaki ishod pre zamene ostavlja lokalne podatke netaknutim (TECH 7.6.6). */
enum class RestoreError {
    /** "Backup je napravila novija verzija aplikacije, ažuriraj aplikaciju" (format ili šema, PRD F12.7). */
    NEWER_VERSION,

    /** "Pogrešna lozinka ili oštećen fajl": namerno bez razlikovanja (AT30). */
    WRONG_PASSWORD_OR_CORRUPT,

    /** Fajl ne može da se otvori ili pročita (dozvola, provajder, I/O). */
    UNREADABLE,

    /** Sadržaj ne odgovara šemi, nema šeme u APK-u ili migracija do tekuće verzije ne uspeva. */
    INVALID_DATA,

    /** Disk: privremena baza ili zamena fajlova ne može da se napravi. */
    STORAGE,

    /** Drugi restore ili zaključavanje je u toku, ili se tekuća baza nije zatvorila. */
    BUSY,

    /** Korisnik je otkazao potvrdu identiteta; ništa nije promenjeno. */
    NOT_AUTHENTICATED,

    /** Keystore ili `db_key.bin.new` ne rade; ništa nije promenjeno. */
    KEY_UNAVAILABLE,
}

/** Ishod provere zaglavlja ([RestoreBackupUseCase.inspect]), pre lozinke. */
sealed interface RestoreInspection {
    data class Ready(
        val createdAt: Instant,
        val schemaVersion: Int,
    ) : RestoreInspection

    data class Failed(
        val error: RestoreError,
    ) : RestoreInspection
}

/**
 * Backup dešifrovan i proveren, privremena baza spremna (korak 5, pregled). Drži novi ključ baze i lozinku u
 * memoriji do [RestoreBackupUseCase.commit] ili [RestoreBackupUseCase.discard]; tabele payload-a se ne drže.
 */
class PreparedRestore internal constructor(
    val preview: RestorePreview,
    internal val preferences: Map<String, JsonElement>,
    internal val dbKey: ByteArray,
    private val password: String,
) {
    internal fun password(): String = password
}

sealed interface RestorePreparation {
    data class Ready(
        val prepared: PreparedRestore,
    ) : RestorePreparation

    data class Failed(
        val error: RestoreError,
    ) : RestorePreparation
}

sealed interface RestoreCommit {
    /** Baza je zamenjena; sesija je već otvorena nad novom bazom (ili je zaključano, pa sledi običan unlock). */
    data object Done : RestoreCommit

    data class Failed(
        val error: RestoreError,
    ) : RestoreCommit
}

/** Zatvaranje sesije i zamena baze (produkcija: [SessionManager.replaceDatabase]). */
interface RestoreSessionGate {
    suspend fun <T> replaceDatabase(block: suspend () -> SessionSwap<T>): T?
}

/** Umotavanje novog ključa baze u `db_key.bin.new` (produkcija: [KeyManager]). */
interface RestoreKeyWrapper {
    /**
     * [Cipher] za umotavanje. [recreateKek] pravi novi Keystore ključ (samo kad stari ne važi, `KljucNevazi`: tada
     * i stari `db_key.bin` više ne može da se odmota), inače se koristi postojeći.
     */
    fun cipher(recreateKek: Boolean): OpenResult<Cipher>

    /** Potvrđenim [confirmed] šifrom upisuje `db_key.bin.new`; ne briše [dbKey]. */
    fun wrapPending(
        confirmed: Cipher,
        dbKey: ByteArray,
    ): OpenResult<Unit>
}

class KeyManagerRestoreKeys(
    private val keyManager: KeyManager,
    private val swap: RestoreSwap,
) : RestoreKeyWrapper {
    override fun cipher(recreateKek: Boolean): OpenResult<Cipher> {
        if (recreateKek || !keyManager.hasKek()) {
            val created = keyManager.createKek()
            if (created is OpenResult.Failure) return created
        }
        return keyManager.encryptCipher()
    }

    override fun wrapPending(
        confirmed: Cipher,
        dbKey: ByteArray,
    ): OpenResult<Unit> = keyManager.wrap(confirmed, dbKey, swap.files.pendingKeyStore)
}

/**
 * Restore iz `.tgbak` (PRD F12.7, TECH 7.6, DB 7.2). Koraci i granice:
 * - [inspect]: samo zaglavlje; noviji format ili šema se odbijaju pre lozinke i dešifrovanja.
 * - [prepare]: lozinka, Argon2id, AES-GCM, gunzip i JSON kao **tok** (bez kopija celog fajla), provera payload-a,
 *   privremena SQLCipher baza sa **novim** `dbKey` u šemi backupa, `foreign_key_check`, `integrity_check` i
 *   migracije do tekuće verzije ([RestoreStager]); vraća pregled. Do ovde se ništa lokalno ne menja, osim
 *   privremenih fajlova koje [discard] ili sledeći start brišu.
 * - [commit]: potvrda identiteta, `db_key.bin.new`, `app_meta.restored_*` i audit u privremenoj bazi, pa zatvaranje
 *   nov escrow i umotana lozinka, zatvaranje sesije i tajmera, zamena fajlova ([RestoreSwap.swap]) i `preferences`.
 *   Posao radi u [scope] procesa jer zatvaranje sesije briše ViewModel-e ekrana koji ga je pokrenuo.
 *
 * Lozinka iz backupa postaje i backup lozinka aplikacije (escrow i automatski izvoz rade odmah); korisnik je
 * menja u Backup podešavanjima (T069). Nijedan ishod ne nosi lozinku ni sadržaj backupa; ništa se ne loguje osim koda.
 */
class RestoreBackupUseCase(
    private val storage: BackupStorage,
    private val stager: RestoreStager,
    private val swap: RestoreSwap,
    private val keys: RestoreKeyWrapper,
    private val sessions: RestoreSessionGate,
    private val openSession: (ByteArray) -> OpenResult<SessionContainer>,
    private val preferences: AppPreferences,
    private val pendingPasswordStore: BackupPasswordStore,
    private val pendingEscrowStore: DbKeyEscrowStore,
    private val endTimer: suspend () -> Unit,
    private val newDbKey: () -> ByteArray,
    private val clock: AppClock,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val supportedSchemaVersion: Int = TreningDatabase.VERSION,
    private val kdf: KdfParams = KdfParams.PRODUCTION,
) {
    private val monitor = Any()
    private var preparing = false
    private var committing = false
    private var discardRequested = false
    private var current: PreparedRestore? = null

    /** Korak 1: zaglavlje. Lokalni podaci se ne diraju; lozinka još nije potrebna. */
    suspend fun inspect(uri: String): RestoreInspection =
        withContext(io) {
            try {
                val header = storage.openInput(uri).use { BackupContainer.readHeader(it, supportedSchemaVersion) }
                RestoreInspection.Ready(Instant.parse(header.createdAt), header.schemaVersion)
            } catch (e: BackupException) {
                RestoreInspection.Failed(errorOf(e))
            } catch (e: IOException) {
                Logx.w(TAG, "restore_open_failed", e)
                RestoreInspection.Failed(RestoreError.UNREADABLE)
            } catch (e: SecurityException) {
                Logx.w(TAG, "restore_open_denied", e)
                RestoreInspection.Failed(RestoreError.UNREADABLE)
            }
        }

    /**
     * Koraci 2-5. Prethodna priprema se odbacuje. Posle uspeha pozivalac mora da pozove [commit] ili [discard];
     * posle greške su privremeni fajlovi i ključ već obrisani.
     */
    suspend fun prepare(
        uri: String,
        password: String,
    ): RestorePreparation =
        withContext(io) {
            synchronized(monitor) {
                if (preparing || committing) return@withContext RestorePreparation.Failed(RestoreError.BUSY)
                preparing = true
                current?.dbKey?.wipe()
                current = null
                swap.markActive(true)
            }
            var dbKey: ByteArray? = null
            try {
                swap.discardPrepared()
                val key = newDbKey()
                dbKey = key
                val payload =
                    storage.openInput(uri).use { BackupContainer.readFrom(it, password, supportedSchemaVersion) }
                val preview = stager.stage(payload, key, clock.now().toEpochMilli())
                ensureActive()
                synchronized(monitor) {
                    if (discardRequested) return@withContext RestorePreparation.Failed(RestoreError.BUSY)
                    val prepared = PreparedRestore(preview, payload.preferences, key, password)
                    current = prepared
                    RestorePreparation.Ready(prepared)
                }
            } catch (e: BackupException) {
                RestorePreparation.Failed(errorOf(e))
            } catch (e: RestoreException) {
                Logx.w(TAG, "restore_stage_failed:${e.failure.logCode()}")
                RestorePreparation.Failed(errorOf(e.failure))
            } catch (e: IOException) {
                Logx.w(TAG, "restore_read_failed", e)
                RestorePreparation.Failed(RestoreError.UNREADABLE)
            } catch (e: SecurityException) {
                Logx.w(TAG, "restore_read_denied", e)
                RestorePreparation.Failed(RestoreError.UNREADABLE)
            } finally {
                synchronized(monitor) {
                    preparing = false
                    if (current == null || discardRequested) {
                        dbKey?.wipe()
                        clearPreparation()
                    }
                    discardRequested = false
                }
            }
        }

    /** Korisnik odustaje posle pregleda ili se ekran zatvara: privremena baza i ključ nestaju. */
    fun discard(prepared: PreparedRestore) {
        synchronized(monitor) {
            if (!preparing && !committing && current === prepared) clearPreparation()
        }
    }

    /** Ako priprema još piše privremenu bazu, njen finally je briše čim završi. */
    fun discardCurrent() {
        synchronized(monitor) {
            if (preparing || committing) {
                discardRequested = true
            } else if (current != null) {
                clearPreparation()
            }
        }
    }

    private fun clearPreparation() {
        current?.dbKey?.wipe()
        current = null
        try {
            swap.discardPrepared()
        } catch (e: IOException) {
            Logx.w(TAG, "restore_discard_failed", e)
        } finally {
            swap.markActive(false)
        }
    }

    /**
     * Koraci 6-7 (potvrđeno). Nastavlja da radi u [scope] i kad ekran nestane (zaključavanje briše ViewModel-e).
     * Pre zamene su svi neuspesi bez posledica; posle zamene preostaje primena podešavanja.
     * Otkazana potvrda ili nedostupan ključ ([RestoreError.NOT_AUTHENTICATED],
     * [RestoreError.KEY_UNAVAILABLE]) ostavljaju pripremu važećom, pa se [commit] može ponoviti; svaki drugi
     * neuspeh je konačan i briše pripremu. [recreateKek] samo za `KljucNevazi` ([RestoreKeyWrapper.cipher]).
     */
    suspend fun commit(
        prepared: PreparedRestore,
        authenticator: CipherAuthenticator,
        recreateKek: Boolean = false,
    ): RestoreCommit {
        synchronized(monitor) {
            if (preparing || committing || current !== prepared) return RestoreCommit.Failed(RestoreError.BUSY)
            committing = true
        }
        return scope.async { runCommit(prepared, authenticator, recreateKek) }.await()
    }

    private suspend fun runCommit(
        prepared: PreparedRestore,
        authenticator: CipherAuthenticator,
        recreateKek: Boolean,
    ): RestoreCommit {
        // Do umotavanja ključa priprema ostaje važeća (otkazan prompt se ponavlja bez nove lozinke); posle toga je
        // svaki ishod konačan.
        var terminal = false
        var unexpected = false
        try {
            val failure = wrapNewKey(prepared, authenticator, recreateKek)
            if (failure != null) {
                swap.discardPendingKey()
                return RestoreCommit.Failed(failure)
            }
            terminal = true

            val restoredAt = clock.now()
            try {
                withContext(io) {
                    stager.finalize(
                        prepared.dbKey,
                        prepared.preview.schemaVersion,
                        prepared.preview.backupCreatedAt,
                        restoredAt,
                        clock.zone(),
                    )
                    stageSecrets(prepared)
                }
            } catch (e: RestoreException) {
                Logx.w(TAG, "restore_finalize_failed:${e.failure.logCode()}")
                return RestoreCommit.Failed(errorOf(e.failure))
            } catch (e: IOException) {
                Logx.w(TAG, "restore_escrow_stage_failed", e)
                return RestoreCommit.Failed(RestoreError.STORAGE)
            }

            val outcome =
                sessions.replaceDatabase {
                    val replaced =
                        withContext(io) {
                            endTimer()
                            replaceFiles()
                        }
                    val session =
                        if (replaced) (openSession(prepared.dbKey.copyOf()) as? OpenResult.Success)?.value else null
                    SessionSwap(session, replaced)
                }
            if (outcome == null) return RestoreCommit.Failed(RestoreError.BUSY)
            if (!outcome) return RestoreCommit.Failed(RestoreError.STORAGE)
            withContext(io) { finishAfterSwap(prepared) }
            return RestoreCommit.Done
        } catch (e: Throwable) {
            // Neočekivan prekid usred zamene: fajlovi se ne diraju (kao da je proces ubijen), a prvi sledeći
            // start ili otključavanje ih sređuje ([RestoreSwap.settle]); brisanje bi moglo da pomeša bazu i ključ.
            unexpected = true
            throw e
        } finally {
            synchronized(monitor) {
                if (unexpected) {
                    prepared.dbKey.wipe()
                    current = null
                    swap.markActive(false)
                } else if (terminal || discardRequested) {
                    clearPreparation()
                }
                discardRequested = false
                committing = false
            }
        }
    }

    /** Korak 6.1: novi ključ u `db_key.bin.new` (jedan prompt). `null` = uspeh, inače razlog. */
    private suspend fun wrapNewKey(
        prepared: PreparedRestore,
        authenticator: CipherAuthenticator,
        recreateKek: Boolean,
    ): RestoreError? {
        val cipher =
            when (val result = withContext(io) { keys.cipher(recreateKek) }) {
                is OpenResult.Failure -> return keyError(result.failure)
                is OpenResult.Success -> result.value
            }
        val confirmed =
            when (val outcome = authenticator.authenticate(cipher)) {
                is AuthOutcome.Success -> outcome.cipher
                AuthOutcome.Failed -> return RestoreError.NOT_AUTHENTICATED
            }
        return when (val wrapped = withContext(io) { keys.wrapPending(confirmed, prepared.dbKey) }) {
            is OpenResult.Failure -> keyError(wrapped.failure)
            is OpenResult.Success -> null
        }
    }

    /** Korak 6.2-6.3: `true` kad su baza i ključ zamenjeni; I/O greška vraća staro stanje ([RestoreSwap.swap]). */
    private fun replaceFiles(): Boolean =
        try {
            swap.swap()
            true
        } catch (e: IOException) {
            Logx.w(TAG, "restore_swap_failed", e)
            false
        }

    private fun stageSecrets(prepared: PreparedRestore) {
        pendingEscrowStore.write(DbKeyEscrow.create(prepared.password(), prepared.dbKey, kdf))
        try {
            pendingPasswordStore.set(prepared.password())
        } catch (e: IOException) {
            Logx.w(TAG, "restore_password_store_failed", e)
        } catch (e: GeneralSecurityException) {
            Logx.w(TAG, "restore_password_store_failed", e)
        } catch (e: ProviderException) {
            Logx.w(TAG, "restore_password_store_failed", e)
        }
    }

    private suspend fun finishAfterSwap(prepared: PreparedRestore) {
        try {
            preferences.applyRestored(prepared.preferences)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Logx.w(TAG, "restore_preferences_failed", e)
        }
    }

    private fun keyError(failure: DbOpenFailure): RestoreError =
        if (failure == DbOpenFailure.NotAuthenticated) RestoreError.NOT_AUTHENTICATED else RestoreError.KEY_UNAVAILABLE

    private fun errorOf(error: BackupException): RestoreError =
        when (error) {
            is BackupException.NewerFormat, is BackupException.NewerSchema -> RestoreError.NEWER_VERSION
            is BackupException.WrongPasswordOrCorrupt, is BackupException.HeaderMismatch ->
                RestoreError.WRONG_PASSWORD_OR_CORRUPT
        }

    private fun errorOf(failure: RestoreFailure): RestoreError =
        when (failure) {
            is RestoreFailure.UnknownSchema,
            is RestoreFailure.InvalidData,
            is RestoreFailure.MigrationFailed,
            -> RestoreError.INVALID_DATA
            RestoreFailure.Storage -> RestoreError.STORAGE
        }

    /** Kod za log: samo vrsta greške, ništa iz backupa. */
    private fun RestoreFailure.logCode(): String =
        when (this) {
            is RestoreFailure.UnknownSchema -> "unknown_schema"
            is RestoreFailure.InvalidData -> "invalid_data"
            is RestoreFailure.MigrationFailed -> "migration"
            RestoreFailure.Storage -> "storage"
        }

    private companion object {
        const val TAG = "Restore"
    }
}

/** Produkcija: [SessionManager.replaceDatabase]. */
class ManagerRestoreSessionGate(
    private val sessionManager: SessionManager,
) : RestoreSessionGate {
    override suspend fun <T> replaceDatabase(block: suspend () -> SessionSwap<T>): T? =
        sessionManager.replaceDatabase(block)
}
