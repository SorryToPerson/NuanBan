package family.care

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock

/** Lives only in the existing application process, no battery polling or keepalive. */
internal object CareMonitor {
    private var registered = false
    private val watching = ViewingTimer()
    @Volatile var recording = false

    private val battery = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_BATTERY_CHANGED || !context.enabled(Feature.POWER)) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (level < 0 || scale <= 0) return
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            val prefs = context.options
            val threshold = prefs.getInt(THRESHOLD, 20)
            val warned = prefs.getBoolean(WARNED, false)
            val percent = level * 100 / scale
            if (warned && (plugged || percent > threshold + 2)) {
                prefs.edit().remove(WARNED).apply()
            } else if (CarePlan.lowBattery(percent, threshold, plugged, warned)) {
                prefs.edit().putBoolean(WARNED, true).apply()
                context.speak(Speech.POWER)
            }
        }
    }

    fun sync(context: Context, refresh: Boolean = false) {
        val app = context.applicationContext
        val enabled = app.enabled(Feature.POWER)
        if (registered && (refresh || !enabled)) {
            app.unregisterReceiver(battery)
            registered = false
        }
        if (enabled && !registered) {
            app.registerReceiver(battery, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            registered = true
        }
    }

    fun video(context: Context, visible: Boolean) {
        val minutes = if (context.enabled(Feature.REST)) context.options.getInt(REST_MIN, 30) else 0
        if (watching.update(SystemClock.elapsedRealtime(), visible, minutes * 60_000L)) {
            context.speak(Speech.REST)
        }
    }

    fun resetVideo() = watching.reset()
}
