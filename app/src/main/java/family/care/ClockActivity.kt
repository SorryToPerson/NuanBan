package family.care

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class ClockActivity : Activity() {
    private val alarms by lazy { ClockAlarms(this) }
    private lateinit var title: TextView
    private lateinit var subtitle: TextView
    private lateinit var permission: View
    private lateinit var trial: Button
    private lateinit var result: TextView
    private lateinit var count: TextView
    private val cells = mutableListOf<TextView>()
    private val changes = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            CHIME, HOURS -> { alarms.sync(); render() }
            NEXT, LAST_RESULT, TRIAL -> render()
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        edgeToEdge()
        val margin = ((resources.configuration.screenWidthDp - 520) / 2).coerceAtLeast(18)
        val content = column().apply {
            setPadding(dp(margin), dp(8), dp(margin), dp(24))
            row(header())
            row(group().apply {
                item(R.drawable.clock, "自动整点报时", toggle = settingSwitch(CHIME))
                item(R.drawable.sound, "整点连报两遍", toggle = settingSwitch(REPEAT_CHIME))
                item(R.drawable.hand, "点读时间和日期", toggle = settingSwitch(TAP_TIME, true))
            }, 14)
            permission = group().apply {
                pad(16, 16)
                row(label("还需要允许「闹钟和提醒」", 16, ink, true))
                row(label("用于在锁屏时准点报时。点击首页时钟听时间无需这项权限。", 14, muted), 6)
                row(action("去系统设置授权", true) { requestAlarm() }, 12)
            }
            row(permission, 12)
            row(line().apply {
                flex(label("报时整点", 16, ink, true))
                count = label("", 14, muted)
                addView(count)
            }.apply { pad(3, 0) }, 20)
            row(hourPicker(), 10)
            row(label("蓝色时刻会报时。点数字切换，改动自动保存。", 13, muted), 10)
            row(group().apply {
                pad(16, 16)
                row(label("锁屏测试", 16, ink, true))
                row(label("用媒体音量播报。自动报时和测试会避开静音、振动、勿扰和通话。", 14, muted), 7)
                trial = action("15 秒后试报") {
                    when {
                        options.contains(TRIAL) -> alarms.cancel(TRIAL)
                        !alarms.test() -> toast("测试未安排，请检查闹钟权限")
                    }
                }
                row(trial, 12)
                result = label("", 13, muted)
                row(result, 9)
            }, 16)
        }
        setContentView(column().apply {
            safeArea()
            row(line().apply {
                pad(margin - 12, 5)
                addView(iconButton(R.drawable.back, "返回家人设置") { finish() }, dp(48), dp(48))
                flex(label("整点报时", 21, ink, true), 4)
                addView(iconButton(R.drawable.help, "报时帮助") { help() }, dp(48), dp(48))
            })
            addView(ScrollView(context).apply {
                isVerticalScrollBarEnabled = false
                addView(content, MATCH_PARENT, WRAP_CONTENT)
            }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        })
    }

    private fun header() = line().apply {
        background = shape(blue, 22)
        pad(18, 18)
        flex(column().apply {
            subtitle = label("", 14, 0xffe2eaff.toInt())
            title = label("", 23, Color.WHITE, true)
            row(subtitle)
            row(title, 5)
        })
        addView(action("试听") { speak(Speech.TIME) }.apply {
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.sound, 0, 0, 0)
            compoundDrawablePadding = dp(6)
            compoundDrawableTintList = android.content.res.ColorStateList.valueOf(blue)
            background = surface(Color.WHITE, 16)
            contentDescription = "试听当前时间"
        })
    }

    private fun hourPicker() = group().apply {
        val compact = resources.configuration.screenWidthDp < 370
        val columns = if (compact || resources.configuration.fontScale > 1.3f) 4 else 6
        pad(if (compact) 10 else 14, 14)
        row(line().apply {
            listOf("早 7 至晚 9" to ClockPlan.daytime, "避开午休" to ClockPlan.restAtNoon,
                "全天" to ClockPlan.ALL).forEachIndexed { i, (name, mask) ->
                flex(action(name) { choose(mask) }.apply {
                    minWidth = 0
                    minHeight = dp(44)
                    pad(2, 6)
                    textSize = 14f
                    if (i == 1) contentDescription = "早 7 至晚 9，跳过 12 点和 13 点"
                }, if (i == 0) 0 else 6)
            }
        })
        for (first in 0..23 step columns) {
            row(line().apply {
                for (hour in first until first + columns) {
                    val cell = label(hour.toString().padStart(2, '0'), 17, ink, true).apply {
                        minHeight = dp(48)
                        gravity = Gravity.CENTER
                        isFocusable = true
                        contentDescription = "${hour}点"
                        maxLines = 1
                        setAutoSizeTextTypeUniformWithConfiguration(13, 18, 1, TypedValue.COMPLEX_UNIT_SP)
                        setOnClickListener { choose(hours xor (1 shl hour)) }
                    }
                    cells.add(cell)
                    flex(cell, if (hour == first) 0 else 6)
                }
            }, if (first == 0) 12 else 6)
        }
    }

    private fun choose(mask: Int) {
        if (mask == 0) toast("请至少选一个整点，或关闭自动整点报时")
        else options.edit().putInt(HOURS, mask).apply()
    }

    private fun render() {
        val allowed = canSchedule
        val enabled = chimeEnabled
        val next = options.getLong(NEXT, 0)
        val testing = options.getLong(TRIAL, 0)
        val mask = hours
        permission.visibility = if (enabled && !allowed) View.VISIBLE else View.GONE
        subtitle.text = "离线普通话"
        title.text = when {
            !enabled -> "自动报时已关闭"
            !allowed -> "等待授权"
            next == 0L -> "未能安排报时"
            else -> {
                val time = Instant.ofEpochMilli(next).atZone(ZoneId.systemDefault())
                val day = if (time.toLocalDate() == LocalDate.now()) "今天" else "明天"
                subtitle.text = getString(R.string.chime_next, day)
                time.format(DateTimeFormatter.ofPattern("HH:mm"))
            }
        }
        count.text = getString(R.string.chime_count, Integer.bitCount(mask))
        cells.forEachIndexed { hour, cell ->
            val selected = ClockPlan.selected(mask, hour)
            cell.isSelected = selected
            cell.setTextColor(if (selected) Color.WHITE else ink)
            cell.background = surface(if (selected) blue else 0xfff1f3f8.toInt(), 13)
        }
        trial.visibility = if (enabled && allowed) View.VISIBLE else View.GONE
        trial.text = if (testing == 0L) "15 秒后试报" else "取消测试"
        val previous = options.getString(LAST_RESULT, null)
        result.text = when {
            !enabled -> "开启自动报时后即可测试。"
            !allowed -> "请先允许「闹钟和提醒」。"
            testing > 0L -> "现在可以锁屏，等待播报当前时间。"
            previous != null -> previous
            else -> "点试报后锁屏，听听能否正常播放。"
        }
    }

    private fun requestAlarm() {
        if (Build.VERSION.SDK_INT >= 31) {
            runCatching {
                startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:$packageName")))
            }.onFailure { toast("请在系统设置中搜索「闹钟和提醒」") }
        }
    }

    private fun help() = messageBox("如何使用语音报时",
        "轻点首页大时钟听几点几分，点日期听几月几日和星期几。长按大时钟 3 秒仍然进入家人设置。\n\n" +
        "「避开午休」会选中早 7 点到晚 9 点，跳过中午 12 点和下午 1 点。「试听」直接读当前时间，使用媒体音量。\n\n" +
        "整点连报两遍时，中间停一秒。试报也会连报两遍，不受所选时段限制。点读和试听只读一遍。\n\n" +
        "锁屏听不到时，先查看测试结果，检查媒体音量和蓝牙耳机。再检查系统是否允许应用自启动和后台运行。错过整点不会补报。")

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onResume() {
        super.onResume()
        alarms.sync()
        render()
        options.registerOnSharedPreferenceChangeListener(changes)
    }

    override fun onPause() {
        options.unregisterOnSharedPreferenceChangeListener(changes)
        super.onPause()
    }
}
