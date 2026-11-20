package dev.trening.app.domain

import androidx.annotation.MainThread
import androidx.lifecycle.SavedStateHandle
import java.util.UUID

/** ViewModel poziva [forAction] pri prikazu akcije, pa ga svi pokušaji koriste do kraja akcije. */
class IdempotencyKeys(
    private val savedState: SavedStateHandle,
) {
    @MainThread
    fun forAction(action: String): String {
        val key = storageKey(action)
        return savedState.get<String>(key) ?: UUID.randomUUID().toString().also { savedState[key] = it }
    }

    @MainThread
    fun clear(action: String) {
        savedState.remove<String>(storageKey(action))
    }

    private fun storageKey(action: String): String = "command_idempotency:$action"
}
