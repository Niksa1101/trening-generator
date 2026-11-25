package dev.trening.app.lock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import dev.trening.app.di.SessionContainer
import dev.trening.data.prefs.LockTimeout
import dev.trening.data.security.DbOpenFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class SessionManagerTest {
    private class CountingViewModel : ViewModel() {
        var cleared = false

        public override fun onCleared() {
            cleared = true
        }
    }

    private fun TestScope.fixture(
        stored: Boolean = true,
        secure: Boolean = true,
        timeout: LockTimeout = LockTimeout.FIVE_MINUTES,
    ) = LockFixture(backgroundScope, stored, secure, timeout).also { runCurrent() }

    private suspend fun TestScope.unlocked(fixture: LockFixture): SessionContainer {
        fixture.manager.unlock(fixture.authenticator).join()
        runCurrent()
        return (fixture.manager.state.value as LockState.Unlocked).session
    }

    @Test
    fun `pocetno stanje zavisi od zakljucavanja ekrana i postojeceg kljuca`() =
        runTest {
            assertEquals(LockState.NoScreenLock, fixture(secure = false).manager.state.value)
            assertEquals(LockState.FirstStart(), fixture(stored = false).manager.state.value)
            assertEquals(LockState.Locked(), fixture(stored = true).manager.state.value)
        }

    @Test
    fun `telefon bez zakljucavanja ekrana ne pravi kljuc ni sesiju`() =
        runTest {
            val f = fixture(stored = false, secure = false)
            f.manager.startFresh(f.authenticator).join()
            f.manager.unlock(f.authenticator).join()
            assertEquals(0, f.opener.createCalls)
            assertEquals(0, f.opener.unlockCalls)
            assertEquals(0, f.authenticator.calls)
            assertEquals(LockState.NoScreenLock, f.manager.state.value)
            // Posle postavljanja zakljucavanja ekrana provera ponovo daje prvi start.
            f.screenLock.secure = true
            f.manager.refresh()
            assertEquals(LockState.FirstStart(), f.manager.state.value)
        }

    @Test
    fun `pocni od nule pravi sesiju, a imam backup trazi ulaz u restore`() =
        runTest {
            val fresh = fixture(stored = false)
            fresh.manager.startFresh(fresh.authenticator).join()
            assertEquals(false, (fresh.manager.state.value as LockState.Unlocked).restoreHandoff)
            val backup = fixture(stored = false)
            backup.manager.startFromBackup(backup.authenticator).join()
            val state = backup.manager.state.value as LockState.Unlocked
            assertTrue(state.restoreHandoff)
            backup.manager.consumeRestoreHandoff()
            assertFalse((backup.manager.state.value as LockState.Unlocked).restoreHandoff)
        }

    @Test
    fun `otkazan prompt je pokusaj ponovo i ne pravi sesiju`() =
        runTest {
            val f = fixture()
            f.authenticator.succeed = false
            f.manager.unlock(f.authenticator).join()
            assertEquals(LockState.Locked(DbOpenFailure.NotAuthenticated, 1), f.manager.state.value)
            f.authenticator.succeed = true
            f.manager.unlock(f.authenticator).join()
            assertTrue(f.manager.state.value is LockState.Unlocked)
        }

    @Test
    fun `tri uzastopna neuspeha nude KljucNevazi, a oporavak vodi na njega i nazad`() =
        runTest {
            val f = fixture()
            repeat(3) { f.opener.unlockFailures += DbOpenFailure.KeystoreUnavailable }
            repeat(2) { f.manager.unlock(f.authenticator).join() }
            assertFalse((f.manager.state.value as LockState.Locked).offerRecovery)
            f.manager.unlock(f.authenticator).join()
            val locked = f.manager.state.value as LockState.Locked
            assertTrue(locked.offerRecovery)
            f.manager.openRecovery()
            assertTrue(f.manager.state.value is LockState.Recovery)
            f.manager.backToLock()
            assertEquals(LockState.Locked(), f.manager.state.value)
        }

    @Test
    fun `greske koje trazi oporavak vode na KljucNevazi, SchemaMismatch na ekran azuriranja`() =
        runTest {
            val recovery =
                listOf(
                    DbOpenFailure.KeyInvalidated,
                    DbOpenFailure.KeyFileMissing,
                    DbOpenFailure.KeyFileCorrupt,
                    DbOpenFailure.WrongKey,
                    DbOpenFailure.DatabaseCorrupt,
                )
            recovery.forEach { failure ->
                val f = fixture()
                f.opener.unlockFailures += failure
                f.manager.unlock(f.authenticator).join()
                assertEquals(LockState.Recovery(failure), f.manager.state.value)
            }
            val schema = fixture()
            schema.opener.unlockFailures += DbOpenFailure.SchemaMismatch
            schema.manager.unlock(schema.authenticator).join()
            assertEquals(LockState.SchemaMismatch, schema.manager.state.value)
            schema.manager.backToLock()
            assertEquals(LockState.Locked(), schema.manager.state.value)
        }

    @Test
    fun `KeyFileWriteFailed pri prvom startu ostaje na izboru uz poruku`() =
        runTest {
            val f = fixture(stored = false)
            f.opener.createFailures += DbOpenFailure.KeyFileWriteFailed
            f.manager.startFresh(f.authenticator).join()
            assertEquals(LockState.FirstStart(DbOpenFailure.KeyFileWriteFailed), f.manager.state.value)
            f.manager.startFresh(f.authenticator).join()
            assertTrue(f.manager.state.value is LockState.Unlocked)
        }

    @Test
    fun `AT31 duze od opcije u pozadini zakljucava, kraće ne`() =
        runTest {
            val f = fixture()
            unlocked(f)
            f.manager.onProcessStopped()
            f.elapsed.advanceMinutes(4)
            f.manager.onProcessStarted()
            assertTrue(f.manager.state.value is LockState.Unlocked)
            f.manager.onProcessStopped()
            f.elapsed.advanceMinutes(6)
            f.manager.onProcessStarted()
            assertEquals(LockState.Locked(), f.manager.state.value)
        }

    @Test
    fun `opcija odmah zakljucava pri svakom povratku, a promena vazi odmah`() =
        runTest {
            val f = fixture(timeout = LockTimeout.FIFTEEN_MINUTES)
            unlocked(f)
            f.manager.onProcessStopped()
            f.elapsed.advanceMinutes(2)
            f.manager.onProcessStarted()
            assertTrue(f.manager.state.value is LockState.Unlocked)
            // Korisnik menja opciju u Podesavanjima; sledeci povratak vec koristi novu vrednost.
            f.timeouts.value = LockTimeout.IMMEDIATELY
            runCurrent()
            f.manager.onProcessStopped()
            f.manager.onProcessStarted()
            assertTrue(f.manager.state.value is LockState.Locked)
        }

    @Test
    fun `uklonjeno zakljucavanje ekrana zakljucava pri povratku`() =
        runTest {
            val f = fixture()
            unlocked(f)
            f.manager.onProcessStopped()
            f.screenLock.secure = false
            f.manager.onProcessStarted()
            assertEquals(LockState.NoScreenLock, f.manager.state.value)
        }

    @Test
    fun `aktivan trening odlaze zakljucavanje do kraja, najvise tri sata`() =
        runTest {
            val f = fixture()
            unlocked(f)
            var training = true
            f.manager.setLockDeferral { training }
            f.manager.onProcessStopped()
            f.elapsed.advanceMinutes(30)
            f.manager.onProcessStarted()
            assertTrue(f.manager.state.value is LockState.Unlocked)

            // Trening se zavrsava dok je app u pozadini: zakljucava se odmah.
            f.manager.onProcessStopped()
            f.elapsed.advanceMinutes(30)
            training = false
            f.manager.onDeferralEnded()
            assertTrue(f.manager.state.value is LockState.Locked)
        }

    @Test
    fun `odlaganje ne traje duze od tri sata`() =
        runTest {
            val f = fixture()
            unlocked(f)
            f.manager.setLockDeferral { true }
            f.manager.onProcessStopped()
            f.elapsed.advanceMinutes(181)
            f.manager.onProcessStarted()
            assertTrue(f.manager.state.value is LockState.Locked)
        }

    @Test
    fun `zakljucavanje brise ViewModel-e i zatvara bazu, a listener se obavestava`() =
        runTest {
            val f = fixture()
            val session = unlocked(f)
            val vm =
                ViewModelProvider.create(
                    session,
                    object : ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : ViewModel> create(modelClass: Class<T>): T = CountingViewModel() as T
                    },
                )[CountingViewModel::class.java]
            val reasons = mutableListOf<LockReason>()
            f.manager.addLockListener { reasons += it }
            f.manager.lock()
            runCurrent()
            assertTrue(vm.cleared)
            assertTrue(session.isClosed)
            assertEquals(listOf(LockReason.MANUAL), reasons)
            assertEquals(LockState.Locked(), f.manager.state.value)
            assertThrows<IllegalStateException> { session.profileDao }
            // Drugo zakljucavanje je bez efekta.
            f.manager.lock()
            assertEquals(1, reasons.size)
        }

    @Test
    fun `pozajmica odlaze zatvaranje baze, a ekran je zakljucan odmah`() =
        runTest {
            val f = fixture()
            val session = unlocked(f)
            val lease = requireNotNull(f.manager.acquire())
            var observed: SessionContainer? = null
            f.manager.addSessionCloseListener {
                assertFalse(it.isClosed)
                observed = it
            }
            f.manager.lock()
            runCurrent()
            assertEquals(LockState.Locked(), f.manager.state.value)
            assertNull(observed)
            assertFalse(session.isClosed)
            assertNull(f.manager.acquire(), "nova pozajmica posle zakljucavanja nije moguca")
            advanceTimeBy(30.seconds)
            assertFalse(session.isClosed)
            lease.release()
            runCurrent()
            assertTrue(session.isClosed)
            assertEquals(session, observed)
            assertFalse(lease.cancelled.isCompleted)
        }

    @Test
    fun `jedno otkljucavanje ceka potpuno zatvaranje i vise tapova ne otvara vise promptova`() =
        runTest {
            val f = fixture()
            val old = unlocked(f)
            val lease = requireNotNull(f.manager.acquire())
            f.manager.lock()
            val unlock =
                f.manager.unlock { cipher ->
                    assertTrue(old.isClosed)
                    f.authenticator.authenticate(cipher)
                }
            repeat(2) { f.manager.unlock(f.authenticator) }
            runCurrent()

            assertEquals(LockState.Locked(), f.manager.state.value)
            assertTrue(f.manager.busy.value)
            assertEquals(1, f.opener.unlockCalls)
            assertEquals(1, f.authenticator.calls)
            lease.release()
            unlock.join()
            assertTrue(old.isClosed)
            assertEquals(2, f.opener.unlockCalls)
            assertEquals(2, f.authenticator.calls)
            assertTrue((f.manager.state.value as LockState.Unlocked).session !== old)
            assertFalse(f.manager.busy.value)
        }

    @Test
    fun `posle 60 sekundi zakljucavanje otkazuje posao i zatvara bazu`() =
        runTest {
            val f = fixture()
            val session = unlocked(f)
            val job =
                backgroundScope.async {
                    f.manager.withSession {
                        awaitCancellation()
                    }
                }
            runCurrent()
            f.manager.lock()
            runCurrent()
            val unlock =
                f.manager.unlock { cipher ->
                    assertTrue(session.isClosed)
                    f.authenticator.authenticate(cipher)
                }
            advanceTimeBy(59.seconds)
            assertFalse(session.isClosed)
            assertFalse(job.isCancelled)
            assertEquals(1, f.opener.unlockCalls)
            advanceTimeBy(2.seconds)
            unlock.join()
            assertTrue(session.isClosed)
            assertTrue(job.isCancelled)
            assertEquals(2, f.opener.unlockCalls)
            assertThrows<CancellationException> { job.await() }
        }

    @Test
    fun `zahtev koji ceka ne pokrece prompt kada ekran ode u pozadinu`() =
        runTest {
            val f = fixture()
            val old = unlocked(f)
            val lease = requireNotNull(f.manager.acquire())
            f.manager.lock()
            var active = true
            val unlock = f.manager.unlock(f.authenticator) { active }
            runCurrent()
            assertTrue(f.manager.busy.value)
            active = false
            lease.release()
            unlock.join()
            assertTrue(old.isClosed)
            assertFalse(f.manager.busy.value)
            assertEquals(1, f.opener.unlockCalls)
            assertEquals(1, f.authenticator.calls)
            assertEquals(LockState.Locked(), f.manager.state.value)

            active = true
            f.manager.unlock(f.authenticator) { active }.join()
            assertEquals(2, f.authenticator.calls)
        }

    @Test
    fun `withSession vraca null kad je zakljucano i vrednost kad je otvoreno`() =
        runTest {
            val f = fixture()
            assertNull(f.manager.withSession { 1 })
            unlocked(f)
            assertEquals(7, f.manager.withSession { 7 })
            runCurrent()
            f.manager.lock()
            runCurrent()
            assertNull(f.manager.withSession { 7 })
        }
}
