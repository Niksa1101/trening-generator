package dev.trening.app.feature.podesavanja

import dev.trening.app.feature.backup.DbKeyProvider
import dev.trening.app.feature.backup.RestoreSessionGate
import dev.trening.app.feature.kljuc.DataEraser
import dev.trening.app.feature.kljuc.EraseOutcome
import dev.trening.app.lock.CipherAuthenticator
import dev.trening.app.lock.SessionSwap
import dev.trening.data.security.DbOpenFailure
import dev.trening.data.security.OpenResult
import dev.trening.data.security.wipe
import dev.trening.designsystem.component.matchesTypedConfirmation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async

/** Ishod [DeleteAllDataUseCase.delete]. */
sealed interface DeleteAllResult {
    /** Sve je obrisano; kapija prelazi na prvi start. */
    data object Deleted : DeleteAllResult

    /** Ukucana reč nije "OBRIŠI"; ništa nije obrisano. */
    data object NotConfirmed : DeleteAllResult

    /** Potvrda identiteta je otkazana; ništa nije obrisano. */
    data object NotAuthenticated : DeleteAllResult

    /** Identitet ne može da se potvrdi jer Keystore ključ ne radi; ništa nije obrisano. */
    data object KeyUnavailable : DeleteAllResult

    /** Drugi zahtev je u toku ili se baza nije zatvorila; ništa nije obrisano. */
    data object Busy : DeleteAllResult

    data class Failed(
        val outcome: EraseOutcome,
    ) : DeleteAllResult
}

/**
 * Podešavanja, "Obriši sve podatke" (PRD F11, TECH 6.7, DB 7.3). Posle ukucane reči "OBRIŠI" i potvrde identiteta
 * (`BiometricPrompt` sa ključem baze, isto kao otključavanje) zatvara sesiju, pa [DataEraser] briše sve. Sledeći
 * start je prazna instalacija. Izvoz se nudi pre ovoga (ekran), a fajlovi backupa na Drive-u se ne brišu.
 *
 * Posao radi u [scope] procesa: zatvaranje sesije briše ViewModel-e ekrana koji ga je pokrenuo.
 */
class DeleteAllDataUseCase(
    private val dbKeys: DbKeyProvider,
    private val sessions: RestoreSessionGate,
    private val eraser: DataEraser,
    private val scope: CoroutineScope,
) {
    suspend fun delete(
        typed: String,
        authenticator: CipherAuthenticator,
    ): DeleteAllResult {
        if (!matchesTypedConfirmation(typed, DataEraser.CONFIRMATION_WORD)) return DeleteAllResult.NotConfirmed
        when (val confirmed = dbKeys.unwrapWithConfirmation(authenticator)) {
            // Ključ je potreban samo kao dokaz potvrde; briše se odmah.
            is OpenResult.Success -> confirmed.value.wipe()
            is OpenResult.Failure ->
                return if (confirmed.failure == DbOpenFailure.NotAuthenticated) {
                    DeleteAllResult.NotAuthenticated
                } else {
                    DeleteAllResult.KeyUnavailable
                }
        }
        val outcome = scope.async { sessions.replaceDatabase { SessionSwap(null, eraser.erase()) } }.await()
        return when (outcome) {
            null -> DeleteAllResult.Busy
            EraseOutcome.DONE -> DeleteAllResult.Deleted
            else -> DeleteAllResult.Failed(outcome)
        }
    }
}
