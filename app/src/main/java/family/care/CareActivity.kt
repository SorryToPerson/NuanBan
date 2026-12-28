package family.care

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.*
import java.time.ZonedDateTime

internal fun Context.featureStatus(feature: Feature): String = when {
    feature == Feature.CALL -> when {
        callModes.isEmpty() -> "未开启"
        people().none { it.routes(callModes).isNotEmpty() } -> "待添加"
        callModes.any { it != CallMode.PHONE } && !WeChatAssist.connected -> "待授权"
        else -> callModes.preferred(preferredMode)?.label.orEmpty()
    }
    !enabled(feature) -> "未开启"
    feature.scheduled && !activeReminders().any { it.feature == feature } -> "待设置"
    feature.scheduled && !canSchedule -> "待授权"
    feature.scheduled && !options.contains(WAKE_AT) -> "待检查"
    feature == Feature.POWER -> "${options.getInt(THRESHOLD, 20)}%"
    feature == Feature.REST -> if (!GuardService.connected) "待授权" else "${options.getInt(REST_MIN, 30)} 分钟"
    else -> "已开启"
}

class CareActivity : Activity() {
    private val feature by lazy { Feature.valueOf(intent.getStringExtra("feature")!!) }
    private lateinit var settings: LinearLayout
    private lateinit var detail: TextView
    private val changes = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "last_${feature.name}") updateDetail()
        if (feature.scheduled && key == WAKE_AT) render()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val content = carePage(feature.title)
        if (feature == Feature.CALL) {
            content.apply {
                row(group().apply {
                    for (mode in CallMode.entries) {
                        val switch = settingSwitch(mode.key).apply {
                            afterChange = { enabled ->
                                if (enabled && mode == CallMode.PHONE && !options.contains(DIRECT))
                                    chooseDirect(true)
                                else render()
                            }
                        }
                        item(mode.icon, mode.label, toggle = switch)
                    }
                })
                note(feature.intro)
                settings = column()
                row(settings)
                detail = label("", 13, muted)
            }
            return
        }
        val toggle = settingSwitch(feature.key).apply {
            afterChange = {
                when (feature) {
                    Feature.DAILY, Feature.VOICE -> ClockAlarms(this@CareActivity).sync()
                    Feature.POWER -> {
                        options.edit().remove(WARNED).apply()
                        CareMonitor.sync(this@CareActivity)
                    }
                    Feature.REST -> CareMonitor.resetVideo()
                    else -> Unit
                }
                render()
            }
        }
        content.apply {
            row(group().apply { item(feature.icon, feature.title, toggle = toggle) })
            note(feature.intro)
            settings = column()
            row(settings)
            detail = label("", 13, muted).apply { pad(4, 0) }
            row(detail, 16)
        }
    }

    override fun onResume() {
        super.onResume()
        if (feature == Feature.CALL) WeChatAssist.cancel()
        if (feature.scheduled) ClockAlarms(this).sync()
        render()
        options.registerOnSharedPreferenceChangeListener(changes)
    }

    override fun onPause() {
        options.unregisterOnSharedPreferenceChangeListener(changes)
        super.onPause()
    }

    private fun updateDetail() {
        detail.text = if (enabled(feature)) options.getString("last_${feature.name}", "").orEmpty()
            else "当前已关闭，配置会保留。"
    }

    private fun render() {
        settings.removeAllViews()
        with(settings) {
            when (feature) {
                Feature.CALL -> calls()
                Feature.DAILY, Feature.VOICE -> schedule()
                Feature.POWER -> {
                    heading("电量降到多少时提醒")
                    choices(THRESHOLD, 20, listOf(10, 15, 20, 30), "%")
                    row(action("试听充电提醒") { speak(Speech.PREVIEW, key = Tone.BATTERY.name) }, 18)
                    note("暖伴运行时接收系统电量变化。建议保持防误触服务开启，系统清理应用后可能无法及时提醒。")
                    quiet()
                }
                Feature.REST -> {
                    heading("连续观看多久后提醒")
                    choices(REST_MIN, 30, listOf(5, 15, 30, 45, 60), " 分")
                    row(action("试听休息提醒") { speak(Speech.PREVIEW, key = Tone.REST.name) }, 18)
                    note("仅在抖音或红果短剧防误触生效时计时。持续观看会按间隔再次提醒，回首页或离开一段时间后重新计时。")
                    if (enabled(feature) && !GuardService.connected) {
                        row(action("开启视频防误触", true) {
                            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                                .onFailure { tip("请在系统设置里搜索无障碍") }
                        }, 12)
                    }
                    quiet()
                }
                Feature.VOLUME -> {
                    volumeBlock(true)
                    volumeBlock(false)
                    note("时段每天循环，可跨过午夜。音量设为 0% 时，该时段的报时、点读和提醒都不出声。试听按钮可单独测试两档音量。", 16)
                }
            }
        }
        updateDetail()
    }

    private fun LinearLayout.quiet() = note("静音、振动、勿扰或通话时自动跳过。")

    private fun LinearLayout.choices(key: String, default: Int, values: List<Int>, unit: String) {
        row(line().apply {
            for (value in values) {
                val selected = options.getInt(key, default) == value
                flex(action("$value$unit", selected) {
                    options.edit().putInt(key, value).apply()
                    if (key == THRESHOLD) CareMonitor.sync(this@CareActivity, refresh = true)
                    if (key == REST_MIN) CareMonitor.resetVideo()
                    render()
                }.apply {
                    isSelected = selected
                    minWidth = 0
                    pad(2, 10)
                    textSize = 15f
                }, if (value == values.first()) 0 else 6)
            }
        }, 10)
    }

    private fun LinearLayout.volumeBlock(day: Boolean) {
        val at = if (day) dayAt else nightAt
        val name = if (day) "白天" else "夜间"
        val key = if (day) DAY_LEVEL else NIGHT_LEVEL
        heading(name)
        row(group().apply {
            item(R.drawable.clock, "开始时间", at.clockText()) {
                askTime(at) { minute ->
                    if (minute == (if (day) nightAt else dayAt)) {
                        tip("两个时段的开始时间不能相同")
                    } else {
                        options.edit().putInt(if (day) DAY_AT else NIGHT_AT, minute).apply()
                        render()
                    }
                }
            }
            divider()
            row(line().apply {
                pad(12, 8)
                val value = label("${level(day)}%", 16, blue, true).apply { gravity = Gravity.CENTER }
                flex(SeekBar(context).apply {
                    contentDescription = "$name 音量"
                    max = 100
                    progress = level(day)
                    minimumHeight = dp(48)
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(bar: SeekBar, percent: Int, user: Boolean) {
                            if (user) {
                                options.edit().putInt(key, percent).apply()
                                value.text = getString(R.string.percentage, percent)
                            }
                        }
                        override fun onStartTrackingTouch(bar: SeekBar) = Unit
                        override fun onStopTrackingTouch(bar: SeekBar) = Unit
                    })
                })
                value.minWidth = dp(58)
                addView(value)
            })
            row(action("试听${name}音量") { speak(Speech.TIME, level = level(day)) }
                .apply { background = surface(pale, 0) })
        }, 9)
    }

    private fun LinearLayout.schedule() {
        val rows = reminders().filter { it.feature == feature }
        if (enabled(feature) && !canSchedule) {
            row(action("允许闹钟和提醒", true) {
                runCatching {
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:$packageName")))
                }.onFailure { tip("请在系统设置中搜索「闹钟和提醒」") }
            }, 16)
            note("等待授权，完成后才能自动播放。")
        } else if (enabled(feature) && rows.any { it.enabled } && !options.contains(WAKE_AT)) {
            note("未能安排闹钟，请检查权限或重新开启。")
        } else if (enabled(feature) && rows.any { it.enabled }) {
            val now = ZonedDateTime.now()
            val next = rows.filter { it.enabled }.minOf { CarePlan.next(now, it.minute) }
            val day = if (next.toLocalDate() == now.toLocalDate()) "今天" else "明天"
            row(line().apply {
                background = shape(blue, 20)
                pad(18, 16)
                flex(label("下次提醒 · $day", 16, Color.WHITE, true))
                addView(label(CarePlan.minute(next).clockText(), 25, Color.WHITE, true))
            }, 16)
        }
        heading("每天提醒")
        if (rows.isNotEmpty()) {
            row(group().apply {
                for (rule in rows) {
                    val title = rule.tone?.label ?: rule.name
                    item(if (rule.recorded) R.drawable.mic else R.drawable.bell, title,
                        if (rule.enabled) rule.minute.clockText() else "已暂停") { editReminder(rule.id) }
                }
            }, 10)
        } else note(if (feature == Feature.VOICE) "还没有录音。录好后可以试听，再选播放时间。" else "还没有提醒。可以在一天内添加多个提醒时间。")
        row(action(if (feature == Feature.VOICE) "添加家人录音" else "添加提醒", true) {
            editReminder(null)
        }, 16)
        if (rows.isNotEmpty()) note("点击一条提醒即可修改、试听、暂停或删除。")
        quiet()
        if (feature == Feature.DAILY) note("用药提醒只提示时间，无法确认是否已服药。请家人另外核实。")
    }

    private fun editReminder(id: String?) {
        startActivity(Intent(this, ReminderActivity::class.java)
            .putExtra("voice", feature == Feature.VOICE).putExtra("id", id))
    }

    private fun LinearLayout.calls() {
        val contacts = people()
        val modes = callModes
        val wx = modes.firstOrNull { it != CallMode.PHONE }
        if (CallMode.PHONE in modes) {
            row(group().apply {
                item(R.drawable.phone, "一键直接拨打", toggle =
                    PreferenceSwitch(this@CareActivity, null, directCall).apply {
                        afterChange = ::chooseDirect
                    })
            }, 12)
            note(when {
                directCall -> "点亲人电话图标就会立即拨出。双卡手机请在系统中设置默认拨号卡。"
                hasPermission(Manifest.permission.CALL_PHONE) -> "当前需在拨号盘确认。开启后点一次即可拨出，请先核对号码。"
                else -> "开启后请允许电话权限。未授权时会打开拨号盘，需要再确认一次。"
            })
        }
        if (modes.size > 1) {
            row(group().apply {
                val selected = modes.preferred(preferredMode)!!
                item(selected.icon, "点头像默认用", selected.label) {
                    panel("点头像默认用") { dialog ->
                        for (mode in modes) {
                            row(action(mode.label, mode == selected) {
                                options.edit().putString(DEFAULT_CALL, mode.name).apply()
                                dialog.dismiss()
                                render()
                            }, 10)
                        }
                    }
                }
            }, 12)
            note("头像角标表示点头像时使用的方式。该亲人缺少对应信息时，使用第一种可用方式。也可以直接点旁边的通话图标。")
        }
        heading("首页亲人")
        if (contacts.isNotEmpty()) row(group().apply {
            for (person in contacts) {
                if (childCount > 0) divider()
                row(line().apply {
                    background = surface(Color.TRANSPARENT, 0)
                    pad(14, 12)
                    addView(avatar(person, 54), dp(54), dp(54))
                    flex(column().apply {
                        row(label(person.name, 17, ink, true))
                        val available = person.routes(modes)
                        val caption = if (available.isEmpty()) "首页不显示" else
                            available.joinToString("  ·  ") { it.shortLabel }
                        row(label(caption, 14, muted), 4)
                    }, 14)
                    addView(icon(R.drawable.chevron, muted), dp(20), dp(20))
                    setOnClickListener { editPerson(person.slot) }
                })
            }
        }, 10)
        if (contacts.size < 3) row(action("添加亲人", true) {
            editPerson((0..2).first { value -> contacts.none { it.slot == value } })
        }, 14)
        if (modes.isNotEmpty()) {
            heading("通话回家")
            row(group().apply {
                item(R.drawable.screen, "挂断后自动回家", toggle = settingSwitch(AUTO_RETURN, true))
                item(R.drawable.pos, "显示黄色回家按钮", toggle = settingSwitch(CALL_HOME, true))
            }, 9)
            note("只用于从暖伴发起的通话。检测到通话结束后自动回到首页。若没有自动返回，可点黄色「回家」。回家不会挂断通话。")
            if (!GuardService.connected && !WeChatAssist.connected) {
                note("回家功能需要开启暖伴的防误触服务或微信通话助手。")
                row(action("去开启无障碍服务") { openAssistSettings() }, 10)
            }
        }
        if (wx != null) {
            heading("微信通话助手")
            row(group().apply {
                pad(16, 16)
                val installed = launcherIntent(getString(R.string.call_target)) != null
                row(label(when {
                    !installed -> "未检测到微信"
                    !WeChatAssist.connected -> "需要单独开启无障碍服务"
                    else -> "通话助手已开启"
                }, 17, ink, true))
                note("请先确认长辈同意。用简体中文微信，为亲人设置唯一备注并设为星标好友。星标尽量只留常联系的亲人，确保通讯录首屏能看到完整备注。找不到时会自动返回暖伴。")
                if (android.os.Build.VERSION.SDK_INT >= 34) {
                    item(R.drawable.wx_video, "本机画面识别", toggle = settingSwitch(WX_VISUAL).apply {
                        afterChange = { render() }
                    })
                    note("若只打开微信或提示 W11，可在长辈同意后开启。点检查或通话会临时截取微信窗口（可能含聊天内容），仅在本机识别，不保存或上传画面。建议填写完整微信号。")
                }
                if (!WeChatAssist.connected) {
                    note("在系统无障碍设置开启「" + getString(R.string.call_service) + "」。")
                    row(action("去开启通话助手", true) { openAssistSettings() }, 12)
                }
                if (contacts.none { it.remark.isNotBlank() }) {
                    note("请点上方亲人填写微信备注。只填电话不会显示微信通话。")
                } else {
                    note(if (useWeChatVision) "检查最多到通话选择菜单，不会拨出。请核对头像，返回这里看结果。"
                         else "点检查后请等待，最多 14 秒。检查只到资料页，不会拨出。返回这里可查看最近结果。")
                    for (person in contacts.filter { it.remark.isNotBlank() }) {
                        if (installed && WeChatAssist.connected) {
                            row(action("检查 · " + person.name) {
                                wechatCall(person, wx, checkOnly = true)
                            }, 10)
                        }
                        options.getString("wx_result_${person.slot}", null)?.let { result ->
                            note(person.name + " · " + result)
                        }
                    }
                }
            }, 9)
            note("如遇到权限或应用锁提示，请手动处理后再试。若仍失败，请记下微信版本和 W 或 V 开头的提示码。")
        }
    }

    private fun editPerson(slot: Int) {
        startActivity(Intent(this, PersonActivity::class.java).putExtra("slot", slot))
    }

    private fun setDirect(allow: Boolean) {
        options.edit().putBoolean(DIRECT, allow).apply()
        render()
    }

    private fun chooseDirect(allow: Boolean) {
        if (!allow || hasPermission(Manifest.permission.CALL_PHONE)) return setDirect(allow)
        requestPermissions(arrayOf(Manifest.permission.CALL_PHONE), 42)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == 42) {
            val allowed = hasPermission(Manifest.permission.CALL_PHONE)
            setDirect(allowed)
            if (!allowed) {
                panel("还没有电话权限") { dialog ->
                    note("暂时会打开拨号盘。可到系统的「权限 → 电话」允许拨打电话，然后回来打开「一键直接拨打」。")
                    row(action("去应用设置", true) {
                        dialog.dismiss()
                        runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:$packageName"))) }.onFailure { tip("请在系统设置中允许电话权限") }
                    }, 16)
                    row(action("保留拨号盘确认") { dialog.dismiss() }, 8)
                }
            }
        }
    }
}
