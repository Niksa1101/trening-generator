package dev.trening.app.lock

import dev.trening.app.di.SessionContainer
import dev.trening.data.db.TreningDatabase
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
}

/**
 * Produkcijski [SessionOpener] preko [KeyManager]-a (T019) i [DatabaseOpener]-a. Blokirajuće operacije idu na
 * [io]; potvrda identiteta se čeka van njega. Ključ baze se briše posle upotrebe (`DatabaseOpener.open` ga
 * preuzima i briše). Greške su [DbOpenFailure], nikad izuzetak.
 */
class KeystoreSessionOpener(
    private val keyManager: KeyManager,
    private val databaseOpener: DatabaseOpener,
    private val io: CoroutineDispatcher,
    private val containerFactory: (TreningDatabase) -> SessionContainer = ::SessionContainer,
) : SessionOpener {
    override fun hasStoredKey(): Boolean = keyManager.hasWrappedKey() || databaseOpener.databaseExists()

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
