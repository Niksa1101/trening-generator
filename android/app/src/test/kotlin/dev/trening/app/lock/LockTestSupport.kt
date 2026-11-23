package dev.trening.app.lock

import dev.trening.app.TreningApp
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.time.FakeAppClock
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

/** Lažni opener: nema Keystore-a ni baze; broji pozive i vraća zadati rezultat. */
class FakeSessionOpener(
    var stored: Boolean = false,
) : SessionOpener {
    var createCalls = 0
    var unlockCalls = 0
    var recoverCalls = 0
    val recoveredKeys = mutableListOf<ByteArray>()
    val created = mutableListOf<SessionContainer>()

    /** Redom se troše; kad je red prazan, uspeh sa novom praznom sesijom. */
    val createFailures = ArrayDeque<DbOpenFailure>()
    val unlockFailures = ArrayDeque<DbOpenFailure>()
    val recoverFailures = ArrayDeque<DbOpenFailure>()

    override fun hasStoredKey(): Boolean = stored

    override suspend fun create(authenticator: CipherAuthenticator): OpenResult<SessionContainer> {
        createCalls++
        return open(authenticator, createFailures)?.also { if (it is OpenResult.Success) stored = true }
            ?: error("nedostupno")
    }

    override suspend fun unlock(authenticator: CipherAuthenticator): OpenResult<SessionContainer> {
        unlockCalls++
        return open(authenticator, unlockFailures) ?: error("nedostupno")
    }

    override suspend fun recover(
        dbKey: ByteArray,
        authenticator: CipherAuthenticator,
    ): OpenResult<SessionContainer> {
        recoverCalls++
        recoveredKeys += dbKey.copyOf()
        dbKey.fill(0)
        return open(authenticator, recoverFailures)?.also { if (it is OpenResult.Success) stored = true }
            ?: error("nedostupno")
    }

    private suspend fun open(
        authenticator: CipherAuthenticator,
        failures: ArrayDeque<DbOpenFailure>,
    ): OpenResult<SessionContainer>? {
        when (authenticator.authenticate(Cipher.getInstance("AES/GCM/NoPadding"))) {
            is AuthOutcome.Success -> Unit
            AuthOutcome.Failed -> return OpenResult.Failure(DbOpenFailure.NotAuthenticated)
        }
        failures.removeFirstOrNull()?.let { return OpenResult.Failure(it) }
        return OpenResult.Success(SessionContainer().also { created += it })
    }
}

class FakeScreenLock(
    var secure: Boolean = true,
) : ScreenLockCheck {
    override fun isDeviceSecure(): Boolean = secure
}

class FakeElapsedTime(
    var now: Long = 1_000L,
) : ElapsedTime {
    override fun nowMs(): Long = now

    fun advanceMinutes(minutes: Long) {
        now += minutes * 60_000L
    }
}

/** Potvrda uspeva odmah, ili otkazana kad je [succeed] `false`. */
class FakeAuthenticator(
    var succeed: Boolean = true,
) : CipherAuthenticator {
    var calls = 0

    override suspend fun authenticate(cipher: Cipher): AuthOutcome {
        calls++
        return if (succeed) AuthOutcome.Success(cipher) else AuthOutcome.Failed
    }
}

/** Sve što `SessionManager` trebuje, sa lažnim zavisnostima (JVM i Robolectric testovi). */
class LockFixture(
    scope: CoroutineScope,
    stored: Boolean = false,
    secure: Boolean = true,
    timeout: LockTimeout = LockTimeout.FIVE_MINUTES,
    closeDatabase: (SessionContainer) -> Unit = SessionContainer::closeDatabase,
) {
    val opener = FakeSessionOpener(stored)
    val screenLock = FakeScreenLock(secure)
    val elapsed = FakeElapsedTime()
    val timeouts = MutableStateFlow(timeout)
    val authenticator = FakeAuthenticator()
    val manager = SessionManager(opener, screenLock, timeouts, elapsed, scope, closeDatabase = closeDatabase)
}

/** Otključava [LockFixture] "Počni od nule" i čeka kraj (scope mora da napreduje, npr. `Unconfined`). */
fun LockFixture.unlockFresh(restoreHandoff: Boolean = false) {
    runBlocking {
        (if (restoreHandoff) manager.startFromBackup(authenticator) else manager.startFresh(authenticator)).join()
    }
}

/** Za Robolectric testove koji pokreću `MainActivity`: kontejner sa već otključanom sesijom. */
class UnlockedAppRule : ExternalResource() {
    lateinit var fixture: LockFixture
        private set

    override fun before() {
        val app =
            androidx.test.core.app.ApplicationProvider
                .getApplicationContext<TreningApp>()
        fixture = LockFixture(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        fixture.unlockFresh()
        app.overrideContainer(AppContainer(app, FakeAppClock(), sessionManagerFactory = { fixture.manager }))
    }

    override fun after() {
        androidx.test.core.app.ApplicationProvider
            .getApplicationContext<TreningApp>()
            .overrideContainer(null)
    }
}
