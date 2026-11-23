package dev.trening.app.notification

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Akcija obaveštenja "Sačuvaj nedeljni backup" (T069); jedina akcija sa bele liste, bez extras (D139). */
const val ACTION_SAVE_BACKUP = "dev.trening.action.SAVE_BACKUP"

/**
 * Zahtev da "Danas" otvori picker za backup čim se prikaže (tap na obaveštenje, TECH 7.3). Živi u procesu: ako je app
 * zaključana, zahtev čeka otključavanje i prvi "Danas". "Danas" ga troši samo kad je kartica "fajl po fajl" zaista
 * dospela, pa spoljni Intent ne može da otvori ništa što korisnik već ne vidi na ekranu.
 */
class BackupSaveRequest {
    private val mutablePending = MutableStateFlow(false)
    val pending: StateFlow<Boolean> = mutablePending.asStateFlow()

    fun request() {
        mutablePending.value = true
    }

    fun clear() {
        mutablePending.value = false
    }
}
