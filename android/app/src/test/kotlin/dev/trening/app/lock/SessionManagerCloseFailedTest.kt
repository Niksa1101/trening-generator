package dev.trening.app.lock

import dev.trening.app.di.SessionContainer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Restore ne sme da menja fajlove dok se baza nije zatvorila (T061); Robolectric zbog `Logx`. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SessionManagerCloseFailedTest {
    @Test
    fun neuspeloZatvaranjeBazeNeIzvrsavaPosao() =
        runTest {
            val f = LockFixture(backgroundScope, stored = true, closeDatabase = { error("zatvaranje ne uspeva") })
            runCurrent()
            f.manager.unlock(f.authenticator).join()
            runCurrent()
            var ran = false

            val result = f.manager.replaceDatabase { SessionSwap<Int>(SessionContainer(), 1).also { ran = true } }
            runCurrent()

            assertNull(result)
            assertFalse(ran)
            assertEquals(LockState.CloseFailed, f.manager.state.value)
        }
}
