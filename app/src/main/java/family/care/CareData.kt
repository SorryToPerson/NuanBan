package family.care

import android.content.Context
import android.content.pm.PackageManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

internal enum class Feature(val title: String, val icon: Int, val intro: String) {
    CALL("亲人通话", R.drawable.phone, "首页最多显示三位亲人。只显示已开启且填写了对应联系信息的方式。"),
    DAILY("定时语音提醒", R.drawable.bell, "选好时间，每天播放一次普通话提醒。可分别设置吃饭、喝水、午休等时间。"),
    VOICE("家人录音提醒", R.drawable.mic, "用家人的声音定时提醒，每天播放一次。录音仅保存在这台手机上。"),
    POWER("低电量提醒", R.drawable.battery, "电量降到设定值时，提醒长辈充电。同一轮低电量只提醒一次，接上电源后重新计数。"),
    REST("久看视频提醒", R.drawable.eye, "连续观看已添加的视频应用时，定时提醒长辈休息。不暂停视频，也不会强制退出。"),
    VOLUME("分时音量", R.drawable.sound, "只调节暖伴的报时和提醒音量。100% 对应手机当前媒体音量，不会调大系统音量。");

    val key get() = "care_$name"
    val scheduled get() = this == DAILY || this == VOICE
}

internal const val THRESHOLD = "low_threshold"
internal const val WARNED = "warned_low"
internal const val REST_MIN = "rest_minutes"
internal const val DAY_AT = "day_at"
internal const val NIGHT_AT = "night_at"
internal const val DAY_LEVEL = "day_level"
internal const val NIGHT_LEVEL = "night_level"
internal const val DIRECT = "call_direct"
private const val REMINDERS = "reminders"
internal fun Context.enabled(feature: Feature) = options.getBoolean(feature.key, false)
internal fun Context.hasPermission(permission: String) =
    checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

internal val Context.dayAt get() = options.getInt(DAY_AT, 7 * 60)
internal val Context.nightAt get() = options.getInt(NIGHT_AT, 21 * 60)
internal fun Context.level(day: Boolean) =
    if (day) options.getInt(DAY_LEVEL, 100) else options.getInt(NIGHT_LEVEL, 40)

internal fun Context.volume(now: ZonedDateTime): Int =
    if (enabled(Feature.VOLUME)) level(CarePlan.isDay(CarePlan.minute(now), dayAt, nightAt)) else 100

internal val Reminder.feature get() = if (recorded) Feature.VOICE else Feature.DAILY
internal fun Context.voiceFile(id: String) = File(noBackupFilesDir, "recording-$id.m4a")
internal fun Context.photoFile(slot: Int) = File(noBackupFilesDir, "person-$slot.jpg")

internal fun Context.reminders(): List<Reminder> {
    val list = JSONArray(options.getString(REMINDERS, "[]"))
    return List(list.length()) { index ->
        val r = list.getJSONObject(index)
        val tone = r.optString("tone").takeIf { it.isNotEmpty() }?.let(Tone::valueOf)
        Reminder(r.getString("id"), r.getInt("minute"), r.getString("name"), tone, r.getBoolean("enabled"))
    }.sortedBy { it.minute }
}

internal fun Context.activeReminders() = reminders().filter { it.enabled && enabled(it.feature) }

internal fun Context.updateReminder(item: Reminder, remove: Boolean = false) {
    val rows = reminders().filter { it.id != item.id }.toMutableList()
    if (!remove) rows.add(item)
    val array = JSONArray()
    for (row in rows) {
        array.put(JSONObject().put("id", row.id).put("minute", row.minute)
            .put("name", row.name).put("tone", row.tone?.name ?: "").put("enabled", row.enabled))
    }
    options.edit().putString(REMINDERS, array.toString()).apply()
    if (remove && item.recorded) voiceFile(item.id).delete()
    ClockAlarms(this).sync()
}

internal fun Context.logCare(feature: Feature, message: String) {
    val time = ZonedDateTime.now().format(DateTimeFormatter.ofPattern("M月d日 HH:mm"))
    options.edit().putString("last_${feature.name}", "$time  ·  $message").apply()
}

internal fun Context.people() = (0..2).mapNotNull { slot ->
    val number = CarePlan.phone(options.getString("number_$slot", "").orEmpty()).orEmpty()
    val remark = options.getString("wechat_$slot", "").orEmpty()
    if (number.isEmpty() && remark.isEmpty()) return@mapNotNull null
    Person(slot, options.getString("name_$slot", "家人").orEmpty(), number, remark,
        options.getString("wechat_id_$slot", "").orEmpty())
}
