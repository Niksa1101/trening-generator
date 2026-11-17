package dev.trening.app.lock

import dev.trening.app.di.SessionContainer
import dev.trening.data.prefs.LockTimeout
import dev.trening.data.security.DbOpenFailure
import dev.trening.data.security.OpenResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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

/** Pozvan posle zaključavanja (T084 otkazuje podsetnike sa osetljivim sadržajem i sl.), na niti koja zaključava. */
fun interface LockListener {
    fun onLocked(reason: LockReason)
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
) {
    private val monitor = Any()
    private val mutableState = MutableStateFlow(idleState())
    private val mutableBusy = MutableStateFlow(false)
    private val leases = MutableStateFlow<Set<SessionLease>>(emptySet())
    private val listeners = mutableListOf<LockListener>()

    @Volatile private var timeout: LockTimeout = LockTimeout.DEFAULT

    @Volatile private var backgroundedAtMs: Long? = null

    @Volatile private var deferral: LockDeferral? = null

    val state: StateFlow<LockState> = mutableState.asStateFlow()

    /** `true` dok traje potvrda ili otvaranje baze (dugmad se isključuju, drugi poziv se ignoriše). */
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
    fun unlock(authenticator: CipherAuthenticator): Job = launchOpen(OpenPhase.UNLOCK, false, authenticator)

    private fun launchOpen(
        phase: OpenPhase,
        restoreHandoff: Boolean,
        authenticator: CipherAuthenticator,
    ): Job =
        scope.launch {
            if (!beginOpen(phase)) return@launch
            try {
                val result =
                    when (phase) {
                        OpenPhase.CREATE -> opener.create(authenticator)
                        OpenPhase.UNLOCK -> opener.unlock(authenticator)
                    }
                finishOpen(phase, restoreHandoff, result)
            } finally {
                mutableBusy.value = false
            }
        }

    /** Samo jedna operacija odjednom, i samo iz stanja koje je za nju predviđeno. */
    private fun beginOpen(phase: OpenPhase): Boolean =
        synchronized(monitor) {
            val allowed =
                when (phase) {
                    OpenPhase.CREATE -> mutableState.value is LockState.FirstStart
                    OpenPhase.UNLOCK -> mutableState.value is LockState.Locked
                }
            if (!allowed || mutableBusy.value) {
                false
            } else {
                mutableBusy.value = true
                true
            }
        }

    private suspend fun finishOpen(
        phase: OpenPhase,
        restoreHandoff: Boolean,
        result: OpenResult<SessionContainer>,
    ) {
        when (result) {
            is OpenResult.Success -> {
                timeout = lockTimeouts.first()
                val session = result.value
                val accepted =
                    synchronized(monitor) {
                        // Telefon je u međuvremenu ostao bez zaključavanja ekrana: sesija se ne otvara.
                        if (screenLock.isDeviceSecure()) {
                            backgroundedAtMs = null
                            mutableState.value = LockState.Unlocked(session, restoreHandoff)
                            true
                        } else {
                            false
                        }
                    }
                if (!accepted) {
                    session.destroyViewModels()
                    session.closeDatabase()
                    mutableState.value = idleState()
                }
            }
            is OpenResult.Failure ->
                synchronized(monitor) {
                    val previous = (mutableState.value as? LockState.Locked)?.failures ?: 0
                    mutableState.value = LockPolicy.afterFailure(phase, result.failure, previous)
                }
        }
    }

    // endregion

    // region zaključavanje

    /** Ručno "Zaključaj" (Podešavanja, T056). */
    fun lock() = lock(LockReason.MANUAL)

    internal fun lock(reason: LockReason) {
        val session: SessionContainer
        val toNotify: List<LockListener>
        synchronized(monitor) {
            val current = mutableState.value as? LockState.Unlocked ?: return
            session = current.session
            mutableState.value = idleState()
            backgroundedAtMs = null
            toNotify = listeners.toList()
        }
        // Prvo ViewModel-i (prekidaju upite), pa listener-i, pa baza kad nema pozajmica.
        session.destroyViewModels()
        toNotify.forEach { it.onLocked(reason) }
        scope.launch { closeWhenUnleased(session) }
    }

    private suspend fun closeWhenUnleased(session: SessionContainer) {
        val drained =
            withTimeoutOrNull(leaseWait) {
                leases.first { held -> held.none { it.session === session } }
            }
        if (drained == null) {
            leases.value.filter { it.session === session }.forEach { it.cancelled.complete(Unit) }
        }
        session.closeDatabase()
    }

    fun addLockListener(listener: LockListener): AutoCloseable {
        synchronized(monitor) { listeners += listener }
        return AutoCloseable { synchronized(monitor) { listeners -= listener } }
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

    // region auto-lock

    /** `ProcessLifecycleOwner` `ON_STOP` (TECH 6.2): pamti monotoni sat. */
    fun onProcessStopped() {
        backgroundedAtMs = elapsedTime.nowMs()
    }

    /** `ProcessLifecycleOwner` `ON_START`: zaključava ako je odsustvo duže od opcije (AT31). */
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
                is LockState.Recovery, LockState.SchemaMismatch, is LockState.Unlocked -> Unit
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
        /** Koliko zaključavanje čeka pozajmice pre nego što otkaže poslove (TECH 6.2). */
        val LEASE_WAIT: Duration = 60.seconds
    }
}
