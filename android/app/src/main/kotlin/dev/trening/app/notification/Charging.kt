package dev.trening.app.notification

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/** Da li je uređaj na punjaču (za `VACUUM`, DB 7.1); sticky intent ne traži dozvolu ni prijemnik. */
object Charging {
    fun isCharging(context: Context): Boolean {
        val status =
            context
                .registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        return status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    }
}
