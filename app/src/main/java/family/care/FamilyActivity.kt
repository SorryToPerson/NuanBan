package family.care

import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*

class FamilyActivity : Activity() {
    private lateinit var statusTitle: TextView
    private lateinit var statusText: TextView
    private lateinit var homeStatus: TextView
    private lateinit var chimeStatus: TextView
    private val careStatus = mutableMapOf<Feature, TextView>()
    private lateinit var distance: TextView
    private lateinit var corner: TextView
    private lateinit var backgroundName: TextView
    private lateinit var timeStyle: TextView
    private lateinit var videoCount: TextView
    private var selectedCount = 0
    private val refresh = object : Runnable {
        override fun run() {
            val guard = GuardService.active
            val left = guard?.pauseRemaining ?: 0L
            statusTitle.text = when {
                guard == null -> "开启视频防误触"
                left > 0 -> "防误触已暂停"
                else -> "防误触已开启"
            }
            statusText.text = when {
                guard == null -> "点此查看授权步骤"
                left > 0 -> "${pauseClock(left)} 后恢复，点此提前恢复"
                selectedCount == 0 -> "请添加只滑动应用"
                else -> "正在保护 ${selectedCount} 个应用"
            }
            statusTitle.postDelayed(this, 1200)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        edgeToEdge()
        val body = column().apply {
            safeArea()
            val margin = ((resources.configuration.screenWidthDp - 520) / 2).coerceAtLeast(18)
            val bar = line().apply {
                pad((margin - 12).coerceAtLeast(0), 5)
                addView(iconButton(R.drawable.back, "返回首页") { finish() }, dp(48), dp(48))
                flex(label("家人设置", 21, ink, true), 4)
                addView(iconButton(R.drawable.help, "使用帮助") { help() }, dp(48), dp(48))
            }
            row(bar)
            val content = column().apply {
                setPadding(dp(margin), dp(8), dp(margin), dp(16))
                row(statusCard())
                section("视频防误触")
                row(group().apply {
                    videoCount = item(R.drawable.video_tile, "只滑动应用") {
                        startActivity(Intent(this@FamilyActivity, VideoManagerActivity::class.java))
                    }
                    distance = item(R.drawable.hand, "翻页灵敏度") { pickDistance() }
                    item(R.drawable.turn, "显示翻页按钮", toggle = settingSwitch(ARROWS))
                    corner = item(R.drawable.pos, "回家按钮位置") { pickCorner() }
                    item(R.drawable.pause, "回家时尝试暂停播放", toggle = settingSwitch(PAUSE_ON_RETURN))
                    item(R.drawable.preview, "试滑体验", "本机预览") {
                        startActivity(Intent(this@FamilyActivity, PracticeActivity::class.java))
                    }
                }, 9)
                note("开启后，从已添加的视频应用点黄色房子回家，若仍有声音，会向系统发一次暂停指令。部分应用可能不响应，也可能暂停其他播放器。此功能不会清理进程。")
                section("日常关怀")
                row(group().apply {
                    chimeStatus = item(R.drawable.clock, "整点报时") {
                        startActivity(Intent(this@FamilyActivity, ClockActivity::class.java))
                    }
                    for (feature in Feature.entries) {
                        careStatus[feature] = item(feature.icon, feature.title) {
                            startActivity(Intent(this@FamilyActivity, CareActivity::class.java)
                                .putExtra("feature", feature.name))
                        }
                    }
                }, 9)
                section("长辈首页")
                row(group().apply {
                    timeStyle = item(R.drawable.clock, "首页时钟") { pickClock() }
                    backgroundName = item(R.drawable.photo, "首页背景") { pickScene() }
                    item(R.drawable.sound, "显示音量调节", toggle = settingSwitch(SHOW_VOLUME))
                    item(R.drawable.chat_bubble, "显示微信入口", toggle = settingSwitch(SHOW_CHAT, true))
                    item(R.drawable.eye, "显示操作文字", toggle = settingSwitch(SHOW_LABELS, true))
                    homeStatus = item(R.drawable.screen, "默认桌面") { settings(Settings.ACTION_HOME_SETTINGS) }
                }, 9)
                note("音量按钮调节视频和报时等媒体音量，不改铃声和通话音量。隐藏微信不影响亲人通话。关闭文字后只显示图标和头像。")
                section("更多")
                row(group().apply {
                    item(R.drawable.tune, "手机适配与排查", Build.BRAND) { deviceHelp() }
                    item(R.drawable.tune, "手机系统设置") { settings(Settings.ACTION_SETTINGS) }
                    val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
                    item(R.drawable.info, "关于暖伴长辈", "v$version") { about() }
                }, 9)
                row(label("在首页长按时间 3 秒，随时进入家人设置", 13, muted)
                    .apply { gravity = Gravity.CENTER }, 18)
            }
            addView(ScrollView(context).apply {
                isVerticalScrollBarEnabled = false
                addView(content, MATCH_PARENT, WRAP_CONTENT)
            }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
        setContentView(body)
    }

    private fun LinearLayout.section(title: String) {
        row(label(title, 14, muted, true).apply { pad(4, 0) }, 17)
    }

    private fun statusCard() = FrameLayout(this).apply {
        background = surface(blue, 23)
        clipToOutline = true
        isFocusable = true
        addView(icon(R.drawable.hills).apply {
            alpha = if (resources.configuration.fontScale > 1.15f ||
                resources.configuration.screenWidthDp < 370) .18f else .90f
        },
            FrameLayout.LayoutParams(dp(166), dp(96), Gravity.END or Gravity.BOTTOM))
        val status = line().apply {
            pad(18, 21)
            addView(icon(R.drawable.shield, Color.WHITE).apply {
                background = shape(0x2cffffff, 16)
                pad(10, 10)
            }, dp(47), dp(47))
            statusTitle = label("", 20, Color.WHITE, true)
            statusText = label("", 13, 0xffeff3ff.toInt())
            flex(column().apply {
                row(statusTitle)
                row(statusText, 5)
            }, 14)
            addView(icon(R.drawable.chevron, Color.WHITE), dp(20), dp(20))
        }
        addView(status, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER_VERTICAL))
        setOnClickListener {
            val guard = GuardService.active
            if (guard != null && guard.pauseRemaining > 0) guard.restoreProtection()
            else serviceDetails()
        }
    }

    private fun serviceDetails() {
        panel("视频防误触") { dialog ->
            val name = getString(R.string.service_name)
            row(label("请先在要添加的应用里完成首次设置。向长辈说明用途并取得同意后，到系统无障碍设置开启「" + name + "」。", 16, ink), 15)
            row(label("服务通过窗口所属应用判断何时拦截触摸，仅按手势或翻页按钮切换视频。不会保存或上传屏幕内容。", 15, muted), 12)
            row(label("看到黄色「回家」按钮后再操作。需要登录或处理弹窗时，可在「只滑动应用」中临时解除保护 5 分钟。", 15, muted), 12)
            row(action("打开无障碍设置", true) {
                dialog.dismiss()
                settings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            }, 22)
        }
    }

    private fun deviceHelp() {
        panel("手机适配与排查") { dialog ->
            row(label("${Build.BRAND}  ·  Android ${Build.VERSION.RELEASE}", 15, blue, true), 12)
            note("若防误触、通话回家或报时偶尔失效，请检查无障碍服务和后台运行限制。")
            note("在本机系统设置中搜索「无障碍」和" + backgroundHints(Build.MANUFACTURER, Build.BRAND) +
                "。不同系统版本的菜单名称可能不同。")
            fun link(title: String, destination: Intent) {
                row(action(title) {
                    dialog.dismiss()
                    runCatching { startActivity(destination) }.onFailure { settings(Settings.ACTION_SETTINGS) }
                }, 10)
            }
            link("检查无障碍服务", Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            link("查看暖伴的应用信息", Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null)))
            link("检查电池优化", Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            note("重新启动手机并解锁后，打开视频应用，确认出现黄色房子再交给长辈。")
        }
    }

    private fun pickDistance() {
        panel("翻页灵敏度") { dialog ->
            for (choice in Sensitivity.entries) {
                choiceRow(choice.title, choice.hint, null, choice == sensitivity) {
                    options.edit().putString(SENSITIVITY, choice.name).apply()
                    distance.text = choice.title
                    dialog.dismiss()
                }
            }
        }
    }

    private fun pickClock() {
        panel("首页时钟") { dialog ->
            note("开启点按报时后，轻点时钟可听时间。长按 3 秒可进入家人设置。")
            for (analog in listOf(false, true)) {
                val chosen = analog == analogClock
                val title = if (analog) "指针表盘" else "数字时钟"
                row(line().apply {
                    pad(14, 10)
                    background = surface(if (chosen) pale else 0xfff7f8fa.toInt(), 18)
                    val preview = if (analog) ClockFace(context) else TextClock(context).apply {
                        format12Hour = "HH:mm"
                        format24Hour = "HH:mm"
                        typeface = medium
                        gravity = Gravity.CENTER
                        setTextColor(ink)
                        setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 23f)
                    }
                    preview.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    addView(preview, dp(82), dp(82))
                    flex(label(title, 17, if (chosen) blue else ink, true), 12)
                    if (chosen) addView(icon(R.drawable.check, blue), dp(22), dp(22))
                    isSelected = chosen
                    isFocusable = true
                    setOnClickListener {
                        options.edit().putBoolean(ANALOG_CLOCK, analog).apply()
                        timeStyle.text = title
                        dialog.dismiss()
                    }
                }, 12)
            }
        }
    }

    private fun pickScene() {
        panel("首页背景") { dialog ->
            for (choice in Scene.entries) {
                choiceRow(choice.title, "", choice, scene == choice) {
                    options.edit().putString(SCENE, choice.name).apply()
                    backgroundName.text = choice.title
                    dialog.dismiss()
                }
            }
        }
    }

    private fun pickCorner() {
        panel("回家按钮位置") { dialog ->
            for (right in listOf(false, true)) {
                val name = if (right) "右上角" else "左上角"
                choiceRow(name, "", null, right == options.getBoolean(HOME_RIGHT, false)) {
                    options.edit().putBoolean(HOME_RIGHT, right).apply()
                    corner.text = name
                    dialog.dismiss()
                }
            }
        }
    }

    private fun LinearLayout.choiceRow(
        title: String, hint: String, sample: Scene?, selected: Boolean, applyChoice: () -> Unit
    ) {
        row(line().apply {
            isSelected = selected
            isFocusable = true
            minimumHeight = dp(58)
            pad(14, 12)
            background = surface(if (selected) pale else 0xfff7f8fa.toInt(), 15)
            if (sample != null) addView(wallpaper().apply {
                background = shape(0xffe3edfa.toInt(), 10)
                clipToOutline = true
                setImageResource(sample.art)
            }, dp(60), dp(64))
            flex(column().apply {
                row(label(title, 17, if (selected) blue else ink, true))
                if (hint.isNotEmpty()) row(label(hint, 14, muted), 4)
            }, if (sample == null) 0 else 14)
            if (selected) addView(icon(R.drawable.check, blue), dp(23), dp(23))
            setOnClickListener { applyChoice() }
        }, 12)
    }

    private fun help() = messageBox("怎么帮长辈设置",
        "1. 在首页长按时间 3 秒可进入家人设置。先在「只滑动应用」添加常用视频应用，再点设置页上方的防误触卡片，按提示开启服务。\n\n" +
        "2. 用「试滑体验」练习上下翻页。滑不动时选「轻滑」，容易误翻时选「大幅」。也可以开启大箭头。\n\n" +
        "3. 确认视频应用中有黄色房子后再交给长辈。选「默认桌面」可设置暖伴长辈或换回系统桌面。\n\n" +
        "4. 在「只滑动应用」管理视频入口。在「长辈首页」可选指针表盘或数字时钟，也可设置微信和操作文字。\n\n" +
        "5. 轻点首页时钟听时间，点日期听星期几。想自动报时，可在「整点报时」中选好时段，再做一次锁屏测试。\n\n" +
        "6. 在「亲人通话」设置通话方式。开启一键拨打需要允许电话权限，微信通话请先检查联系人。挂断后若没有自动返回，可点黄色「回家」。\n\n" +
        "7. 定时提醒与录音每天重复。请检查下一次提醒时间，确认媒体音量足够。分时音量只影响暖伴的声音。")

    private fun about() {
        panel("暖伴长辈") { dialog ->
            row(label("给长辈一个简单的手机首页，让家人帮忙挡住所选视频应用里的误触。", 16), 12)
            row(label("公益免费，禁止商用。偏好、亲人资料、头像和录音只保存在本机。暖伴不读取手机通讯录，不申请网络权限。微信通话助手仅在点通话或检查时工作。可选的本机画面识别会临时截取微信窗口，不保存或上传画面。", 15, muted), 12)
            listOf("公益非商业许可" to "LICENSE", "第三方声明" to "THIRD_PARTY_NOTICES.md",
                "Apache License 2.0" to "licenses/Apache-2.0.txt",
                "语音许可 CC BY-SA 4.0" to "licenses/CC-BY-SA-4.0.txt").forEach { (title, file) ->
                row(action(title) {
                    dialog.dismiss()
                    val text = assets.open(file).bufferedReader().use { it.readText() }
                    val readable = if (file.endsWith(".md")) text.substringAfter("\n").trim()
                        .replace(Regex("""\[([^]]+)]\([^)]+\)""")) { it.groupValues[1] }
                    else text
                    messageBox(title, readable)
                }, 10)
            }
        }
    }

    private fun settings(action: String) {
        runCatching { startActivity(Intent(action)) }.onFailure {
            Toast.makeText(this, "请在系统设置中搜索「无障碍」或「默认桌面」", Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        selectedCount = availableVideos().size
        videoCount.text = if (selectedCount == 0) "去添加" else "${selectedCount} 个"
        videoCount.setTextColor(blue)
        refresh.run()
        val chosen = if (Build.VERSION.SDK_INT >= 29) {
            getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
        } else {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName == packageName
        }
        homeStatus.text = if (chosen) "已设置" else "去设置"
        for ((feature, state) in careStatus) {
            state.text = featureStatus(feature)
            val active = if (feature == Feature.CALL) callModes.isNotEmpty() else enabled(feature)
            state.setTextColor(if (active) blue else muted)
        }
        chimeStatus.text = when {
            !chimeEnabled -> "未开启"
            !canSchedule -> "待授权"
            !options.contains(NEXT) -> "待检查"
            else -> "已开启"
        }
        distance.text = sensitivity.title
        corner.text = if (options.getBoolean(HOME_RIGHT, false)) "右上角" else "左上角"
        backgroundName.text = scene.title
        timeStyle.text = if (analogClock) "指针表盘" else "数字时钟"
    }

    override fun onPause() {
        statusTitle.removeCallbacks(refresh)
        super.onPause()
    }
}
