package dev.trening.app.feature.kljuc

import dev.trening.app.feature.backup.RestoreSessionGate
import dev.trening.app.lock.CipherAuthenticator
import dev.trening.app.lock.RecoverOutcome
import dev.trening.app.lock.SessionManager
import dev.trening.app.lock.SessionSwap
import dev.trening.app.log.Logx
import dev.trening.data.backup.BackupException
import dev.trening.data.security.DbKeyEscrow
import dev.trening.data.security.DbKeyEscrowStore
import dev.trening.data.security.DbOpenFailure
import dev.trening.data.security.wipe
import dev.trening.designsystem.component.matchesTypedConfirmation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import java.io.IOException

/** Zatvaranje i zamena sesije za `KljucNevazi`: oporavak ključa i brisanje ([SessionManager]). */
interface KljucNevaziSessions : RestoreSessionGate {
    suspend fun recover(
        dbKey: ByteArray,
        authenticator: CipherAuthenticator,
    ): RecoverOutcome
}

class ManagerKljucNevaziSessions(
    private val manager: SessionManager,
) : KljucNevaziSessions {
    override suspend fun <T> replaceDatabase(block: suspend () -> SessionSwap<T>): T? = manager.replaceDatabase(block)

    override suspend fun recover(
        dbKey: ByteArray,
        authenticator: CipherAuthenticator,
    ): RecoverOutcome = manager.recover(dbKey, authenticator)
}

/** Šta `KljucNevazi` nudi za konkretnu grešku otvaranja (TECH 6.4). Restore i "Počni od nule" se nude uvek. */
data class KljucNevaziOptions(
    /** (a) Backup lozinka otvara escrow: samo kad je problem u ključu, postoji baza i postoji escrow. */
    val canUnlockWithPassword: Boolean,
    /** (b) Restore pravi novi Keystore ključ (stari više ne važi), umesto da koristi postojeći. */
    val restoreReplacesKek: Boolean,
    /**
     * (c) "Počni od nule" samo kad je greška kvar ključa ili baze ([DbOpenFailure.needsRecovery]). Prolazne greške
     * (`NotAuthenticated`, `KeystoreUnavailable`, `KeyFileWriteFailed`, `KeyFileReadFailed`) i `SchemaMismatch` ga nikad
     * ne nude: korisnik ne sme da izgubi podatke zbog greške koja nije kvar (D140).
     */
    val canStartOver: Boolean,
)

/** Ishod opcije (a). */
sealed interface PasswordUnlockResult {
    /** Baza je otvorena pod novim Keystore ključem; ništa nije izgubljeno. */
    data object Opened : PasswordUnlockResult

    /** Pogrešna lozinka (ili oštećen escrow, bez razlikovanja); ništa nije promenjeno. */
    data object WrongPassword : PasswordUnlockResult

    /** Escrow ne postoji (backup lozinka nikad nije postavljena). */
    data object NoEscrow : PasswordUnlockResult

    /** Escrow ne može da se pročita (I/O). */
    data object Unreadable : PasswordUnlockResult

    /** Korisnik je otkazao potvrdu identiteta; ništa nije promenjeno. */
    data object NotAuthenticated : PasswordUnlockResult

    /** Lozinka je dobra, ali ključ iz escrow-a ne otvara bazu ili Keystore ne radi; ništa nije obrisano. */
    data class Failed(
        val failure: DbOpenFailure,
    ) : PasswordUnlockResult

    /** Drugi zahtev je u toku ili ekran više nije `KljucNevazi`. */
    data object Busy : PasswordUnlockResult
}

/** Ishod opcije (c). */
sealed interface StartOverResult {
    /** Sve je obrisano; sledi običan prvi start. */
    data object Started : StartOverResult

    /** Ukucana reč nije "OBRIŠI"; ništa nije obrisano. */
    data object NotConfirmed : StartOverResult

    /** Greška koja je otvorila ekran nije kvar ključa ili baze ([KljucNevaziOptions.canStartOver]); ništa nije obrisano. */
    data object NotAllowed : StartOverResult

    data class Failed(
        val outcome: EraseOutcome,
    ) : StartOverResult

    data object Busy : StartOverResult
}

/**
 * `KljucNevazi` (PRD AT32, TECH 6.4): kad baza ne može da se otvori, aplikacija ne pada, nego nudi tri puta.
 * Postojeći fajl baze se **ne briše** dok korisnik ne ukuca "OBRIŠI" ([startOver]) ili dok restore ne uspe
 * (T061, [dev.trening.app.feature.backup.RestoreBackupUseCase]); pogrešna lozinka ne menja ništa.
 * Radi bez sesije, pa nikad ne dira repozitorijume.
 */
class KljucNevaziUseCase(
    private val escrow: DbKeyEscrowStore,
    private val databaseExists: () -> Boolean,
    private val sessions: KljucNevaziSessions,
    private val eraser: DataEraser,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
) {
    /**
     * [failure] je greška koja je otvorila ekran. Ključ Keystore-a (poništen, `db_key.bin` nema ili je oštećen) i
     * `WrongKey` (oštećena prva stranica izgleda isto kao pogrešan ključ, D127) mogu da se otklone escrow-om;
     * `DatabaseCorrupt` ne (ključ je dobar, a baza nije), a prolazne greške nisu kvar ključa.
     */
    fun options(failure: DbOpenFailure): KljucNevaziOptions {
        val keystoreKeyProblem = failure.isKeystoreKeyProblem()
        val escrowHelps = keystoreKeyProblem || failure == DbOpenFailure.WrongKey
        return KljucNevaziOptions(
            canUnlockWithPassword = escrowHelps && databaseExists() && escrow.exists(),
            restoreReplacesKek = keystoreKeyProblem,
            canStartOver = failure.needsRecovery,
        )
    }

    /** Opcija (a): escrow, pa `dbKey`, pa nov Keystore ključ i otvaranje, bez gubitka podataka. */
    suspend fun unlockWithPassword(
        password: String,
        authenticator: CipherAuthenticator,
    ): PasswordUnlockResult {
        val bytes =
            try {
                withContext(io) { escrow.read() } ?: return PasswordUnlockResult.NoEscrow
            } catch (e: IOException) {
                Logx.w(TAG, "escrow_read_failed", e)
                return PasswordUnlockResult.Unreadable
            }
        val dbKey =
            try {
                withContext(io) { DbKeyEscrow.open(bytes, password) }
            } catch (_: BackupException.WrongPasswordOrCorrupt) {
                return PasswordUnlockResult.WrongPassword
            }
        // `recover` preuzima i briše ključ; brisanje ovde pokriva i put kad ga ne preuzme.
        return try {
            when (val outcome = sessions.recover(dbKey, authenticator)) {
                RecoverOutcome.Opened -> PasswordUnlockResult.Opened
                RecoverOutcome.Busy -> PasswordUnlockResult.Busy
                is RecoverOutcome.Failed ->
                    if (outcome.failure == DbOpenFailure.NotAuthenticated) {
                        PasswordUnlockResult.NotAuthenticated
                    } else {
                        PasswordUnlockResult.Failed(outcome.failure)
                    }
            }
        } finally {
            dbKey.wipe()
        }
    }

    /**
     * Opcija (c): brisanje uz ukucanu reč [DataEraser.CONFIRMATION_WORD], samo za [failure] sa `needsRecovery`.
     * Posao radi u opsegu procesa, jer zatvaranje sesije briše ViewModel-e ekrana koji ga je pokrenuo.
     */
    suspend fun startOver(
        typed: String,
        failure: DbOpenFailure,
    ): StartOverResult {
        if (!failure.needsRecovery) return StartOverResult.NotAllowed
        if (!matchesTypedConfirmation(typed, DataEraser.CONFIRMATION_WORD)) return StartOverResult.NotConfirmed
        val outcome = scope.async { sessions.replaceDatabase { SessionSwap(null, eraser.erase()) } }.await()
        return when (outcome) {
            null -> StartOverResult.Busy
            EraseOutcome.DONE -> StartOverResult.Started
            else -> StartOverResult.Failed(outcome)
        }
    }

    private fun DbOpenFailure.isKeystoreKeyProblem(): Boolean =
        this == DbOpenFailure.KeyInvalidated ||
            this == DbOpenFailure.KeyFileMissing ||
            this == DbOpenFailure.KeyFileCorrupt

    private companion object {
        const val TAG = "KljucNevazi"
    }
}
