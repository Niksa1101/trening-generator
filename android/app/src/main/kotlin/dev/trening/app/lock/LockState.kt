package dev.trening.app.lock

import dev.trening.app.di.SessionContainer
import dev.trening.data.prefs.LockTimeout
import dev.trening.data.security.DbOpenFailure

/** Stanje kapije (TECH 6.2). Nijedno stanje osim [Unlocked] ne nosi podatke ni ništa iz baze. */
sealed interface LockState {
    /** Telefon nema zaključavanje ekrana: uputstvo, bez ključa (F1.4). */
    data object NoScreenLock : LockState

    /** Nema ključa ni baze: izbor "Počni od nule" / "Imam backup". [failure] je poslednja greška pokušaja. */
    data class FirstStart(
        val failure: DbOpenFailure? = null,
    ) : LockState

    /**
     * Postoji ključ ili baza, čeka se potvrda identiteta. [failures] je broj uzastopnih neuspeha (poslednja
     * greška je [failure]); posle [RECOVERY_OFFER_AFTER] se nudi `KljucNevazi`.
     */
    data class Locked(
        val failure: DbOpenFailure? = null,
        val failures: Int = 0,
    ) : LockState {
        val offerRecovery: Boolean get() = failures >= RECOVERY_OFFER_AFTER
    }

    /** Ekran `KljucNevazi` (T070): baza ne može da se otvori ključem koji imamo, ili ga je korisnik zatražio. */
    data class Recovery(
        val failure: DbOpenFailure,
    ) : LockState

    /** Baza i ključ su ispravni, ali šemu ova verzija ne razume (TECH 7.7): "ažuriraj aplikaciju". */
    data object SchemaMismatch : LockState

    /** Zatvaranje nije potvrđeno; novo otvaranje čeka ponovno pokretanje procesa. */
    data object CloseFailed : LockState

    /**
     * Otvorena sesija. [restoreHandoff]: korisnik je izabrao "Imam backup", pa shell odmah otvara ulaz u
     * restore (T061) umesto Danas.
     */
    data class Unlocked(
        val session: SessionContainer,
        val restoreHandoff: Boolean = false,
    ) : LockState

    companion object {
        /** Posle ovoliko uzastopnih neuspeha otključavanja nudi se `KljucNevazi` (T034, D159). */
        const val RECOVERY_OFFER_AFTER = 3
    }
}

/** Zašto je zaključano; listener-i (T084) mogu da razlikuju ručno od automatskog. */
enum class LockReason { MANUAL, AUTO }

/** Koja operacija je pokušana; bira stanje posle greške. */
internal enum class OpenPhase { CREATE, UNLOCK }

/**
 * Čista pravila zaključavanja (JVM testovi): kad auto-lock pada i u koje stanje vodi svaka greška otvaranja.
 */
internal object LockPolicy {
    /** Odlaganje auto-locka dok traje trening sa tajmer servisom najviše ovoliko (TECH 6.2, D86). */
    const val MAX_DEFERRAL_MS: Long = 3L * 60 * 60 * 1000

    /**
     * Da li se zaključava pri povratku posle [awayMs] u pozadini. "Odmah" zaključava pri svakom povratku;
     * ostalo kad je odsustvo **duže** od [timeout]. Negativno odsustvo (sat se vratio) zaključava.
     * Aktivan trening ([deferralActive]) odlaže zaključavanje najviše do [MAX_DEFERRAL_MS].
     */
    fun shouldAutoLock(
        awayMs: Long,
        timeout: LockTimeout,
        deferralActive: Boolean,
    ): Boolean {
        if (awayMs < 0) return true
        val expired = timeout == LockTimeout.IMMEDIATELY || awayMs > timeout.minutes * 60_000L
        if (!expired) return false
        return !(deferralActive && awayMs <= MAX_DEFERRAL_MS)
    }

    /**
     * Stanje posle neuspeha. Kompletan `when` bez `else` (D140): novi [DbOpenFailure] se ne prevodi dok mu
     * se ne odredi ponašanje. Samo `needsRecovery` greške vode na [LockState.Recovery]; `KeyFileWriteFailed`
     * i prolazne greške su "pokušaj ponovo"; `SchemaMismatch` nikad ne nudi brisanje.
     */
    fun afterFailure(
        phase: OpenPhase,
        failure: DbOpenFailure,
        previousFailures: Int,
    ): LockState =
        when (failure) {
            DbOpenFailure.KeyInvalidated,
            DbOpenFailure.KeyFileMissing,
            DbOpenFailure.KeyFileCorrupt,
            DbOpenFailure.WrongKey,
            DbOpenFailure.DatabaseCorrupt,
            -> LockState.Recovery(failure)

            DbOpenFailure.SchemaMismatch -> LockState.SchemaMismatch

            DbOpenFailure.NotAuthenticated,
            DbOpenFailure.KeystoreUnavailable,
            DbOpenFailure.KeyFileReadFailed,
            DbOpenFailure.KeyFileWriteFailed,
            ->
                when (phase) {
                    OpenPhase.CREATE -> LockState.FirstStart(failure)
                    OpenPhase.UNLOCK -> LockState.Locked(failure, previousFailures + 1)
                }
        }
}
