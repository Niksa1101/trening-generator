package dev.trening.app.feature.backup

import dev.trening.app.lock.AuthOutcome
import dev.trening.app.lock.CipherAuthenticator
import dev.trening.app.log.Logx
import dev.trening.app.time.AppClock
import dev.trening.data.backup.BackupPasswordPolicy
import dev.trening.data.backup.KdfParams
import dev.trening.data.backup.PasswordCheck
import dev.trening.data.db.dao.AuditDao
import dev.trening.data.db.entity.AuditLogEntity
import dev.trening.data.db.mapper.AuditDetails
import dev.trening.data.security.BackupPasswordStore
import dev.trening.data.security.DbKeyEscrow
import dev.trening.data.security.DbKeyEscrowStore
import dev.trening.data.security.DbOpenFailure
import dev.trening.data.security.KeyManager
import dev.trening.data.security.OpenResult
import dev.trening.data.security.wipe
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.ChangeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.security.SecureRandom

/** Izvor sirovog ključa baze uz potvrdu identiteta (`BiometricPrompt`); ključ pozivalac briše ([wipe]). */
fun interface DbKeyProvider {
    suspend fun unwrapWithConfirmation(authenticator: CipherAuthenticator): OpenResult<ByteArray>
}

/** Produkcija: [KeyManager.decryptCipher] → potvrda → [KeyManager.unwrap] (jedan prompt, TECH 6.3). */
class KeyManagerDbKeyProvider(
    private val keyManager: KeyManager,
    private val io: CoroutineDispatcher,
) : DbKeyProvider {
    override suspend fun unwrapWithConfirmation(authenticator: CipherAuthenticator): OpenResult<ByteArray> {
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
        return withContext(io) { keyManager.unwrap(confirmed) }
    }
}

/** Ishod [ChangeBackupPasswordUseCase.change]. Nijedan ne nosi tekst lozinke. */
sealed interface PasswordChangeResult {
    /** Lozinka i escrow su zamenjeni; sledeći backup fajlovi koriste novu lozinku. */
    data object Changed : PasswordChangeResult

    /** Lozinka ne zadovoljava pravila ([PasswordCheck.TooShort], [PasswordCheck.Mismatch]); ništa nije promenjeno. */
    data class Rejected(
        val check: PasswordCheck,
    ) : PasswordChangeResult

    /** Korisnik je otkazao prompt (ili je istekao); ništa nije promenjeno. */
    data object NotAuthenticated : PasswordChangeResult

    /** Ključ baze se ne može odmotati (Keystore, fajl); ništa nije promenjeno. */
    data class KeyUnavailable(
        val failure: DbOpenFailure,
    ) : PasswordChangeResult

    /** Fajlovi lozinke ili escrow-a se ne mogu upisati; prethodno stanje je vraćeno. */
    data object StorageFailed : PasswordChangeResult
}

/**
 * Postavljanje ili promena backup lozinke (PRD F12.6, TECH 7.2, 6.3):
 * 1. pravila lozinke ([BackupPasswordPolicy]: najmanje 12 znakova, oba unosa jednaka);
 * 2. **jedan** `BiometricPrompt` odmotava ključ baze (kroz [CipherAuthenticator]); ključ se briše čim escrow nastane;
 * 3. `db_key_escrow.bin = AES-GCM(Argon2id(lozinka, so), dbKey)` se pravi ili zamenjuje;
 * 4. lozinka se umotava Keystore ključem u `backup_pw.bin`; ako upis escrow-a padne, vraća se prethodna lozinka;
 * 5. audit `backup_password_changed` (samo kod vrste, bez lozinke).
 *
 * Stari backup fajlovi ostaju šifrovani starom lozinkom (PRD F12.6). Argon2id traje sekundu ili više i ide na
 * [io]. Ekran za unos (T069) poziva ovo posle što korisnik dvaput unese lozinku i vidi upozorenje da se ne može
 * povratiti.
 */
class ChangeBackupPasswordUseCase(
    private val dbKeys: DbKeyProvider,
    private val passwordStore: BackupPasswordStore,
    private val escrowStore: DbKeyEscrowStore,
    private val clock: AppClock,
    private val io: CoroutineDispatcher,
    private val kdf: KdfParams = KdfParams.PRODUCTION,
    private val random: SecureRandom = SecureRandom(),
) {
    suspend fun change(
        password: String,
        confirmation: String,
        authenticator: CipherAuthenticator,
        auditDao: AuditDao?,
    ): PasswordChangeResult {
        val check = BackupPasswordPolicy.validate(password, confirmation)
        if (check != PasswordCheck.Valid) return PasswordChangeResult.Rejected(check)

        val dbKey =
            when (val unwrapped = dbKeys.unwrapWithConfirmation(authenticator)) {
                is OpenResult.Success -> unwrapped.value
                is OpenResult.Failure ->
                    return if (unwrapped.failure == DbOpenFailure.NotAuthenticated) {
                        PasswordChangeResult.NotAuthenticated
                    } else {
                        PasswordChangeResult.KeyUnavailable(unwrapped.failure)
                    }
            }
        val escrow =
            try {
                withContext(io) { DbKeyEscrow.create(password, dbKey, kdf, random) }
            } finally {
                dbKey.wipe()
            }

        val kind = if (passwordStore.exists()) "changed" else "initial"
        val stored = withContext(io) { store(password, escrow) }
        if (!stored) return PasswordChangeResult.StorageFailed
        audit(auditDao, kind)
        return PasswordChangeResult.Changed
    }

    /** Lozinka pa escrow; kad escrow ne uspe, vraća prethodnu lozinku, da dva fajla ne razilaze. */
    private fun store(
        password: String,
        escrow: ByteArray,
    ): Boolean {
        val previous =
            try {
                passwordStore.snapshotBytes()
            } catch (_: IOException) {
                return false
            }
        try {
            passwordStore.set(password)
        } catch (e: IOException) {
            Logx.w(TAG, "backup_password_store_failed", e)
            return false
        } catch (e: GeneralSecurityException) {
            Logx.w(TAG, "backup_password_store_failed", e)
            return false
        } catch (e: ProviderException) {
            Logx.w(TAG, "backup_password_store_failed", e)
            return false
        }
        try {
            escrowStore.write(escrow)
        } catch (e: IOException) {
            Logx.w(TAG, "backup_escrow_store_failed", e)
            try {
                passwordStore.restoreBytes(previous)
            } catch (_: IOException) {
                Logx.w(TAG, "backup_password_restore_failed")
            }
            return false
        }
        return true
    }

    private suspend fun audit(
        auditDao: AuditDao?,
        kind: String,
    ) {
        if (auditDao == null) return
        try {
            val now = clock.now()
            auditDao.insertAuditLog(
                AuditLogEntity(
                    entityType = AuditEntity.APP,
                    entityId = ExportBackupUseCase.APP_ENTITY_ID,
                    event = EVENT_PASSWORD_CHANGED,
                    source = ChangeSource.USER,
                    detailsJson = AuditDetails.of { code("kind", kind) }.json,
                    occurredAt = now,
                    localDate = now.atZone(clock.zone()).toLocalDate(),
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logx.w(TAG, "backup_audit_failed", e)
        }
    }

    companion object {
        const val EVENT_PASSWORD_CHANGED = "backup_password_changed"
        private const val TAG = "Backup"
    }
}
