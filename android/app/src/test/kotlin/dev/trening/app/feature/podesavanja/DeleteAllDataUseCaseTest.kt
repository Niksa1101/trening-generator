package dev.trening.app.feature.podesavanja

import dev.trening.app.feature.backup.DbKeyProvider
import dev.trening.app.feature.kljuc.EraseOutcome
import dev.trening.app.feature.kljuc.FakeEraser
import dev.trening.app.feature.kljuc.FakeKljucSessions
import dev.trening.app.lock.AuthOutcome
import dev.trening.app.lock.CipherAuthenticator
import dev.trening.data.security.DbOpenFailure
import dev.trening.data.security.OpenResult
import dev.trening.data.security.isWiped
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** "Obriši sve podatke" (T070): reč, biometrija, pa brisanje unutar zamene baze; ništa pre potvrde. */
@OptIn(ExperimentalCoroutinesApi::class)
class DeleteAllDataUseCaseTest {
    private val authenticator = CipherAuthenticator { AuthOutcome.Success(it) }
    private val sessions = FakeKljucSessions()
    private val eraser = FakeEraser()
    private var identity: () -> OpenResult<ByteArray> = { OpenResult.Success(ByteArray(32) { 1 }) }
    private var provided: ByteArray? = null

    private fun TestScope.useCase() =
        DeleteAllDataUseCase(
            dbKeys =
                DbKeyProvider {
                    identity().also { result -> provided = (result as? OpenResult.Success)?.value }
                },
            sessions = sessions,
            eraser = eraser,
            scope = backgroundScope,
        )

    @Test
    fun `bez tacne reci nema ni biometrije ni brisanja`() =
        runTest {
            var prompts = 0
            val counting =
                CipherAuthenticator {
                    prompts++
                    AuthOutcome.Failed
                }

            listOf("", "obriši", "OBRISI", "DA").forEach {
                assertEquals(DeleteAllResult.NotConfirmed, useCase().delete(it, counting), "'$it'")
            }

            assertEquals(0, prompts)
            assertEquals(0, eraser.calls)
            assertEquals(0, sessions.replaceCalls)
        }

    @Test
    fun `otkazana biometrija ne brise nista`() =
        runTest {
            identity = { OpenResult.Failure(DbOpenFailure.NotAuthenticated) }

            assertEquals(DeleteAllResult.NotAuthenticated, useCase().delete("OBRIŠI", authenticator))

            assertEquals(0, eraser.calls)
            assertEquals(0, sessions.replaceCalls)
        }

    @Test
    fun `nedostupan kljuc ne dozvoljava brisanje`() =
        runTest {
            identity = { OpenResult.Failure(DbOpenFailure.KeystoreUnavailable) }

            assertEquals(DeleteAllResult.KeyUnavailable, useCase().delete("OBRIŠI", authenticator))

            assertEquals(0, eraser.calls)
        }

    @Test
    fun `potvrdjeno brisanje zatvara sesiju, brise sve, a kljuc se brise iz memorije`() =
        runTest {
            assertEquals(DeleteAllResult.Deleted, useCase().delete("OBRIŠI", authenticator))

            assertEquals(1, sessions.replaceCalls)
            assertEquals(1, eraser.calls)
            assertTrue(provided?.isWiped() == true)
        }

    @Test
    fun `zauzeta kapija i neuspelo brisanje se prijavljuju`() =
        runTest {
            sessions.replaceReturnsNull = true
            assertEquals(DeleteAllResult.Busy, useCase().delete("OBRIŠI", authenticator))

            sessions.replaceReturnsNull = false
            eraser.outcome = EraseOutcome.KEYS_NOT_DELETED
            assertEquals(
                DeleteAllResult.Failed(EraseOutcome.KEYS_NOT_DELETED),
                useCase().delete("OBRIŠI", authenticator),
            )
        }
}
