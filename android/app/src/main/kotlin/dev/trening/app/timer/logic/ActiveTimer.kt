package dev.trening.app.timer.logic

import dev.trening.engine.model.TestCode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

// Aktivan tajmer (jedan u isto vreme) kao serijalizovano stanje (TECH 8.2, port timer-store.ts).
// Cuva se u DataStore-u; ovde je samo model, kodek i oporavak, bez Android klasa i bez sata.

/** "hold" = izdrzaj izmedju delova serije (TH/BH), ne pauza. */
@Serializable
enum class RestVariant {
    @SerialName("rest")
    REST,

    @SerialName("hold")
    HOLD,
}

/** Serija koja se cekira u intervalu EMOM-a. */
@Serializable
data class EmomSet(
    val planItemId: Long,
    val setIndex: Int,
)

/** Jedan interval EMOM-a: vezba ili par ("Zgib 8 + Sklek 12") i serije koje se u njemu cekiraju. */
@Serializable
data class EmomIntervalView(
    val label: String,
    val sets: List<EmomSet>,
)

@Serializable
enum class TimerOwner { PLAN_DAY, TEST_BATTERY }

@Serializable
sealed interface ActiveTimer {
    val id: String
    val dayId: Long
    val owner: TimerOwner

    /** Naziv bloka ("Ravne serije", "Talas"). */
    val title: String
    val clock: TimerClock

    fun withClock(clock: TimerClock): ActiveTimer
}

/** Pauza (odbrojavanje ili stoperica) ili izdrzaj TH/BH. */
@Serializable
@SerialName("rest")
data class RestTimerState(
    override val id: String,
    override val dayId: Long,
    override val title: String,
    override val clock: TimerClock,
    /** "Do Xs": X je najvise. */
    val upTo: Boolean = false,
    /** Gornja granica opsega ("120-150s"). */
    val maxSec: Int? = null,
    val variant: RestVariant = RestVariant.REST,
    /** Napomena ispod tajmera ("Zadrzaj: 4s gore", "Sledeci deo: 3"). */
    val note: String? = null,
    override val owner: TimerOwner = TimerOwner.PLAN_DAY,
) : ActiveTimer {
    override fun withClock(clock: TimerClock): RestTimerState = copy(clock = clock)
}

/** EMOM (`clock` je `ClockMode.Interval` sa `rounds = intervals.size`). */
@Serializable
@SerialName("emom")
data class EmomTimerState(
    override val id: String,
    override val dayId: Long,
    val blockId: Long,
    override val title: String,
    override val clock: TimerClock,
    /** Intervali od mesta gde je tajmer pokrenut. */
    val intervals: List<EmomIntervalView>,
    /** Broj prvog intervala u bloku (prikaz "krug 4/15"). */
    val offset: Int = 0,
    /** Ukupno intervala u bloku. */
    val total: Int,
    /** Broj vezbi u krugu kad se vezbe smenjuju (kruzni EMOM, rotacija); inace 1. */
    val perRound: Int = 1,
    /** Koliko intervala je vec cekirano. */
    val checked: Int = 0,
    override val owner: TimerOwner = TimerOwner.PLAN_DAY,
) : ActiveTimer {
    override fun withClock(clock: TimerClock): EmomTimerState = copy(clock = clock)
}

/** Beep test (T055): `clock` je `ClockMode.Interval` bez kraja (`BeepTest.clock`), nivo n traži n ponavljanja. */
@Serializable
@SerialName("beep")
data class BeepTimerState(
    override val id: String,
    override val dayId: Long,
    override val title: String,
    override val clock: TimerClock,
    /** `BEEP_Z`, `BEEP_S` ili `BEEP_P`. */
    val testCode: TestCode,
    override val owner: TimerOwner = TimerOwner.PLAN_DAY,
) : ActiveTimer {
    override fun withClock(clock: TimerClock): BeepTimerState = copy(clock = clock)
}

/** Istekla pauza ostaje vidljiva najvise ovoliko (posle oporavka se odbacuje). */
const val REST_STALE_MS: Long = 10 * 60_000L

/** Stoperica starija od ovoga se odbacuje. */
const val STOPWATCH_STALE_MS: Long = 60 * 60_000L

/** Pauziran tajmer stariji od ovoga se odbacuje. */
const val PAUSED_STALE_MS: Long = 60 * 60_000L

/** Da li je sacuvani tajmer zastareo (`nowElapsed` u istoj osi kao `timer.clock`). */
fun isStale(
    timer: ActiveTimer,
    nowElapsed: Long,
): Boolean {
    val clock = timer.clock
    clock.pausedAtElapsed?.let { return nowElapsed - it > PAUSED_STALE_MS }
    return when (val mode = clock.mode) {
        ClockMode.Stopwatch -> nowElapsed - clock.startElapsed > STOPWATCH_STALE_MS
        is ClockMode.Countdown -> nowElapsed - clock.startElapsed - clock.pausedMs - mode.durationMs > REST_STALE_MS
        is ClockMode.Interval -> {
            val end = clock.startElapsed + clock.pausedMs + mode.intervalMs * (mode.rounds ?: 0)
            mode.rounds != null && nowElapsed - end > REST_STALE_MS
        }
    }
}

/** Kodek stanja aktivnog tajmera (JSON u DataStore-u). */
object ActiveTimerCodec {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    fun encode(timer: ActiveTimer): String = json.encodeToString(ActiveTimer.serializer(), timer)

    /** `null` ako je zapis oštećen ili nepoznat (ne baca). */
    fun decode(text: String): ActiveTimer? =
        try {
            json.decodeFromString(ActiveTimer.serializer(), text)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    /**
     * Oporavak posle ubijenog procesa ili reboot-a: dekodira, vraca vreme iz zidnog sata ako se
     * `elapsedRealtime` resetovao (`restoreClock`) i odbacuje zastarele tajmere.
     */
    fun restore(
        text: String,
        now: Moment,
    ): ActiveTimer? {
        val saved = decode(text) ?: return null
        val timer = saved.withClock(restoreClock(saved.clock, now))
        return if (isStale(timer, now.elapsedMs)) null else timer
    }
}
