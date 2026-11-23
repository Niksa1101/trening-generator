package dev.trening.app.lock

import dev.trening.app.di.SessionContainer
import dev.trening.data.db.TreningDatabase
import dev.trening.data.restore.RestoreSwap
import dev.trening.data.restore.SettleResult
import dev.trening.data.security.DatabaseOpener
import dev.trening.data.security.DbOpenFailure
import dev.trening.data.security.KeyManager
import dev.trening.data.security.OpenResult
import dev.trening.data.security.wipe
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.crypto.Cipher

/** Ishod potvrde identiteta za jednu operaciju nad ključem. */
sealed interface AuthOutcome {
    /** [cipher] je potvrđen (isti objekat koji je prosleđen kao `CryptoObject`). */
    data class Success(
        val cipher: Cipher,
    ) : AuthOutcome

    /** Korisnik je otkazao ili je prompt istekao ili je sistem odbio (nije kvar ključa). */
    data object Failed : AuthOutcome
}

/** `BiometricPrompt` sa `CryptoObject` (produkcija: [BiometricAuthenticator]; testovi: lažni). */
fun interface CipherAuthenticator {
    suspend fun authenticate(cipher: Cipher): AuthOutcome
}

/**
 * Pravi i otključava sesiju (TECH 6.2): ključ → potvrda → baza → [SessionContainer]. Zaseban interfejs da bi
 * `SessionManager` bio proverljiv bez Keystore-a i SQLCipher-a (lažni opener).
 */
interface SessionOpener {
    /** `true` ako postoji umotan ključ ili fajl baze: tada nije prvi start, nego se otključava. */
    fun hasStoredKey(): Boolean

    /** Prvi start: novi KEK i ključ baze, potvrda, umotavanje, prazna baza. */
    suspend fun create(authenticator: CipherAuthenticator): OpenResult<SessionContainer>

    /** Otključavanje: potvrda, odmotavanje ključa, otvaranje baze. */
    suspend fun unlock(authenticator: CipherAuthenticator): OpenResult<SessionContainer>

    /**
     * Oporavak `KljucNevazi` (T070, opcija a): [dbKey] je ključ iz escrow-a. Proverava se na postojećoj bazi
     * (ništa se ne menja ako je ne otvara), zatim nov Keystore ključ, potvrda, umotavanje i otvaranje baze.
     * **Preuzima** [dbKey] (briše ga uvek). Baza se nikad ne briše ni pravi.
     */
    suspend fun recover(
        dbKey: ByteArray,
        authenticator: CipherAuthenticator,
    ): OpenResult<SessionContainer>
}

/**
 * Produkcijski [SessionOpener] preko [KeyManager]-a (T019) i [DatabaseOpener]-a. Blokirajuće operacije idu na
 * [io]; potvrda identiteta se čeka van njega. Ključ baze se briše posle upotrebe (`DatabaseOpener.open` ga
 * preuzima i briše). Greške su [DbOpenFailure], nikad izuzetak.
 *
 * [restoreSwap] (T061, D127): pre svakog ispitivanja i otključavanja sređuje ostatke prekinutog restore-a.
 * Jedini slučaj koji traži ključ je zamena koja je stala posle preimenovanja baze: tada se nova baza proba ključem
 * iz `db_key.bin.new` (jedan prompt), a ako se ne otvori vraća se stara baza i ide običan tok sa `db_key.bin`.
 */
class KeystoreSessionOpener(
    private val keyManager: KeyManager,
    private val databaseOpener: DatabaseOpener,
    private val io: CoroutineDispatcher,
    private val containerFactory: (TreningDatabase) -> SessionContainer = ::SessionContainer,
    private val restoreSwap: RestoreSwap? = null,
) : SessionOpener {
    override fun hasStoredKey(): Boolean {
        restoreSwap?.settle()
        return keyManager.hasWrappedKey() || databaseOpener.databaseExists()
    }

    /** Otvara bazu ključem [dbKey] (preuzima ga i briše) i pravi sesiju; restore otvara novu bazu bez ponovnog prompta. */
    fun openWithKey(dbKey: ByteArray): OpenResult<SessionContainer> = open(dbKey)

    override suspend fun create(authenticator: CipherAuthenticator): OpenResult<SessionContainer> {
        val prepared =
            when (val cipher = withContext(io) { createCipher() }) {
                is OpenResult.Failure -> return cipher
                is OpenResult.Success -> cipher.value
            }
        val confirmed =
            when (val outcome = authenticator.authenticate(prepared)) {
                is AuthOutcome.Success -> outcome.cipher
                AuthOutcome.Failed -> return OpenResult.Failure(DbOpenFailure.NotAuthenticated)
            }
        return withContext(io) {
            val dbKey = keyManager.generateDbKey()
            when (val wrapped = keyManager.wrap(confirmed, dbKey)) {
                is OpenResult.Failure -> {
                    dbKey.wipe()
                    wrapped
                }
                is OpenResult.Success -> open(dbKey)
            }
        }
    }

    override suspend fun unlock(authenticator: CipherAuthenticator): OpenResult<SessionContainer> {
        if (restoreSwap != null && restoreSwap.settle() == SettleResult.NEEDS_KEY_PROBE) {
            unlockPendingRestore(restoreSwap, authenticator)?.let { return it }
        }
        val prepared =
            when (val cipher = withContext(io) { keyManager.decryptCipher() }) {
                is OpenResult.Failure -> return cipher
                is OpenResult.Success -> cipher.value
            }
        val confirmed =
            when (val outcome = authenticator.authenticate(prepared)) {
                is AuthOutcome.Success -> outcome.cipher
                AuthOutcome.Failed -> return OpenResult.Failure(DbOpenFailure.NotAuthenticated)
            }
        return withContext(io) {
            when (val unwrapped = keyManager.unwrap(confirmed)) {
                is OpenResult.Failure -> unwrapped
                is OpenResult.Success -> open(unwrapped.value)
            }
        }
    }

    override suspend fun recover(
        dbKey: ByteArray,
        authenticator: CipherAuthenticator,
    ): OpenResult<SessionContainer> {
        try {
            if (!databaseOpener.databaseExists()) return OpenResult.Failure(DbOpenFailure.DatabaseCorrupt)
            // Prvo provera da ključ iz escrow-a zaista otvara bazu; do tada Keystore i `db_key.bin` ostaju kakvi jesu.
            when (val probe = withContext(io) { databaseOpener.open(dbKey.copyOf()) }) {
                is OpenResult.Failure -> return probe
                is OpenResult.Success -> withContext(io) { probe.value.close() }
            }
            val prepared =
                when (val cipher = withContext(io) { createCipher() }) {
                    is OpenResult.Failure -> return cipher
                    is OpenResult.Success -> cipher.value
                }
            val confirmed =
                when (val outcome = authenticator.authenticate(prepared)) {
                    is AuthOutcome.Success -> outcome.cipher
                    AuthOutcome.Failed -> return OpenResult.Failure(DbOpenFailure.NotAuthenticated)
                }
            return withContext(io) {
                when (val wrapped = keyManager.wrap(confirmed, dbKey)) {
                    is OpenResult.Failure -> wrapped
                    is OpenResult.Success -> open(dbKey.copyOf())
                }
            }
        } finally {
            dbKey.wipe()
        }
    }

    /**
     * Prekinut restore posle zamene baze (D127): nova baza je na mestu, a `db_key.bin` još pokazuje na stari ključ.
     * Proba se nova baza ključem iz `db_key.bin.new`; uspeh ga proglašava važećim ([RestoreSwap.confirmNew]).
     * `null` znači da je nova baza neupotrebljiva i da je vraćena stara ([RestoreSwap.rollback]), pa pozivalac
     * nastavlja običnim otključavanjem. Otkazan prompt i prolazne greške se vraćaju kao greška, bez vraćanja
     * stare baze: nova se probava pri sledećem pokušaju.
     */
    private suspend fun unlockPendingRestore(
        swap: RestoreSwap,
        authenticator: CipherAuthenticator,
    ): OpenResult<SessionContainer>? {
        val pending = swap.files.pendingKeyStore
        val prepared =
            when (val cipher = withContext(io) { keyManager.decryptCipher(pending) }) {
                is OpenResult.Failure -> return rollbackUnlessTransient(swap, cipher.failure)
                is OpenResult.Success -> cipher.value
            }
        val confirmed =
            when (val outcome = authenticator.authenticate(prepared)) {
                is AuthOutcome.Success -> outcome.cipher
                AuthOutcome.Failed -> return OpenResult.Failure(DbOpenFailure.NotAuthenticated)
            }
        return withContext(io) {
            when (val unwrapped = keyManager.unwrap(confirmed, pending)) {
                is OpenResult.Failure -> rollbackUnlessTransient(swap, unwrapped.failure)
                is OpenResult.Success ->
                    when (val opened = databaseOpener.open(unwrapped.value)) {
                        is OpenResult.Success -> {
                            swap.confirmNew()
                            OpenResult.Success(containerFactory(opened.value))
                        }
                        is OpenResult.Failure -> rollbackUnlessTransient(swap, opened.failure)
                    }
            }
        }
    }

    private fun rollbackUnlessTransient(
        swap: RestoreSwap,
        failure: DbOpenFailure,
    ): OpenResult<SessionContainer>? =
        if (failure.needsRecovery) {
            swap.rollback()
            null
        } else {
            OpenResult.Failure(failure)
        }

    private fun createCipher(): OpenResult<Cipher> =
        when (val created = keyManager.createKek()) {
            is OpenResult.Failure -> created
            is OpenResult.Success -> keyManager.encryptCipher()
        }

    /** `DatabaseOpener.open` preuzima [dbKey] i briše ga. */
    private fun open(dbKey: ByteArray): OpenResult<SessionContainer> =
        when (val opened = databaseOpener.open(dbKey)) {
            is OpenResult.Failure -> opened
            is OpenResult.Success -> OpenResult.Success(containerFactory(opened.value))
        }
}
