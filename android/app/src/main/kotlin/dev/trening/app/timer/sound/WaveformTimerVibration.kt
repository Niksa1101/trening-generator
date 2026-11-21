package dev.trening.app.timer.sound

import android.content.Context
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import dev.trening.app.timer.logic.CueTone
import dev.trening.app.timer.service.TimerVibration

/** Izlaz vibracije; odvojen da bi se poštovanje podešavanja proverilo bez uređaja. */
internal fun interface VibrationOutput {
    fun vibrate(pattern: VibrationPattern)
}

/** `VibratorManager.defaultVibrator` sa `VibrationAttributes` `USAGE_ALARM`, pa radi i na zaključanom ekranu. */
internal class VibratorOutput(
    context: Context,
) : VibrationOutput {
    private val vibrator = context.applicationContext.getSystemService(VibratorManager::class.java)?.defaultVibrator

    override fun vibrate(pattern: VibrationPattern) {
        val device = vibrator?.takeIf { it.hasVibrator() } ?: return
        val effect = VibrationEffect.createWaveform(pattern.timingsMs, pattern.amplitudes, NO_REPEAT)
        device.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
    }

    private companion object {
        const val NO_REPEAT = -1
    }
}

/** `TimerVibration` za servis; poštuje podešavanje vibracije (odvojeno od zvuka). */
class WaveformTimerVibration internal constructor(
    private val settings: SignalSettings,
    private val output: VibrationOutput,
) : TimerVibration {
    override fun vibrate(tone: CueTone) {
        if (!settings.vibrationEnabled) return
        output.vibrate(vibrationFor(tone))
    }

    companion object {
        fun create(
            context: Context,
            settings: SignalSettings,
        ): WaveformTimerVibration = WaveformTimerVibration(settings, VibratorOutput(context))
    }
}
