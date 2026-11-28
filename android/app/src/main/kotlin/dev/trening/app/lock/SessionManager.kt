package dev.trening.app.lock

import dev.trening.app.di.SessionContainer
import dev.trening.app.log.Logx
import dev.trening.data.prefs.LockTimeout
import dev.trening.data.security.DbOpenFailure
import dev.trening.data.security.OpenResult
import dev.trening.data.security.wipe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Pozvan posle zaključavanja, na niti koja zaključava. */
fun interface LockListener {
    fun onLocked(reason: LockReason)
}

/** Pozvan nakon zaključavanja ekrana i čekanja pozajmica, dok je baza još otvorena. */
internal fun interface SessionCloseListener {
    suspend fun beforeClose(session: SessionContainer)
}

/**
 * Hook za aktivan trening (T062/T044): dok vraća `true` (tajmer servis radi i upisuje serije), auto-lock se
 * odlaže, najviše [LockPolicy.MAX_DEFERRAL_MS] (3 h). Kad trening završi, zove se [SessionManager.onDeferralEnded].
 */
fun interface LockDeferral {
    fun isActive(): Boolean
}

/**
 * Pozajmica sesije za pozadinski posao (backup T053, WorkManager). Dok postoji, baza ostaje otvorena i posle
 * zaključavanja do [SessionManager.LEASE_WAIT]; posle toga se posao otkazuje ([cancelled]) i baza se zatvara.
 */
class SessionLease internal constructor(
    val session: SessionContainer,
    private val onRelease: (SessionLease) -> Unit,
) : AutoCloseable {
    /** Završava se kad zaključavanje prisilno prekida posao; posao treba da prestane i otpusti pozajmicu. */
    val cancelled: CompletableDeferred<Unit> = CompletableDeferred()

    fun release() = onRelease(this)

    override fun close() = release()
}

/**
 * Ishod zamene baze ([SessionManager.replaceDatabase], restore T061): [session] je nova otvorena sesija ili `null`
 * (ostaje zaključano, korisnik otključava normalnim putem), a [value] je ono što pozivalac vraća dalje.
 */
class SessionSwap<T>(
    val session: SessionContainer?,
    val value: T,
)

/** Ishod [SessionManager.recover]. */
sealed interface RecoverOutcome {
    /** Baza je otvorena pod novim Keystore ključem; stanje je [LockState.Unlocked]. */
    data object Opened : RecoverOutcome

    /** Oporavak nije uspeo; stanje je i dalje [LockState.Recovery], ništa nije obrisano. */
    data class Failed(
        val failure: DbOpenFailure,
    ) : RecoverOutcome

    /** Zahtev nije prihvaćen (drugi je u toku, nije `KljucNevazi`, app je u pozadini); ništa se nije promenilo. */
    data object Busy : RecoverOutcome
}

/**
 * Otvara i zatvara sesiju (TECH 5.2, 6.2). Živi u `AppContainer`-u koliko i proces.
 *
 * - **Stanje:** [state]; kapija i ekrani reaguju na njega. Samo [LockState.Unlocked] nosi [SessionContainer].
 * - **Otključavanje:** [unlock], [startFresh], [startFromBackup] (potvrda kroz [CipherAuthenticator]); greške
 *   se prevode kroz [LockPolicy.afterFailure].
 * - **Zaključavanje** ([lock]): stanje odmah postaje zaključano, ViewModel-i sesije se brišu, listener-i se
 *   obaveštavaju, a baza se zatvara kad nema pozajmica ([acquire]); najviše [LEASE_WAIT], pa se poslovi otkazuju.
 * - **Auto-lock:** [onProcessStopped] pamti monotoni sat, [onProcessStarted] zaključava posle isteka (D104).
 *
 * Nit: [state] i [busy] su `StateFlow`; izmene stanja idu pod [monitor], a spora posla (potvrda, otvaranje
 * baze) van njega.
 */
class SessionManager(
    private val opener: SessionOpener,
    private val screenLock: ScreenLockCheck,
    private val lockTimeouts: Flow<LockTimeout>,
    private val elapsedTime: ElapsedTime,
    private val scope: CoroutineScope,
    private val leaseWait: Duration = LEASE_WAIT,
    private val closeDatabase: (SessionContainer) -> Unit = SessionContainer::closeDatabase,
) {
    private val monitor = Any()
    private val mutableState = MutableStateFlow(idleState())
    private val mutableBusy = MutableStateFlow(false)
    private val leases = MutableStateFlow<Set<SessionLease>>(emptySet())
    private val listeners = mutableListOf<LockListener>()
    private val closeListeners = mutableListOf<SessionCloseListener>()
    private var closing: CompletableDeferred<Unit>? = null

    @Volatile private var timeout: LockTimeout = LockTimeout.DEFAULT

    @Volatile private var backgroundedAtMs: Long? = null

    @Volatile private var deferral: LockDeferral? = null

    val state: StateFlow<LockState> = mutableState.asStateFlow()

    /** `true` dok zahtev čeka zatvaranje, potvrdu ili otvaranje baze. */
    val busy: StateFlow<Boolean> = mutableBusy.asStateFlow()

    init {
        // Promena opcije važi odmah: sledeći povratak iz pozadine koristi novu vrednost.
        scope.launch { lockTimeouts.collect { timeout = it } }
    }

    // region otključavanje

    /** Prvi start, "Počni od nule": novi ključ i prazna baza. */
    fun startFresh(authenticator: CipherAuthenticator): Job = launchOpen(OpenPhase.CREATE, false, authenticator)

    /** Prvi start, "Imam backup": isti ključ i prazna baza, pa shell otvara ulaz u restore (T061). */
    fun startFromBackup(authenticator: CipherAuthenticator): Job = launchOpen(OpenPhase.CREATE, true, authenticator)

    /** Otključavanje postojeće baze. */
    fun unlock(authenticator: CipherAuthenticator): Job = unlock(authenticator) { true }

    fun unlock(
        authenticator: CipherAuthenticator,
        isScreenActive: () -> Boolean,
    ): Job = launchOpen(OpenPhase.UNLOCK, false, authenticator, isScreenActive)

    private fun launchOpen(
        phase: OpenPhase,
        restoreHandoff: Boolean,
        authenticator: CipherAuthenticator,
        isScreenActive: () -> Boolean = { true },
    ): Job =
        scope.launch {
            val pendingClose =
                synchronized(monitor) {
                    if (mutableBusy.value || !canOpen(phase) || !isScreenActive()) return@launch
                    mutableBusy.value = true
                    closing
                }
            try {
                pendingClose?.await()
                if (!synchronized(monitor) { canOpen(phase) && isScreenActive() }) return@launch
                val activeAuthenticator =
                    CipherAuthenticator { cipher ->
                        if (backgroundedAtMs == null && isScreenActive()) {
                            authenticator.authenticate(cipher)
                        } else {
                            AuthOutcome.Failed
                        }
                    }
                val result =
                    when (phase) {
                        OpenPhase.CREATE -> opener.create(activeAuthenticator)
                        OpenPhase.UNLOCK -> opener.unlock(activeAuthenticator)
                    }
                finishOpen(phase, restoreHandoff, result)
            } finally {
                mutableBusy.value = false
            }
        }

    /** Poziva se pod [monitor]. */
    private fun canOpen(phase: OpenPhase): Boolean {
        if (backgroundedAtMs != null || !screenLock.isDeviceSecure()) return false
        return when (phase) {
            OpenPhase.CREATE -> mutableState.value is LockState.FirstStart
            OpenPhase.UNLOCK -> mutableState.value is LockState.Locked
        }
    }

    private suspend fun finishOpen(
        phase: OpenPhase,
        restoreHandoff: Boolean,
        result: OpenResult<SessionContainer>,
    ) {
        when (result) {
            is OpenResult.Success -> accept(result.value, restoreHandoff)
            is OpenResult.Failure ->
                synchronized(monitor) {
                    val previous = (mutableState.value as? LockState.Locked)?.failures ?: 0
                    mutableState.value = LockPolicy.afterFailure(phase, result.failure, previous)
                }
        }
    }

    /** Otvorena sesija postaje [LockState.Unlocked], osim ako je telefon u međuvremenu ostao bez zaključavanja ekrana. */
    private suspend fun accept(
        session: SessionContainer,
        restoreHandoff: Boolean,
    ) {
        timeout = lockTimeouts.first()
        val accepted =
            synchronized(monitor) {
                // Telefon je u međuvremenu ostao bez zaključavanja ekrana: sesija se ne otvara.
                if (screenLock.isDeviceSecure()) {
                    backgroundedAtMs = null
                    mutableState.value = LockState.Unlocked(session, restoreHandoff)
                    true
                } else {
                    mutableState.value = idleState()
                    false
                }
            }
        if (!accepted) {
            session.destroyViewModels()
            session.closeDatabase()
        }
    }

    /**
     * Oporavak `KljucNevazi` (T070, opcija a): [dbKey] iz escrow-a otvara postojeću bazu pod novim Keystore ključem
     * ([SessionOpener.recover]). Radi samo iz [LockState.Recovery]; **preuzima** [dbKey] (briše ga uvek). Greška ne
     * menja stanje: korisnik ostaje na `KljucNevazi`. Posao radi u opsegu menadžera, pa preživljava nestanak ekrana.
     */
    suspend fun recover(
        dbKey: ByteArray,
        authenticator: CipherAuthenticator,
    ): RecoverOutcome {
        val pendingClose =
            synchronized(monitor) {
                val allowed =
                    !mutableBusy.value &&
                        mutableState.value is LockState.Recovery &&
                        backgroundedAtMs == null &&
                        screenLock.isDeviceSecure()
                if (!allowed) {
                    dbKey.wipe()
                    return RecoverOutcome.Busy
                }
                mutableBusy.value = true
                closing
            }
        return scope
            .async {
                try {
                    pendingClose?.await()
                    val activeAuthenticator =
                        CipherAuthenticator { cipher ->
                            if (backgroundedAtMs == null) authenticator.authenticate(cipher) else AuthOutcome.Failed
                        }
                    when (val result = opener.recover(dbKey, activeAuthenticator)) {
                        is OpenResult.Success -> {
                            accept(result.value, restoreHandoff = false)
                            RecoverOutcome.Opened
                        }
                        is OpenResult.Failure -> RecoverOutcome.Failed(result.failure)
                    }
                } finally {
                    dbKey.wipe()
                    mutableBusy.value = false
                }
            }.await()
    }

    // endregion

    // region zaključavanje

    /** Ručno "Zaključaj" (Podešavanja, T056). */
    fun lock() = lock(LockReason.MANUAL)

    internal fun lock(reason: LockReason) {
        val session: SessionContainer
        val toNotify: List<LockListener>
        val beforeClose: List<SessionCloseListener>
        val pendingClose = CompletableDeferred<Unit>()
        synchronized(monitor) {
            val current = mutableState.value as? LockState.Unlocked ?: return
            session = current.session
            closing = pendingClose
            mutableState.value = idleState()
            toNotify = listeners.toList()
            beforeClose = closeListeners.toList()
        }
        // Prvo ViewModel-i i lock listener-i, pa pozajmice i čitanja pre zatvaranja baze.
        try {
            session.destroyViewModels()
            toNotify.forEach {
                try {
                    it.onLocked(reason)
                } catch (_: Exception) {
                    Logx.w(TAG, "lock_listener_failed")
                }
            }
        } finally {
            scope.launch {
                try {
                    waitForLeases(session)
                    beforeClose.forEach {
                        try {
                            withTimeoutOrNull(CLOSE_LISTENER_WAIT) { it.beforeClose(session) }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            Logx.w(TAG, "session_close_listener_failed")
                        }
                    }
                } finally {
                    try {
                        closeDatabase(session)
                    } catch (_: Exception) {
                        synchronized(monitor) { mutableState.value = LockState.CloseFailed }
                        Logx.e(TAG, "lock_close_failed")
                    } finally {
                        synchronized(monitor) { closing = null }
                        pendingClose.complete(Unit)
                    }
                }
            }
        }
    }

    private suspend fun waitForLeases(session: SessionContainer) {
        val drained =
            withTimeoutOrNull(leaseWait) {
                leases.first { held -> held.none { it.session === session } }
            }
        if (drained == null) {
            leases.value.filter { it.session === session }.forEach { it.cancelled.complete(Unit) }
        }
    }

    fun addLockListener(listener: LockListener): AutoCloseable {
        synchronized(monitor) { listeners += listener }
        return AutoCloseable { synchronized(monitor) { listeners -= listener } }
    }

    internal fun addSessionCloseListener(listener: SessionCloseListener): AutoCloseable {
        synchronized(monitor) { closeListeners += listener }
        return AutoCloseable { synchronized(monitor) { closeListeners -= listener } }
    }

    // endregion

    // region pozadinski poslovi

    /** Pozajmica otvorene sesije, ili `null` ako je zaključano. Pozivalac je mora otpustiti ([SessionLease.release]). */
    fun acquire(): SessionLease? =
        synchronized(monitor) {
            val session = (mutableState.value as? LockState.Unlocked)?.session ?: return null
            val lease = SessionLease(session, ::release)
            leases.update { it + lease }
            lease
        }

    private fun release(lease: SessionLease) {
        leases.update { it - lease }
    }

    /**
     * Izvršava [block] sa pozajmicom. Vraća `null` ako je zaključano. Ako zaključavanje prisilno prekine posao
     * (posle [LEASE_WAIT]), [block] se otkazuje i baca se [CancellationException].
     */
    suspend fun <T> withSession(block: suspend (SessionContainer) -> T): T? {
        val lease = acquire() ?: return null
        try {
            return coroutineScope {
                val scopeJob = coroutineContext.job
                val watcher =
                    launch {
                        lease.cancelled.await()
                        scopeJob.cancel(CancellationException("Aplikacija je zaključana"))
                    }
                try {
                    block(lease.session)
                } finally {
                    watcher.cancel()
                }
            }
        } finally {
            lease.release()
        }
    }

    // endregion

    // region zamena baze (restore, T061)

    /**
     * Zatvara tekuću sesiju (ako je ima) i čeka da se baza zatvori, pa izvršava [block] dok je baza **zatvorena**
     * i dok je kapija zauzeta ([busy]: lock ekran u tom trenutku ne pokreće otključavanje). [block] menja fajlove
     * baze i vraća novu sesiju, koja odmah postaje [LockState.Unlocked], ili `null` kad treba ostati zaključano.
     * Vraća `null` bez ikakve promene ako je kapija već zauzeta ili se baza nije zatvorila ([LockState.CloseFailed]).
     * Zatvaranje čeka pozajmice najviše [LEASE_WAIT] (kao [lock]). Ne zvati iz ViewModel-a sesije: zaključavanje
     * ga briše, pa posao mora da živi u opsegu van sesije.
     */
    suspend fun <T> replaceDatabase(block: suspend () -> SessionSwap<T>): T? {
        synchronized(monitor) {
            if (mutableBusy.value) return null
            mutableBusy.value = true
        }
        try {
            lock(LockReason.MANUAL)
            awaitClosed()
            if (mutableState.value is LockState.CloseFailed) return null
            val swap = block()
            val session = swap.session
            synchronized(monitor) {
                if (session != null && screenLock.isDeviceSecure()) {
                    backgroundedAtMs = null
                    mutableState.value = LockState.Unlocked(session)
                } else {
                    // Zaključavanje ekrana je u međuvremenu uklonjeno: sesija se ne otvara (kao u [finishOpen]).
                    if (session != null) {
                        session.destroyViewModels()
                        closeDatabase(session)
                    }
                    mutableState.value = idleState()
                }
            }
            return swap.value
        } finally {
            mutableBusy.value = false
        }
    }

    /** Čeka da se završi zatvaranje baze koje je već u toku ([lock]); odmah vraća ako ga nema. */
    suspend fun awaitClosed() {
        val pending = synchronized(monitor) { closing }
        pending?.await()
    }

    // endregion

    // region auto-lock

    /** Poslednja aktivnost odlazi u pozadinu (TECH 6.2): pamti monotoni sat. */
    fun onProcessStopped() {
        backgroundedAtMs = elapsedTime.nowMs()
    }

    /** Prva aktivnost se vraća: zaključava ako je odsustvo duže od opcije (AT31). */
    fun onProcessStarted() {
        val stoppedAt = backgroundedAtMs
        backgroundedAtMs = null
        if (mutableState.value !is LockState.Unlocked) {
            refresh()
            return
        }
        when {
            !screenLock.isDeviceSecure() -> lock(LockReason.AUTO)
            stoppedAt != null && shouldLockAfter(elapsedTime.nowMs() - stoppedAt) -> lock(LockReason.AUTO)
        }
    }

    private fun shouldLockAfter(awayMs: Long): Boolean =
        LockPolicy.shouldAutoLock(awayMs, timeout, deferral?.isActive() == true)

    /** Hook za aktivan trening (T062); `null` ga uklanja. */
    fun setLockDeferral(value: LockDeferral?) {
        deferral = value
    }

    /**
     * Trening je završio. Ako je app u pozadini i vreme za zaključavanje je prošlo, zaključava se sada; ako je u
     * prvom planu, zaključavanje ide uobičajenim putem pri sledećem odlasku u pozadinu.
     */
    fun onDeferralEnded() {
        val stoppedAt = backgroundedAtMs ?: return
        if (mutableState.value is LockState.Unlocked &&
            LockPolicy.shouldAutoLock(elapsedTime.nowMs() - stoppedAt, timeout, deferralActive = false)
        ) {
            lock(LockReason.AUTO)
        }
    }

    // endregion

    // region stanje van sesije

    /** Ponovo proverava zaključavanje ekrana i da li postoji ključ (povratak iz Podešavanja telefona). */
    fun refresh() {
        synchronized(monitor) {
            when (mutableState.value) {
                is LockState.NoScreenLock, is LockState.FirstStart, is LockState.Locked -> {
                    val next = idleState()
                    // Ista vrsta stanja zadržava poslednju grešku (npr. poruku iz neuspelog pokušaja).
                    if (next::class != mutableState.value::class) mutableState.value = next
                }
                is LockState.Recovery, LockState.SchemaMismatch, LockState.CloseFailed, is LockState.Unlocked -> Unit
            }
        }
    }

    /** "Ne mogu da otključam" posle uzastopnih neuspeha: ponuda `KljucNevazi` (korisnik bira). */
    fun openRecovery() {
        synchronized(monitor) {
            val current = mutableState.value as? LockState.Locked ?: return
            mutableState.value = LockState.Recovery(current.failure ?: DbOpenFailure.NotAuthenticated)
        }
    }

    /** Nazad sa ekrana oporavka ili greške šeme na lock ekran (novi pokušaj). */
    fun backToLock() {
        synchronized(monitor) {
            val current = mutableState.value
            if (current is LockState.Recovery || current is LockState.SchemaMismatch) mutableState.value = idleState()
        }
    }

    /** Handoff je potrošen (shell je otvorio restore): sprečava ponovno otvaranje posle rotacije. */
    fun consumeRestoreHandoff() {
        mutableState.update { current ->
            if (current is LockState.Unlocked &&
                current.restoreHandoff
            ) {
                current.copy(restoreHandoff = false)
            } else {
                current
            }
        }
    }

    // endregion

    private fun idleState(): LockState =
        when {
            !screenLock.isDeviceSecure() -> LockState.NoScreenLock
            opener.hasStoredKey() -> LockState.Locked()
            else -> LockState.FirstStart()
        }

    companion object {
        private const val TAG = "Lock"
        private val CLOSE_LISTENER_WAIT = 5.seconds

        /** Koliko zaključavanje čeka pozajmice pre nego što otkaže poslove (TECH 6.2). */
        val LEASE_WAIT: Duration = 60.seconds
    }
}
