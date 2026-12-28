package family.care

import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

internal enum class Tone(val label: String, val file: String) {
    MEAL("吃饭", "meal"), WATER("喝水", "water"), MEDICINE("用药提醒", "medicine"),
    NAP("午休", "nap"), SLEEP("睡觉", "sleep"), WAKE("起床", "wake"),
    BATTERY("低电量", "battery"), REST("休息", "break");

    companion object {
        val daily = listOf(MEAL, WATER, MEDICINE, NAP, SLEEP, WAKE)
    }
}

internal fun Int.clockText(): String =
    LocalTime.ofSecondOfDay(this * 60L).format(DateTimeFormatter.ofPattern("HH:mm"))

internal data class Reminder(
    val id: String, val minute: Int, val name: String, val tone: Tone?, val enabled: Boolean
) {
    val recorded get() = tone == null
}

internal object CarePlan {
    fun minute(t: ZonedDateTime) = t.hour * 60 + t.minute

    fun next(now: ZonedDateTime, minute: Int): ZonedDateTime {
        val time = LocalTime.ofSecondOfDay(minute * 60L)
        var day = now.toLocalDate()
        while (true) {
            val candidate = day.atTime(time).atZone(now.zone)
            // Skip a nonexistent local time on a daylight-saving change.
            if (candidate.isAfter(now) && candidate.toLocalTime() == time) return candidate
            day = day.plusDays(1)
        }
    }

    fun isDay(now: Int, day: Int, night: Int) =
        if (day < night) now in day until night else now >= day || now < night

    // Do not allow pause, USSD, extension or service codes on direct-dial shortcuts.
    fun phone(text: String): String? {
        val number = text.replace(Regex("[ ()\\-]"), "")
        return number.takeIf { it.matches(Regex("\\+?[0-9]{7,15}")) }
    }

    fun lowBattery(percent: Int, threshold: Int, plugged: Boolean, announced: Boolean) =
        !plugged && !announced && percent in 0..threshold
}

/** Only time in a visible, protected video window counts. */
internal class ViewingTimer {
    private var started: Long? = null
    private var lastSeen = 0L

    fun reset() { started = null }

    fun update(now: Long, visible: Boolean, intervalMs: Long): Boolean {
        if (intervalMs <= 0L || now - lastSeen > 5_000L) reset()
        if (intervalMs <= 0L || !visible) return false
        lastSeen = now
        val from = started ?: now.also { started = it }
        if (now - from < intervalMs) return false
        started = now
        return true
    }
}
