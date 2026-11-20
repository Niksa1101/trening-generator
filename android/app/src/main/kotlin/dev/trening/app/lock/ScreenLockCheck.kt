package dev.trening.app.lock

import android.app.KeyguardManager
import android.content.Context
import android.os.SystemClock

/** Da li telefon ima PIN, šablon ili lozinku (F1.4, TECH 6.2); bez njega se ključ ne pravi. */
fun interface ScreenLockCheck {
    fun isDeviceSecure(): Boolean
}

class KeyguardScreenLockCheck(
    context: Context,
) : ScreenLockCheck {
    private val keyguard: KeyguardManager? = context.applicationContext.getSystemService(KeyguardManager::class.java)

    override fun isDeviceSecure(): Boolean = keyguard?.isDeviceSecure == true
}

/** Monotoni sat za auto-lock (TECH 6.2): `elapsedRealtime` računa i vreme sa ugašenim ekranom. */
fun interface ElapsedTime {
    fun nowMs(): Long

    companion object {
        val System: ElapsedTime = ElapsedTime { SystemClock.elapsedRealtime() }
    }
}
