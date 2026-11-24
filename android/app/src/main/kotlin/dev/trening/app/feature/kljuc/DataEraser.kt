package dev.trening.app.feature.kljuc

import android.content.ContentResolver
import android.content.Intent
import dev.trening.app.log.Logx
import dev.trening.data.security.LocalDataWipe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Ishod [DataEraser.erase]. */
enum class EraseOutcome {
    /** Baza, ključevi, podešavanja i dozvole su obrisani: sledeći start je prazna instalacija. */
    DONE,

    /** Fajl baze nije mogao da se obriše: ključevi i podešavanja su netaknuti, pa baza ostaje čitljiva. */
    DATABASE_NOT_DELETED,

    /** Baza je obrisana, ali neki fajl ključa nije; ostatak je obrisan koliko je moguće. */
    KEYS_NOT_DELETED,
}

/**
 * Brisanje svih lokalnih podataka (DB 7.3, TECH 6.7): zajednički deo "Obriši sve podatke" (Podešavanja) i
 * "Počni od nule" (`KljucNevazi`). Poziva se dok je baza **zatvorena** (`SessionManager.replaceDatabase`).
 * Fajlovi backupa na Drive-u se ne diraju (korisnikovi su).
 */
fun interface DataEraser {
    suspend fun erase(): EraseOutcome

    companion object {
        /** Reč koju korisnik kuca da potvrdi nepovratno brisanje (PRD F11, TECH 6.4, 6.7). */
        const val CONFIRMATION_WORD = "OBRIŠI"
    }
}

/**
 * Produkcijski [DataEraser]. Redosled: poslovi u pozadini, fajlovi baze i ključeva ([LocalDataWipe], baza prvo),
 * podešavanja (DataStore), SAF dozvole. Ako fajl baze ne može da se obriše, staje se pre ključeva i podešavanja.
 *
 * - [cancelSteps] prekidaju WorkManager poslove, alarme, notifikacije i servis tajmera; neuspeh jednog koraka ne
 *   zaustavlja ostale. T069 (backup WorkManager) i T084 (podsetnici) dodaju svoje korake u `AppContainer.dataEraser`.
 * - [clearPreferences] je `AppPreferences.clearAll` (DataStore ostaje otvoren u procesu, pa se prazni, ne briše).
 * - [releaseUriPermissions] oslobađa sve trajne SAF dozvole aplikacije.
 */
class AppDataEraser(
    private val cancelSteps: List<suspend () -> Unit>,
    private val wipe: LocalDataWipe,
    private val clearPreferences: suspend () -> Unit,
    private val releaseUriPermissions: () -> Unit,
    private val io: CoroutineDispatcher,
) : DataEraser {
    override suspend fun erase(): EraseOutcome =
        withContext(io) {
            cancelSteps.forEachIndexed { index, step -> guarded("cancel_$index") { step() } }
            val files = wipe.wipe()
            if (files.databaseFailed) return@withContext EraseOutcome.DATABASE_NOT_DELETED
            guarded("clear_preferences") { clearPreferences() }
            guarded("release_uri_permissions") { releaseUriPermissions() }
            if (files.complete) EraseOutcome.DONE else EraseOutcome.KEYS_NOT_DELETED
        }

    /** Jedan neuspeh ne sme da zaustavi ostatak brisanja; u logu je samo kod koraka. */
    private suspend fun guarded(
        step: String,
        block: suspend () -> Unit,
    ) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Logx.w(TAG, "erase_step_failed:$step")
        }
    }
}

internal fun releaseAllUriPermissions(resolver: ContentResolver) {
    resolver.persistedUriPermissions.forEach { permission ->
        var flags = 0
        if (permission.isReadPermission) flags = flags or Intent.FLAG_GRANT_READ_URI_PERMISSION
        if (permission.isWritePermission) flags = flags or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            resolver.releasePersistableUriPermission(permission.uri, flags)
        } catch (_: SecurityException) {
            Logx.w(TAG, "erase_step_failed:release_uri_permissions")
        }
    }
}

private const val TAG = "Erase"
