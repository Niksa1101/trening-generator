package dev.trening.app.lock

import dev.trening.data.security.DbOpenFailure
import dev.trening.data.security.isWiped
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Oporavak ključa iz escrow-a (T070, `KljucNevazi` opcija a): samo iz `Recovery`, greška ne menja stanje. */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionManagerRecoverTest {
    private fun TestScope.inRecovery(failure: DbOpenFailure = DbOpenFailure.KeyInvalidated): LockFixture {
        val f = LockFixture(backgroundScope, stored = true).also { runCurrent() }
        f.opener.unlockFailures += failure
        f.manager.unlock(f.authenticator)
        runCurrent()
        assertEquals(LockState.Recovery(failure), f.manager.state.value)
        return f
    }

    @Test
    fun `kljuc iz escrow-a otvara bazu, stanje postaje otkljucano, a kljuc se brise`() =
        runTest {
            val f = inRecovery()
            val key = ByteArray(32) { (it + 1).toByte() }
            val expected = key.copyOf()

            val outcome = f.manager.recover(key, f.authenticator)

            assertEquals(RecoverOutcome.Opened, outcome)
            assertTrue(f.manager.state.value is LockState.Unlocked)
            assertEquals(1, f.opener.recoverCalls)
            assertTrue(expected.contentEquals(f.opener.recoveredKeys.single()))
            assertTrue(key.isWiped())
            assertFalse(f.manager.busy.value)
        }

    @Test
    fun `greska oporavka ostavlja KljucNevazi i ne brise nista`() =
        runTest {
            val f = inRecovery()
            f.opener.recoverFailures += DbOpenFailure.WrongKey

            val outcome = f.manager.recover(ByteArray(32) { 7 }, f.authenticator)

            assertEquals(RecoverOutcome.Failed(DbOpenFailure.WrongKey), outcome)
            assertEquals(LockState.Recovery(DbOpenFailure.KeyInvalidated), f.manager.state.value)
            assertFalse(f.manager.busy.value)
        }

    @Test
    fun `otkazana potvrda je NotAuthenticated i stanje ostaje`() =
        runTest {
            val f = inRecovery()
            f.authenticator.succeed = false

            val outcome = f.manager.recover(ByteArray(32) { 7 }, f.authenticator)

            assertEquals(RecoverOutcome.Failed(DbOpenFailure.NotAuthenticated), outcome)
            assertTrue(f.manager.state.value is LockState.Recovery)
        }

    @Test
    fun `van KljucNevazi se ne prihvata, a kljuc se ipak brise`() =
        runTest {
            val f = LockFixture(backgroundScope, stored = true).also { runCurrent() }
            val key = ByteArray(32) { 9 }

            val outcome = f.manager.recover(key, f.authenticator)

            assertEquals(RecoverOutcome.Busy, outcome)
            assertEquals(0, f.opener.recoverCalls)
            assertTrue(key.isWiped())
            assertEquals(LockState.Locked(), f.manager.state.value)
        }

    @Test
    fun `bez zakljucavanja ekrana oporavak se ne pokrece`() =
        runTest {
            val f = inRecovery()
            f.screenLock.secure = false

            val outcome = f.manager.recover(ByteArray(32) { 7 }, f.authenticator)

            assertEquals(RecoverOutcome.Busy, outcome)
            assertEquals(0, f.opener.recoverCalls)
        }
}
