package dev.trening.app.timer.sound

import android.media.ToneGenerator
import androidx.annotation.RawRes
import dev.trening.app.R
import dev.trening.app.timer.logic.CueTone

// Zvuk i vibracija signala tajmera (TECH 8.4): tri kratka zvuka i tri talasa vibracije.
// Mapiranje je čista logika (bez Android klasa osim konstanti), da se proveri bez uređaja.

/** Zvuk iz `res/raw` (generisan, vidi `app/tools/generate-beeps.sh`) i rezervni ton za `ToneGenerator`. */
enum class Beep(
    @RawRes val resId: Int,
    val fallbackTone: Int,
    val fallbackMs: Int,
) {
    /** 3-2-1 upozorenje. */
    SHORT(R.raw.beep_short, ToneGenerator.TONE_PROP_BEEP, 150),

    /** Početak intervala (EMOM krug, nivo beep testa). */
    LONG(R.raw.beep_long, ToneGenerator.TONE_CDMA_ONE_MIN_BEEP, 500),

    /** Kraj pauze, EMOM-a ili testa. */
    TRIPLE(R.raw.beep_triple, ToneGenerator.TONE_PROP_BEEP2, 500),
}

fun beepFor(tone: CueTone): Beep =
    when (tone) {
        CueTone.TICK -> Beep.SHORT
        CueTone.START -> Beep.LONG
        CueTone.END -> Beep.TRIPLE
    }

/** Talas vibracije: naizmenično pauza i rad u ms (počinje pauzom), uz jačinu za svaki segment. */
class VibrationPattern(
    val timingsMs: LongArray,
    val amplitudes: IntArray,
)

private const val FULL = 255

fun vibrationFor(tone: CueTone): VibrationPattern =
    when (tone) {
        CueTone.TICK -> VibrationPattern(longArrayOf(0, 80), intArrayOf(0, 200))
        CueTone.START -> VibrationPattern(longArrayOf(0, 300), intArrayOf(0, FULL))
        CueTone.END -> VibrationPattern(longArrayOf(0, 150, 100, 150, 100, 150), intArrayOf(0, FULL, 0, FULL, 0, FULL))
    }
