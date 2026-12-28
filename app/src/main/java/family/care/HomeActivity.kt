package family.care

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.view.*
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.*
import java.text.SimpleDateFormat
import java.util.*

class HomeActivity : Activity() {
    private val videos by lazy { videoApps }
    private val iconSizer by lazy { ShortcutIconSizer() }
    private lateinit var setup: FrameLayout
    private lateinit var wallpaper: ImageView
    private lateinit var shortcuts: LinearLayout
    private lateinit var relatives: LinearLayout
    private lateinit var day: TextView
    private lateinit var clock: TextClock
    private val dateFormat = SimpleDateFormat("M月d日    EEEE", Locale.CHINA)
    private val openFamily = Runnable {
        if (clock.isPressed && hasWindowFocus()) {
            clock.isPressed = false
            clock.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            family()
        }
    }
    private val refresh = object : Runnable {
        override fun run() {
            setup.visibility = if (GuardService.connected || setup.childCount == 0)
                View.GONE else View.VISIBLE
            dateFormat.timeZone = TimeZone.getDefault()
            val date = dateFormat.format(Date())
            if (day.text != date) day.text = date
            setup.postDelayed(this, 1500)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        edgeToEdge()
        val root = FrameLayout(this)
        wallpaper = wallpaper()
        root.addView(wallpaper, MATCH_PARENT, MATCH_PARENT)
        val content = column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            pad(((resources.configuration.screenWidthDp - 460) / 2).coerceAtLeast(20), 8)
        }
        root.addView(ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            safeArea()
            addView(content, MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT)
        }, MATCH_PARENT, MATCH_PARENT)
        clock = TextClock(this).apply {
            format12Hour = "HH:mm"
            format24Hour = "HH:mm"
            setTextColor(ink)
            typeface = medium
            letterSpacing = -0.045f
            gravity = Gravity.CENTER
            includeFontPadding = false
            maxLines = 1
            registerFamilyGesture()
        }
        day = label("", 24, ink, true).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            setAutoSizeTextTypeUniformWithConfiguration(15, 25, 1, TypedValue.COMPLEX_UNIT_DIP)
        }
        setup = FrameLayout(this)
        shortcuts = line()
        relatives = column().apply { setPadding(0, dp(16), 0, 0) }
        content.apply {
            row(Space(this@HomeActivity), weight = .19f)
            row(clock)
            row(day)
            row(Space(this@HomeActivity), 16, 1f)
            row(shortcuts)
            row(relatives)
            row(Space(this@HomeActivity), 12, .16f)
            row(setup)
        }
        setContentView(root)
    }

    private fun updateHome() {
        val showVideo = options.getBoolean(SHOW_VIDEO, true)
        val showDrama = options.getBoolean(SHOW_DRAMA, false)
        val showChat = options.getBoolean(SHOW_CHAT, true)
        val count = listOf(showVideo, showDrama, showChat).count { it }
        val labels = showLabels
        setup.removeAllViews()
        if (showVideo || showDrama) {
            if (labels) setup.addView(action("家人设置   ·   开启防误触", true) { family() }.apply {
                background = surface(ink, 18)
            }, MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT)
            else setup.addView(iconButton(R.drawable.shield, "家人设置，开启防误触") { family() }.apply {
                background = surface(ink, 20)
                setColorFilter(android.graphics.Color.WHITE)
                pad(13, 13)
            }, FrameLayout.LayoutParams(dp(58), dp(58), Gravity.CENTER))
        }
        if (options.getBoolean(TAP_TIME, true)) {
            clock.setOnClickListener { speak(Speech.TIME) }
            day.setOnClickListener { speak(Speech.DATE) }
        } else {
            clock.setOnClickListener(null)
            day.setOnClickListener(null)
            clock.isClickable = false
            day.isClickable = false
        }
        wallpaper.setImageResource(scene.art)
        renderRelatives(relatives)
        // Keep all call rows within reach on a short phone, including after editing contacts.
        val height = resources.configuration.screenHeightDp
        val condensed = count > 0 && when (relatives.childCount) {
            3 -> height < 820
            2 -> height < 720
            else -> false
        }
        val clockSize = when {
            condensed -> 60
            height < 700 -> 84
            else -> 108
        }
        clock.setAutoSizeTextTypeUniformWithConfiguration(36, clockSize, 2, TypedValue.COMPLEX_UNIT_DIP)
        clock.minHeight = dp(if (condensed) 72 else if (height < 700) 104 else 134)
        day.minHeight = dp(if (condensed) 32 else 48)
        shortcuts.removeAllViews()
        shortcuts.visibility = if (count == 0) View.GONE else View.VISIBLE
        shortcuts.gravity = Gravity.CENTER
        fun addShortcut(pkg: String, title: String, icon: Int) {
            val tile = appTile(pkg, title, icon, condensed, count == 3)
            if (count == 1) shortcuts.addView(tile, dp(196), LinearLayout.LayoutParams.WRAP_CONTENT)
            else shortcuts.flex(tile, if (shortcuts.childCount == 0) 0 else if (count == 3) 10 else 16)
        }
        if (showVideo) addShortcut(videos.douyin, "抖音", R.drawable.play)
        if (showDrama) addShortcut(videos.hongguo, "红果短剧", R.drawable.drama)
        if (showChat) addShortcut(getString(R.string.call_target), "微信", R.drawable.chat)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun View.registerFamilyGesture() {
        setOnLongClickListener { family(); true }
        setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    v.postDelayed(openFamily, 3000)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (event.x !in 0f..v.width.toFloat() || event.y !in 0f..v.height.toFloat()) stopHold()
                }
                MotionEvent.ACTION_UP -> {
                    val tap = v.isPressed && v.isClickable && event.eventTime - event.downTime < 800
                    stopHold()
                    if (tap) v.performClick()
                }
                else -> stopHold()
            }
            true
        }
    }

    private fun stopHold() {
        clock.isPressed = false
        clock.removeCallbacks(openFamily)
    }

    override fun onResume() {
        super.onResume()
        CallReturn.onHomeResumed()
        WeChatAssist.cancel()
        ClockAlarms(this).sync()
        CareMonitor.sync(this)
        CareMonitor.resetVideo()
        updateHome()
        refresh.run()
    }

    override fun onPause() {
        setup.removeCallbacks(refresh)
        stopHold()
        super.onPause()
    }

    private fun family() = startActivity(Intent(this, FamilyActivity::class.java))

    private fun appTile(pkg: String, title: String, fallback: Int, condensed: Boolean, three: Boolean): View {
        val cfg = resources.configuration
        val labels = showLabels
        val compact = three || condensed || cfg.screenHeightDp < 700 || cfg.screenWidthDp < 359
        val size = dp(when {
            three -> ((cfg.screenWidthDp - 60) / 3 - 22).coerceIn(44, if (condensed) 56 else 88)
            condensed -> if (labels) 56 else 68
            compact -> if (labels) 88 else 96
            else -> if (labels) 110 else 118
        })
        val icon = ImageView(this).apply {
            val installed = if (pkg.startsWith("family.care.")) null else
                runCatching { packageManager.getApplicationIcon(pkg) }.getOrNull()
            if (installed == null) setImageResource(fallback)
            else {
                setImageDrawable(installed)
                iconSizer.fit(this, installed, size)
            }
        }
        val horizontal = condensed && !three
        return (if (horizontal) line() else column()).apply {
            gravity = Gravity.CENTER
            background = surface(0xf5ffffff.toInt(), if (compact) 30 else 36)
            elevation = dp(3).toFloat()
            pad(if (three) 4 else 10, if (condensed) 10 else if (compact) 16 else 22)
            contentDescription = "打开$title"
            isFocusable = true
            addView(icon, size, size)
            if (labels) {
                val font = if (three) ((cfg.screenWidthDp - 96) / 12).coerceIn(14, 23)
                    else if (compact || title.length > 2) 30 else 36
                val name = label(title, font, ink, true).apply {
                    gravity = Gravity.CENTER
                    maxLines = 1
                    minHeight = dp(if (three) 30 else if (compact) 40 else 50)
                    setAutoSizeTextTypeUniformWithConfiguration(12, font, 1, TypedValue.COMPLEX_UNIT_DIP)
                }
                if (horizontal) flex(name, 6) else row(name, if (condensed) 3 else if (compact) 9 else 14)
            }
            setOnClickListener { launch(pkg, title) }
        }
    }

    private fun launch(pkg: String, title: String) {
        val intent = launcherIntent(pkg)
        if (intent == null) {
            alert("暂时找不到$title", "请家人检查这台手机是否已安装" + title + "。")
            return
        }
        if (videos.protects(pkg, true) && !GuardService.connected) {
            alert("请家人开启防误触", "请长按首页时钟 3 秒进入家人设置，开启防误触后再看$title。")
            return
        }
        runCatching { startActivity(intent) }.onFailure {
            alert("暂时无法打开$title", "请家人检查应用是否可用。")
        }
    }

    private fun alert(title: String, message: String) {
        messageBox(title, message, "回到首页")
    }
}
