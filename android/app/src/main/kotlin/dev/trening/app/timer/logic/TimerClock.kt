package dev.trening.app.timer.logic

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Cista logika sata tajmera (TECH 8.2, port web/src/components/timer/clock.ts).
// Stanje se racuna iz monotonog sata (`SystemClock.elapsedRealtime()`), nikad iz brojaca tikova:
// `endElapsed = startElapsed + durationMs + pausedMs`. Bez I/O i bez sata: `now` je uvek parametar.
// Zidni sat (`startWall`) sluzi samo za oporavak posle reboot-a, kad se `elapsedRealtime` resetuje.

/** Trenutak u oba sata: monotoni (`elapsedRealtime`) i zidni (epoch ms). */
@Serializable
data class Moment(
    val elapsedMs: Long,
    val wallMs: Long,
)

/** Vrsta tajmera. */
@Serializable
sealed interface ClockMode {
    /** Odbrojavanje do kraja (pauza "300s", "Do 90s", "5s po pon."). */
    @Serializable
    @SerialName("countdown")
    data class Countdown(
        val durationMs: Long,
    ) : ClockMode

    /** Merenje proteklog vremena (pauza "min"). */
    @Serializable
    @SerialName("stopwatch")
    data object Stopwatch : ClockMode

    /** Intervali (EMOM, beep test); `rounds = null` = bez kraja (beep test). */
    @Serializable
    @SerialName("interval")
    data class Interval(
        val intervalMs: Long,
        val rounds: Int?,
    ) : ClockMode
}

/**
 * Sat tajmera. `startElapsed` moze biti u buducnosti (odlozen start, priprema pre EMOM-a).
 * Pauza pamti oba sata (`pausedAtElapsed`, `pausedAtWall`) da bi se mogla vratiti posle reboot-a.
 */
@Serializable
data class TimerClock(
    val mode: ClockMode,
    val startElapsed: Long,
    val startWall: Long,
    val pausedAtElapsed: Long? = null,
    val pausedAtWall: Long? = null,
    /** Ukupno trajanje ranijih pauza (ms). */
    val pausedMs: Long = 0,
) {
    val paused: Boolean get() = pausedAtElapsed != null

    companion object {
        /** Odbrojavanje; `delayMs` odlaze start (priprema). */
        fun countdown(
            now: Moment,
            durationMs: Long,
            delayMs: Long = 0,
        ): TimerClock = started(ClockMode.Countdown(durationMs), now, delayMs)

        fun stopwatch(now: Moment): TimerClock = started(ClockMode.Stopwatch, now, 0)

        fun interval(
            now: Moment,
            intervalMs: Long,
            rounds: Int?,
            delayMs: Long = 0,
        ): TimerClock = started(ClockMode.Interval(intervalMs, rounds), now, delayMs)

        private fun started(
            mode: ClockMode,
            now: Moment,
            delayMs: Long,
        ) = TimerClock(mode, startElapsed = now.elapsedMs + delayMs, startWall = now.wallMs + delayMs)
    }
}

/** Stanje sata u trenutku `now` (kao `ClockState` u TS-u). */
data class ClockState(
    /** Proteklo vreme bez pauza (ms). */
    val elapsedMs: Long,
    /** Odbrojavanje: do kraja; interval: do kraja tekuceg intervala; stoperica: `null`. */
    val remainingMs: Long?,
    /** Odbrojavanje posle isteka (ms), inace 0. */
    val overtimeMs: Long,
    /** Odbrojavanje isteklo ili su svi intervali zavrseni. */
    val expired: Boolean,
    /** Interval: tekuci interval od 0 (posle kraja = broj intervala); ostalo 0. */
    val round: Int,
    /** Interval: broj potpuno zavrsenih intervala. */
    val completedRounds: Int,
    val paused: Boolean,
    /** Odlozen start (priprema): ms do pocetka, inace 0. */
    val startsInMs: Long,
)

/** Proteklo vreme (ms) bez pauza, nikad negativno. */
fun elapsedOf(
    clock: TimerClock,
    nowElapsed: Long,
): Long {
    val at = clock.pausedAtElapsed ?: nowElapsed
    return maxOf(0L, at - clock.startElapsed - clock.pausedMs)
}

/** Stanje tajmera u trenutku `nowElapsed`. */
fun clockState(
    clock: TimerClock,
    nowElapsed: Long,
): ClockState {
    val elapsedMs = elapsedOf(clock, nowElapsed)
    val paused = clock.paused
    val startsInMs = if (paused) 0L else maxOf(0L, clock.startElapsed + clock.pausedMs - nowElapsed)
    return when (val mode = clock.mode) {
        is ClockMode.Countdown -> {
            val left = mode.durationMs - elapsedMs
            ClockState(
                elapsedMs = elapsedMs,
                remainingMs = maxOf(0L, left),
                overtimeMs = maxOf(0L, -left),
                expired = left <= 0,
                round = 0,
                completedRounds = 0,
                paused = paused,
                startsInMs = startsInMs,
            )
        }

        ClockMode.Stopwatch ->
            ClockState(
                elapsedMs = elapsedMs,
                remainingMs = null,
                overtimeMs = 0,
                expired = false,
                round = 0,
                completedRounds = 0,
                paused = paused,
                startsInMs = startsInMs,
            )

        is ClockMode.Interval -> {
            val raw = elapsedMs / mode.intervalMs
            val total = mode.rounds
            val expired = total != null && raw >= total
            val round = if (total != null && expired) total else raw.toInt()
            ClockState(
                elapsedMs = elapsedMs,
                remainingMs = if (expired) 0L else mode.intervalMs - elapsedMs % mode.intervalMs,
                overtimeMs = 0,
                expired = expired,
                round = round,
                completedRounds = round,
                paused = paused,
                startsInMs = startsInMs,
            )
        }
    }
}

/** Pauza (ne radi nista ako je vec pauziran). */
fun pauseClock(
    clock: TimerClock,
    now: Moment,
): TimerClock = if (clock.paused) clock else clock.copy(pausedAtElapsed = now.elapsedMs, pausedAtWall = now.wallMs)

/** Nastavak: trajanje pauze se dodaje u `pausedMs`. */
fun resumeClock(
    clock: TimerClock,
    now: Moment,
): TimerClock {
    val pausedAt = clock.pausedAtElapsed ?: return clock
    return clock.copy(
        pausedAtElapsed = null,
        pausedAtWall = null,
        pausedMs = clock.pausedMs + (now.elapsedMs - pausedAt),
    )
}

/** Produzava odbrojavanje ("+15 s"); drugi rezimi se ne menjaju. */
fun extendClock(
    clock: TimerClock,
    ms: Long,
): TimerClock {
    val mode = clock.mode as? ClockMode.Countdown ?: return clock
    return clock.copy(mode = ClockMode.Countdown(maxOf(0L, mode.durationMs + ms)))
}

/** "Preskoci": odbrojavanje se zavrsava u trenutku `now` (i pauzirano), ostali rezimi se ne menjaju. */
fun skipClock(
    clock: TimerClock,
    now: Moment,
): TimerClock {
    val mode = clock.mode as? ClockMode.Countdown ?: return clock
    val elapsed = elapsedOf(clock, now.elapsedMs)
    return clock.copy(mode = ClockMode.Countdown(minOf(mode.durationMs, elapsed)))
}

/** Kraj odbrojavanja u monotonom satu: `startElapsed + durationMs + pausedMs` (alarm, notifikacija). */
fun countdownEndElapsed(clock: TimerClock): Long? {
    val mode = clock.mode as? ClockMode.Countdown ?: return null
    return clock.startElapsed + mode.durationMs + clock.pausedMs
}

// ---------------------------------------------------------------------------
// Oporavak posle reboot-a (TECH 8.2)
// ---------------------------------------------------------------------------

/** Dozvoljeno odstupanje izmedju zidnog i monotonog sata pre nego sto se smatra da je bio reboot. */
const val REBOOT_TOLERANCE_MS: Long = 10_000

/**
 * Da li se `elapsedRealtime` resetovao od starta sata. Posle reboot-a monotoni sat je pao (ili je
 * zaostao za zidnim vise od tolerancije); ako je korisnik samo pomerio zidni sat unapred, ovo moze
 * dati laznu uzbunu, sto je prihvatljivo (greska je ogranicena na pomeraj zidnog sata).
 */
fun elapsedWasReset(
    clock: TimerClock,
    now: Moment,
): Boolean {
    val elapsedDelta = now.elapsedMs - clock.startElapsed
    val wallDelta = now.wallMs - clock.startWall
    return elapsedDelta < 0 || wallDelta - elapsedDelta > REBOOT_TOLERANCE_MS
}

/**
 * Sat spreman za racunanje u trenutnom monotonom satu. Ako se `elapsedRealtime` resetovao, vreme
 * se vraca iz zidnog sata (`startWall`, `pausedAtWall`) i sat se pomera na novu osu; inace ostaje
 * kakav jeste (vazi i posle ubijenog procesa bez reboot-a).
 */
fun restoreClock(
    clock: TimerClock,
    now: Moment,
): TimerClock {
    if (!elapsedWasReset(clock, now)) return clock
    val wallDelta = maxOf(0L, now.wallMs - clock.startWall)
    val newStart = now.elapsedMs - wallDelta
    val pausedAtElapsed =
        if (clock.paused) newStart + maxOf(0L, (clock.pausedAtWall ?: now.wallMs) - clock.startWall) else null
    return clock.copy(startElapsed = newStart, pausedAtElapsed = pausedAtElapsed)
}

// ---------------------------------------------------------------------------
// Signali (zvuk / vibracija)
// ---------------------------------------------------------------------------

enum class CueTone { TICK, START, END }

/** Signal; `atElapsed` je trenutak u monotonom satu, `key` je stabilan (isti signal se ne zakazuje dvaput). */
data class Cue(
    val key: String,
    val atElapsed: Long,
    val tone: CueTone,
)

/** Trenutak u monotonom satu za `elapsed` proteklog vremena (vazi dok tajmer nije pauziran). */
private fun TimerClock.atElapsedTime(elapsed: Long): Long = startElapsed + pausedMs + elapsed

/** Upozorenje 3-2-1 pre trenutka `edgeElapsed`. */
private fun countdownTicks(
    clock: TimerClock,
    prefix: String,
    edgeElapsed: Long,
    minElapsed: Long,
): List<Cue> =
    listOf(3, 2, 1).mapNotNull { s ->
        val e = edgeElapsed - s * 1000L
        if (e >= minElapsed) Cue("$prefix-t$s", clock.atElapsedTime(e), CueTone.TICK) else null
    }

/**
 * Signali od `nowElapsed` do `nowElapsed + horizonMs` (F6.2: zvuk na pocetku intervala i 3-2-1; pauza:
 * 3-2-1 i kraj). Pauziran tajmer i stoperica nemaju signale. Deterministicno za dati `nowElapsed`.
 */
fun upcomingCues(
    clock: TimerClock,
    nowElapsed: Long,
    horizonMs: Long,
): List<Cue> {
    if (clock.paused) return emptyList()
    val elapsed = elapsedOf(clock, nowElapsed)
    val inWindow = { cue: Cue -> cue.atElapsed in nowElapsed..(nowElapsed + horizonMs) }
    return when (val mode = clock.mode) {
        ClockMode.Stopwatch -> emptyList()

        is ClockMode.Countdown ->
            if (elapsed >= mode.durationMs) {
                emptyList()
            } else {
                (
                    countdownTicks(clock, "end", mode.durationMs, 0) +
                        Cue("end", clock.atElapsedTime(mode.durationMs), CueTone.END)
                ).filter(inWindow)
            }

        is ClockMode.Interval -> intervalCues(clock, mode, elapsed, horizonMs).filter(inWindow)
    }
}

private fun intervalCues(
    clock: TimerClock,
    mode: ClockMode.Interval,
    elapsed: Long,
    horizonMs: Long,
): List<Cue> {
    val out = mutableListOf<Cue>()
    val first = maxOf(0L, elapsed / mode.intervalMs)
    val last = (elapsed + horizonMs) / mode.intervalMs + 1
    val rounds = mode.rounds
    var k = first
    while (k <= last && (rounds == null || k <= rounds)) {
        val edge = k * mode.intervalMs
        val final = rounds != null && k == rounds.toLong()
        // Prvi interval: 3-2-1 samo ako je start odlozen (priprema pre EMOM-a / beep testa).
        out += countdownTicks(clock, "r$k", edge, if (k == 0L) Long.MIN_VALUE else (k - 1) * mode.intervalMs)
        out += Cue("r$k", clock.atElapsedTime(edge), if (final) CueTone.END else CueTone.START)
        k++
    }
    return out
}

/** "1:05" (minuti:sekunde); odbrojavanje zaokruzuje nagore, da "0:00" znaci kraj. */
fun formatClock(
    ms: Long,
    roundUp: Boolean = false,
): String {
    val total = if (roundUp) Math.floorDiv(ms + 999, 1000L) else Math.floorDiv(ms, 1000L)
    val s = maxOf(0L, total)
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}
