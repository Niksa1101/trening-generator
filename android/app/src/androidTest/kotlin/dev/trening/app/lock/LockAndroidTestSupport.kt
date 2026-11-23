package dev.trening.app.lock

import androidx.test.platform.app.InstrumentationRegistry
import dev.trening.app.TreningApp
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.data.prefs.LockTimeout
import dev.trening.data.security.DbOpenFailure
import dev.trening.data.security.OpenResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.rules.ExternalResource
import javax.crypto.Cipher

/** Lažni opener za instrumentovane testove: uvek uspeva, bez Keystore-a (emulator nema zaključavanje ekrana). */
private class AlwaysOpensOpener : SessionOpener {
    override fun hasStoredKey(): Boolean = true

    override suspend fun create(authenticator: CipherAuthenticator): OpenResult<SessionContainer> = open(authenticator)

    override suspend fun unlock(authenticator: CipherAuthenticator): OpenResult<SessionContainer> = open(authenticator)

    override suspend fun recover(
        dbKey: ByteArray,
        authenticator: CipherAuthenticator,
    ): OpenResult<SessionContainer> = open(authenticator)

    private suspend fun open(authenticator: CipherAuthenticator): OpenResult<SessionContainer> =
        when (authenticator.authenticate(Cipher.getInstance("AES/GCM/NoPadding"))) {
            is AuthOutcome.Success -> OpenResult.Success(SessionContainer())
            AuthOutcome.Failed -> OpenResult.Failure(DbOpenFailure.NotAuthenticated)
        }
}

/** Monotoni sat koji test pomera ručno. */
class TestElapsedTime : ElapsedTime {
    @Volatile var now: Long = 1_000L

    override fun nowMs(): Long = now

    fun advanceMinutes(minutes: Long) {
        now += minutes * 60_000L
    }
}

/**
 * Zamenjuje `AppContainer` aplikacije kontejnerom sa otključanom lažnom sesijom, pre nego što se pokrene
 * `MainActivity`. Auto-lock se proverava pomoću stvarnih događaja životnog ciklusa aktivnosti.
 */
class UnlockedContainerRule(
    private val timeout: LockTimeout = LockTimeout.FIVE_MINUTES,
) : ExternalResource() {
    val elapsed = TestElapsedTime()
    private val app: TreningApp
        get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as TreningApp

    override fun before() {
        val manager =
            SessionManager(
                opener = AlwaysOpensOpener(),
                screenLock = { true },
                lockTimeouts = MutableStateFlow(timeout),
                elapsedTime = elapsed,
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            )
        val unlock = manager.unlock { AuthOutcome.Success(it) }
        runBlocking { unlock.join() }
        app.overrideContainer(AppContainer(app, sessionManagerFactory = { manager }))
    }

    override fun after() {
        app.overrideContainer(null)
    }
}
