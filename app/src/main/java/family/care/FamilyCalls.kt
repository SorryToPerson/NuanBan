package family.care

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.*

internal const val DEFAULT_CALL = "avatar_call_mode"
internal val Context.directCall get() = options.getBoolean(DIRECT, false) &&
    hasPermission(Manifest.permission.CALL_PHONE)
internal val Context.callModes get() = CallMode.entries.filter { options.getBoolean(it.key, false) }
internal val Context.preferredMode get() = options.getString(DEFAULT_CALL, null)

internal val CallMode.icon get() = when (this) {
    CallMode.PHONE -> R.drawable.phone
    CallMode.VOICE -> R.drawable.wx_voice
    CallMode.VIDEO -> R.drawable.wx_video
}

private val CallMode.color get() = when (this) {
    CallMode.PHONE -> 0xff2959b9.toInt()
    CallMode.VOICE -> 0xff08794e.toInt()
    CallMode.VIDEO -> 0xff7143ad.toInt()
}

internal fun Activity.openAssistSettings() {
    runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        .onFailure { tip("请在系统设置中搜索「无障碍」") }
}

internal fun Activity.wechatCall(person: Person, mode: CallMode, checkOnly: Boolean = false) {
    if (mode == CallMode.PHONE || mode !in person.routes(callModes)) return
    val launch = launcherIntent(getString(R.string.call_target))
    if (launch == null) {
        messageBox("找不到微信", "请家人检查这台手机是否已安装微信。")
        return
    }
    if (!WeChatAssist.connected) {
        messageBox("请家人开启通话助手", "在家人设置的「亲人通话」中，按提示开启「" +
            getString(R.string.call_service) + "」。")
        return
    }
    if (!WeChatAssist.prepare(person, mode, checkOnly, taskId)) return
    runCatching { startActivity(launch) }.onFailure {
        WeChatAssist.cancel()
        tip("暂时无法打开微信")
    }
}

private fun HomeActivity.contact(person: Person, mode: CallMode) {
    if (!enabledRoute(person, mode)) return
    if (mode != CallMode.PHONE) {
        wechatCall(person, mode)
        return
    }
    val number = Uri.fromParts("tel", person.number, null)
    fun launchPhone(action: String) = runCatching { startActivity(Intent(action, number)) }.isSuccess
    if ((directCall && launchPhone(Intent.ACTION_CALL)) || launchPhone(Intent.ACTION_DIAL))
        CallReturn.begin(CallMode.PHONE)
    else messageBox("暂时无法拨打电话", "请家人检查电话应用和 SIM 卡。")
}

private fun Context.enabledRoute(person: Person, mode: CallMode) =
    mode in person.routes(callModes) && people().contains(person)

private fun Context.modeIcon(mode: CallMode, size: Int) = icon(mode.icon, Color.WHITE).apply {
    background = shape(mode.color, size / 2, Color.WHITE)
    pad(size / 5, size / 5)
}

private fun Context.callText(value: String, max: Int) = label(value, max, ink, true).apply {
    gravity = Gravity.CENTER
    maxLines = 1
    minHeight = dp(max + 6)
    setAutoSizeTextTypeUniformWithConfiguration(12, max, 1, TypedValue.COMPLEX_UNIT_DIP)
}

private fun Context.face(person: Person, mode: CallMode, size: Int) = FrameLayout(this).apply {
    addView(avatar(person, size), FrameLayout.LayoutParams(dp(size), dp(size), Gravity.CENTER))
    val badge = if (size >= 62) 32 else 25
    addView(modeIcon(mode, badge), FrameLayout.LayoutParams(dp(badge), dp(badge),
        Gravity.END or Gravity.BOTTOM))
}

internal fun HomeActivity.renderRelatives(host: LinearLayout) {
    host.removeAllViews()
    val modes = callModes
    val family = people().filter { it.routes(modes).isNotEmpty() }
    host.visibility = if (family.isEmpty()) View.GONE else View.VISIBLE
    if (family.isEmpty()) return
    val labels = showLabels
    val compact = resources.configuration.screenHeightDp < 740 || family.size == 3
    val simple = family.all { it.routes(modes).size == 1 }
    val strip = line()
    if (simple) host.row(strip)
    var last = -2_000L
    fun View.link(person: Person, mode: CallMode) {
        contentDescription = "${person.name}，${mode.label}"
        isFocusable = true
        setOnClickListener {
            val now = SystemClock.elapsedRealtime()
            if (now - last >= 1800L) {
                last = now
                contact(person, mode)
            }
        }
    }
    for ((index, person) in family.withIndex()) {
        val routes = person.routes(modes)
        val chosen = routes.preferred(preferredMode) ?: continue
        val single = family.size == 1
        val card = (if (simple && !single) column() else line()).apply {
            gravity = Gravity.CENTER
            background = surface(0xfaffffff.toInt(), 25)
            elevation = dp(2).toFloat()
            pad(if (simple && single) 20 else 6, when {
                !simple && family.size == 3 && resources.configuration.screenHeightDp < 700 -> 5
                compact -> 8
                else -> 12
            })
        }
        if (simple) {
            val size = when {
                labels -> if (compact) 58 else 80
                single -> if (compact) 90 else 112
                else -> ((resources.configuration.screenWidthDp - 56) / family.size - 20)
                    .coerceIn(52, if (compact) 78 else 96)
            }
            card.addView(face(person, chosen, size), dp(size + 6), dp(size + 6))
            if (labels) {
                val caption = column().apply {
                    row(callText(person.name, if (single) 30 else 23))
                    if (chosen != CallMode.PHONE) row(label(chosen.label, 16, chosen.color, true)
                        .apply { gravity = Gravity.CENTER }, 2)
                }
                if (single) card.flex(caption, 6) else card.row(caption, 3)
            }
            card.link(person, chosen)
            strip.flex(card, if (index == 0) 0 else 10)
        } else {
            val size = if (labels) (if (compact) 50 else 62)
                else ((resources.configuration.screenWidthDp - 62) / (routes.size + 1) - 6)
                    .coerceIn(48, if (compact) 66 else 78)
            card.flex(column().apply {
                gravity = Gravity.CENTER
                background = surface(Color.TRANSPARENT, 20)
                addView(face(person, chosen, size), dp(size + 4), dp(size + 4))
                if (labels) row(callText(person.name, if (compact) 18 else 21), 1)
                link(person, chosen)
            })
            for (mode in routes) {
                card.flex(column().apply {
                    gravity = Gravity.CENTER
                    background = surface(Color.TRANSPARENT, 18)
                    val diameter = if (!labels) size.coerceAtMost(68) else if (compact) 50 else 60
                    addView(modeIcon(mode, diameter), dp(diameter), dp(diameter))
                    if (labels) row(callText(mode.shortLabel, if (compact) 17 else 19), 5)
                    link(person, mode)
                })
            }
            host.row(card, if (index == 0) 0 else 9)
        }
    }
}
