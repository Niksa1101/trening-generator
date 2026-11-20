package dev.trening.app.lock

import dev.trening.data.prefs.LockTimeout
import dev.trening.data.security.DbOpenFailure
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LockPolicyTest {
    private val minute = 60_000L

    @Test
    fun `odmah zakljucava pri svakom povratku`() {
        assertTrue(LockPolicy.shouldAutoLock(0, LockTimeout.IMMEDIATELY, deferralActive = false))
        assertTrue(LockPolicy.shouldAutoLock(1, LockTimeout.IMMEDIATELY, deferralActive = false))
    }

    @Test
    fun `zakljucava tek kad je odsustvo duze od opcije`() {
        LockTimeout.entries.filter { it != LockTimeout.IMMEDIATELY }.forEach { option ->
            val limit = option.minutes * minute
            assertFalse(LockPolicy.shouldAutoLock(limit - 1, option, false), "$option tik pre")
            assertFalse(LockPolicy.shouldAutoLock(limit, option, false), "$option tacno na granici")
            assertTrue(LockPolicy.shouldAutoLock(limit + 1, option, false), "$option tik posle")
        }
    }

    @Test
    fun `negativno odsustvo zakljucava`() {
        assertTrue(LockPolicy.shouldAutoLock(-1, LockTimeout.FIFTEEN_MINUTES, deferralActive = false))
    }

    @Test
    fun `aktivan trening odlaze zakljucavanje najvise tri sata`() {
        val threeHours = LockPolicy.MAX_DEFERRAL_MS
        assertFalse(LockPolicy.shouldAutoLock(threeHours, LockTimeout.FIVE_MINUTES, deferralActive = true))
        assertTrue(LockPolicy.shouldAutoLock(threeHours + 1, LockTimeout.FIVE_MINUTES, deferralActive = true))
        assertFalse(LockPolicy.shouldAutoLock(10 * minute, LockTimeout.IMMEDIATELY, deferralActive = true))
    }

    @Test
    fun `svaka greska otvaranja ima obradu, a samo needsRecovery vodi na KljucNevazi`() {
        val all = DbOpenFailure::class.sealedSubclasses.map { requireNotNull(it.objectInstance) }
        assertTrue(all.size >= 10, "ocekivano je bar 10 tipova, a nadjeno ${all.size}")
        all.forEach { failure ->
            OpenPhase.entries.forEach { phase ->
                val next = LockPolicy.afterFailure(phase, failure, previousFailures = 0)
                assertEquals(failure.needsRecovery, next is LockState.Recovery, "$failure/$phase -> $next")
            }
        }
    }

    @Test
    fun `prolazne greske su pokusaj ponovo, a SchemaMismatch nikad ne nudi brisanje`() {
        listOf(
            DbOpenFailure.NotAuthenticated,
            DbOpenFailure.KeystoreUnavailable,
            DbOpenFailure.KeyFileReadFailed,
        ).forEach {
            assertEquals(LockState.Locked(it, 1), LockPolicy.afterFailure(OpenPhase.UNLOCK, it, 0))
        }
        assertEquals(
            LockState.FirstStart(DbOpenFailure.KeyFileWriteFailed),
            LockPolicy.afterFailure(OpenPhase.CREATE, DbOpenFailure.KeyFileWriteFailed, 0),
        )
        assertEquals(
            LockState.SchemaMismatch,
            LockPolicy.afterFailure(OpenPhase.UNLOCK, DbOpenFailure.SchemaMismatch, 2),
        )
    }

    @Test
    fun `posle tri uzastopna neuspeha nudi se oporavak`() {
        val failure = DbOpenFailure.KeystoreUnavailable
        var state = LockPolicy.afterFailure(OpenPhase.UNLOCK, failure, 0) as LockState.Locked
        assertFalse(state.offerRecovery)
        state = LockPolicy.afterFailure(OpenPhase.UNLOCK, failure, state.failures) as LockState.Locked
        assertFalse(state.offerRecovery)
        state = LockPolicy.afterFailure(OpenPhase.UNLOCK, failure, state.failures) as LockState.Locked
        assertTrue(state.offerRecovery)
    }
}
