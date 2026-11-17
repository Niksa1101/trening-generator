package dev.trening.app.timer.logic

import dev.trening.engine.model.TestCode

// Beep test (PRD F6.3, Sistem 2.3): interval je fiksan po vezbi, nivo n trazi n ponavljanja,
// a test traje dok korisnik ne pritisne "Nisam stigao". Sat je `ClockMode.Interval` bez kraja.

object BeepTest {
    /** Intervali beep testa u sekundama: zgib 60, sklek 30, propadanje 45. */
    private val INTERVAL_SEC =
        mapOf(TestCode.BEEP_Z to 60, TestCode.BEEP_S to 30, TestCode.BEEP_P to 45)

    /** Sekunde po nivou za beep test `code`, ili `null` ako to nije beep test. */
    fun intervalSec(code: TestCode): Int? = INTERVAL_SEC[code]

    fun isBeepCode(code: TestCode): Boolean = code in INTERVAL_SEC

    /** Sat beep testa; `delayMs` je priprema pre prvog nivoa (3-2-1 pre starta). */
    fun clock(
        code: TestCode,
        now: Moment,
        delayMs: Long = 0,
    ): TimerClock? = intervalSec(code)?.let { TimerClock.interval(now, it * 1000L, rounds = null, delayMs = delayMs) }

    /** Nivo koji je u toku za `completedRounds` zavrsenih intervala: nivo n trazi n ponavljanja. */
    fun level(completedRounds: Int): Int = maxOf(0, completedRounds) + 1

    /** "Nisam stigao": rezultat je poslednji zavrseni nivo (nivo u toku nije zavrsen). */
    fun result(completedRounds: Int): Int = maxOf(0, completedRounds)

    /** Rezultat testa ako se prekine u trenutku `nowElapsed` ("Nisam stigao"). */
    fun resultAt(
        clock: TimerClock,
        nowElapsed: Long,
    ): Int = result(clockState(clock, nowElapsed).completedRounds)
}
