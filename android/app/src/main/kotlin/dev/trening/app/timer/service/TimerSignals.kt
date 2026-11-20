package dev.trening.app.timer.service

import dev.trening.app.timer.logic.CueTone

/** T055 povezuje SoundPool i podešavanje zvuka. */
fun interface TimerSound {
    fun play(tone: CueTone)
}

/** T055 povezuje VibratorManager i podešavanje vibracije. */
fun interface TimerVibration {
    fun vibrate(tone: CueTone)
}
