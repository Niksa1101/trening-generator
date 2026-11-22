package dev.trening.app.lock

import dev.trening.app.di.SessionContainer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Zamena baze za restore (T061): baza je zatvorena dok traje posao, kapija zauzeta, nova sesija odmah otvorena. */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionManagerReplaceTest {
    private fun TestScope.fixture(closeDatabase: (SessionContainer) -> Unit = SessionContainer::closeDatabase) =
        LockFixture(backgroundScope, stored = true, closeDatabase = closeDatabase).also { runCurrent() }

    private suspend fun TestScope.unlocked(f: LockFixture): SessionContainer {
        f.manager.unlock(f.authenticator).join()
        runCurrent()
        return (f.manager.state.value as LockState.Unlocked).session
    }

    @Test
    fun `zatvara staru sesiju pre posla, drzi kapiju zauzetom i otvara novu`() =
        runTest {
            val closed = mutableListOf<SessionContainer>()
            val f = fixture { closed += it }
            val old = unlocked(f)
            val replacement = SessionContainer()
            var closedBefore = false
            var busyDuring = false

            val result =
                f.manager.replaceDatabase {
                    closedBefore = old in closed
                    busyDuring = f.manager.busy.value
                    SessionSwap(replacement, "gotovo")
                }

            assertEquals("gotovo", result)
            assertTrue(closedBefore, "baza mora biti zatvorena pre posla")
            assertTrue(busyDuring)
            assertFalse(f.manager.busy.value)
            assertSame(replacement, (f.manager.state.value as LockState.Unlocked).session)
        }

    @Test
    fun `bez nove sesije ostaje zakljucano`() =
        runTest {
            val f = fixture()
            unlocked(f)

            val result = f.manager.replaceDatabase { SessionSwap(null, 7) }

            assertEquals(7, result)
            assertEquals(LockState.Locked(), f.manager.state.value)
        }

    @Test
    fun `radi i bez otvorene sesije (KljucNevazi, prvi start)`() =
        runTest {
            val f = LockFixture(backgroundScope, stored = false).also { runCurrent() }
            val replacement = SessionContainer()

            val result = f.manager.replaceDatabase { SessionSwap(replacement, true) }

            assertEquals(true, result)
            assertSame(replacement, (f.manager.state.value as LockState.Unlocked).session)
        }

    @Test
    fun `zauzeta kapija vraca null i ne izvrsava posao`() =
        runTest {
            val f = fixture()
            unlocked(f)
            val gate = CompletableDeferred<Unit>()
            val first = async { f.manager.replaceDatabase { gate.await().let { SessionSwap(null, 1) } } }
            runCurrent()

            var ran = false
            assertNull(f.manager.replaceDatabase { SessionSwap(null, 2).also { ran = true } })
            assertFalse(ran)

            gate.complete(Unit)
            assertEquals(1, first.await())
        }

    @Test
    fun `uklonjeno zakljucavanje ekrana ne otvara novu sesiju`() =
        runTest {
            val f = fixture()
            unlocked(f)
            val replacement = SessionContainer()

            f.manager.replaceDatabase {
                f.screenLock.secure = false
                SessionSwap(replacement, Unit)
            }

            assertEquals(LockState.NoScreenLock, f.manager.state.value)
            assertTrue(replacement.isClosed)
        }
}
