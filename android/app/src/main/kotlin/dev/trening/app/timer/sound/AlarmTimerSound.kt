package dev.trening.app.timer.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.SoundPool
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import dev.trening.app.timer.logic.CueTone
import dev.trening.app.timer.service.TimerSound

// Zvuk signala tajmera (TECH 8.4, T055): SoundPool sa predučitanim OGG zvukovima, audio fokus koji samo utišava
// muziku i `ToneGenerator` kao rezerva ako SoundPool ne učita zvuk.

/** Reprodukcija jednog zvuka; vraća `false` ako zvuk nije mogao da krene (tada se koristi rezerva). */
internal interface BeepPlayer {
    fun play(beep: Beep): Boolean

    fun release()
}

internal fun audioAttributes(alarmUsage: Boolean): AudioAttributes =
    AudioAttributes
        .Builder()
        .setUsage(if (alarmUsage) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

/** SoundPool sa sva tri zvuka učitana odmah; zvuk koji još nije spreman ili nije učitan vraća `false`. */
internal class SoundPoolBeepPlayer(
    context: Context,
    alarmUsage: Boolean,
) : BeepPlayer {
    private val ready = HashSet<Int>()
    private val ids = HashMap<Beep, Int>()
    private val pool: SoundPool? =
        try {
            SoundPool
                .Builder()
                .setMaxStreams(MAX_STREAMS)
                .setAudioAttributes(audioAttributes(alarmUsage))
                .build()
                .also { created ->
                    created.setOnLoadCompleteListener { _, sampleId, status ->
                        if (status == 0) synchronized(ready) { ready += sampleId }
                    }
                    Beep.entries.forEach { ids[it] = created.load(context, it.resId, 1) }
                }
        } catch (_: RuntimeException) {
            null
        }

    override fun play(beep: Beep): Boolean {
        val id = ids[beep] ?: return false
        val loaded = synchronized(ready) { id in ready }
        return loaded && pool?.play(id, 1f, 1f, 1, 0, 1f) != 0
    }

    override fun release() {
        pool?.release()
    }

    private companion object {
        const val MAX_STREAMS = 2
    }
}

/** Rezerva: sistemski tonovi, vezani za stream (lošiji kvalitet, ali radi bez učitanih fajlova). */
internal class ToneBeepPlayer(
    alarmUsage: Boolean,
) : BeepPlayer {
    private val generator: ToneGenerator? =
        try {
            ToneGenerator(if (alarmUsage) AudioManager.STREAM_ALARM else AudioManager.STREAM_SYSTEM, VOLUME)
        } catch (_: RuntimeException) {
            null
        }

    override fun play(beep: Beep): Boolean = generator?.startTone(beep.fallbackTone, beep.fallbackMs) == true

    override fun release() {
        generator?.release()
    }

    private companion object {
        const val VOLUME = 100
    }
}

/** Prvo [primary], a ako ne uspe, [fallback] (pravi se tek kad zatreba). */
internal class FallbackBeepPlayer(
    private val primary: BeepPlayer,
    private val fallback: () -> BeepPlayer,
) : BeepPlayer {
    private val backup by lazy(fallback)
    private var backupCreated = false

    override fun play(beep: Beep): Boolean {
        if (primary.play(beep)) return true
        backupCreated = true
        return backup.play(beep)
    }

    override fun release() {
        primary.release()
        if (backupCreated) backup.release()
    }
}

/**
 * Audio fokus `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`: muzika se utiša, ne prekida. Fokus se traži pre zvuka i drži
 * još [holdMs] posle poslednjeg, pa 3-2-1 ne utišava i vraća muziku svake sekunde; zatim se oslobađa.
 */
internal class DuckingAudioFocus(
    private val audioManager: AudioManager,
    private val handler: Handler = Handler(Looper.getMainLooper()),
    private val holdMs: Long = HOLD_MS,
) {
    private var request: AudioFocusRequest? = null
    private var requestAlarm: Boolean? = null
    private val releaseTask = Runnable { release() }

    @Synchronized
    fun acquire(alarmUsage: Boolean) {
        handler.removeCallbacks(releaseTask)
        if (request == null || requestAlarm != alarmUsage) {
            request?.let { audioManager.abandonAudioFocusRequest(it) }
            val created =
                AudioFocusRequest
                    .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(audioAttributes(alarmUsage))
                    .setOnAudioFocusChangeListener { }
                    .build()
            audioManager.requestAudioFocus(created)
            request = created
            requestAlarm = alarmUsage
        }
        handler.postDelayed(releaseTask, holdMs)
    }

    @Synchronized
    fun release() {
        handler.removeCallbacks(releaseTask)
        request?.let { audioManager.abandonAudioFocusRequest(it) }
        request = null
        requestAlarm = null
    }

    companion object {
        const val HOLD_MS = 1_500L
    }
}

/**
 * `TimerSound` za servis. Poštuje podešavanje zvuka i izbor `USAGE_ALARM` / `USAGE_ASSISTANCE_SONIFICATION`
 * (SoundPool se pravi ponovo kad se izbor promeni, jer su atributi vezani za instancu).
 */
class AlarmTimerSound internal constructor(
    private val settings: SignalSettings,
    private val focus: DuckingAudioFocus,
    private val playerFactory: (alarmUsage: Boolean) -> BeepPlayer,
) : TimerSound {
    private var player: BeepPlayer? = null
    private var playerAlarm: Boolean? = null

    @Synchronized
    override fun play(tone: CueTone) {
        if (!settings.soundEnabled) return
        val alarmUsage = settings.soundUsageAlarm
        focus.acquire(alarmUsage)
        playerFor(alarmUsage).play(beepFor(tone))
    }

    /** Učitava zvukove unapred (zove se pri pravljenju), da prvi signal ne ide kroz rezervu. */
    @Synchronized
    fun preload() {
        playerFor(settings.soundUsageAlarm)
    }

    /** Oslobađa SoundPool i fokus (kraj procesa ili promena izbora). */
    @Synchronized
    fun release() {
        player?.release()
        player = null
        playerAlarm = null
        focus.release()
    }

    private fun playerFor(alarmUsage: Boolean): BeepPlayer {
        val current = player
        if (current != null && playerAlarm == alarmUsage) return current
        current?.release()
        return playerFactory(alarmUsage).also {
            player = it
            playerAlarm = alarmUsage
        }
    }

    companion object {
        fun create(
            context: Context,
            settings: SignalSettings,
        ): AlarmTimerSound {
            val app = context.applicationContext
            val audioManager = requireNotNull(app.getSystemService(AudioManager::class.java))
            return AlarmTimerSound(settings, DuckingAudioFocus(audioManager)) { alarmUsage ->
                FallbackBeepPlayer(SoundPoolBeepPlayer(app, alarmUsage)) { ToneBeepPlayer(alarmUsage) }
            }.also { it.preload() }
        }
    }
}
