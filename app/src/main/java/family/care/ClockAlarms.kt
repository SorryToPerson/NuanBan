package family.care

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

internal const val CHIME = "chime"
internal const val TAP_TIME = "tap_time"
internal const val REPEAT_CHIME = "repeat_chime"
internal const val HOURS = "hours"
internal const val NEXT = "next_chime"
internal const val TRIAL = "trial_chime"
internal const val LAST_RESULT = "last_chime_result"
internal const val WAKE_AT = "care_next_event"
private const val TRIAL_MS = 15_000L

internal val Context.hours get() = options.getInt(HOURS, ClockPlan.daytime)
internal val Context.chimeEnabled get() = options.getBoolean(CHIME, false)
internal val Context.canSchedule get() = Build.VERSION.SDK_INT < 31 ||
    getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

internal fun Context.recordResult(trial: Boolean, message: String) {
    val time = ZonedDateTime.now().format(DateTimeFormatter.ofPattern("M月d日 HH:mm"))
    val kind = if (trial) "测试" else "整点"
    options.edit().putString(LAST_RESULT, "$time  $kind · $message").apply()
}

/** Separate identities keep a lock-screen test from moving the real chime. */
internal class ClockAlarms(private val context: Context) {
    private val manager = context.getSystemService(AlarmManager::class.java)
    private val prefs = context.options

    private fun alarm(key: String): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, ClockReceiver::class.java).setAction(if (key == WAKE_AT) NEXT else key),
        PendingIntent.FLAG_IMMUTABLE
    )

    fun cancel(key: String) {
        if (!prefs.contains(key)) return
        manager.cancel(alarm(key))
        prefs.edit().remove(key).apply()
    }

    private fun schedule(key: String, at: Long): Boolean {
        return try {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(key))
            prefs.edit().putLong(key, at).apply()
            true
        } catch (_: RuntimeException) {
            // Permission can change between the check and the call.
            cancel(key)
            false
        }
    }

    fun test(): Boolean = context.chimeEnabled && context.canSchedule &&
        schedule(TRIAL, System.currentTimeMillis() + TRIAL_MS)

    // One wake-up for the entire minute. Several reminders may coincide with the chime.
    fun sync(reset: Boolean = false) {
        val now = ZonedDateTime.now()
        val allowed = context.canSchedule
        val chime = context.chimeEnabled && allowed
        val trial = prefs.getLong(TRIAL, 0)
        if (!chime || reset) cancel(TRIAL)
        else if (trial > 0L && trial + 60_000L < System.currentTimeMillis()) {
            cancel(TRIAL)
            context.recordResult(true, "未收到闹钟，请检查后台限制")
        }

        val regular = if (chime) ClockPlan.next(now, context.hours) else null
        val nextRule = if (allowed) context.activeReminders().minOfOrNull {
            CarePlan.next(now, it.minute)
        } else null
        val first = listOfNotNull(regular, nextRule).minOrNull()
        val pending = prefs.getLong(WAKE_AT, 0L)
        // Do not replace a broadcast that is already due while returning to the launcher.
        if (!reset && first != null && pending > 0L &&
            now.toInstant().toEpochMilli() - pending in 0L..59_999L) return
        if (first == null) {
            cancel(WAKE_AT)
            if (prefs.contains(NEXT)) cancel(NEXT) // Also clean up an old 0.3.0 alarm.
        } else {
            val set = schedule(WAKE_AT, first.toInstant().toEpochMilli())
            val edit = prefs.edit()
            if (regular != null && set) edit.putLong(NEXT, regular.toInstant().toEpochMilli())
            else edit.remove(NEXT)
            edit.apply()
        }
    }

    fun receive(action: String) {
        val now = ZonedDateTime.now()
        val test = action == TRIAL
        val key = if (test) TRIAL else WAKE_AT
        val at = prefs.getLong(key, 0)
        val delay = now.toInstant().toEpochMilli() - at
        if (at == 0L || delay < 0) return
        val wasChime = at == prefs.getLong(NEXT, 0L)
        prefs.edit().remove(key).apply()
        if (!test) sync()
        if (!context.canSchedule) return
        if (test) {
            if (context.chimeEnabled) context.speak(Speech.TRIAL, at)
            return
        }
        val localMinute = CarePlan.minute(java.time.Instant.ofEpochMilli(at).atZone(now.zone))
        for (row in context.activeReminders().filter { it.minute == localMinute }) {
            if (delay >= 60_000L) context.logCare(row.feature, "系统延迟，已跳过")
            else context.speak(if (row.recorded) Speech.RECORDING else Speech.DAILY, at, row.id)
        }
        if (wasChime && context.chimeEnabled) {
            if (ClockPlan.due(now, at, context.hours)) context.speak(Speech.HOURLY, at)
            else context.recordResult(false, "系统延迟，已跳过")
        }
    }
}

class ClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val alarms = ClockAlarms(context)
        when (val action = intent.action) {
            NEXT, TRIAL -> alarms.receive(action)
            else -> alarms.sync(reset = true)
        }
    }
}
