package family.care

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.view.*
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.*
import java.text.SimpleDateFormat
import java.util.*

class HomeActivity : Activity() {
    private val videos by lazy { videoApps }
    private val changes = VideoChanges { updateHome() }
    private lateinit var resumeButton: Button
    private val iconSizer by lazy { ShortcutIconSizer() }
    private lateinit var setup: FrameLayout
    private lateinit var wallpaper: ImageView
    private lateinit var body: FrameLayout
    private var appList: ListView? = null
    private var volume: HomeVolume? = null
    private lateinit var relatives: LinearLayout
    private lateinit var day: TextView
    private lateinit var digital: TextClock
    private lateinit var dial: ClockFace
    private lateinit var clock: View
    private val pausePlayback = Runnable { pauseRemainingPlayback() }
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
            refreshProtection()
            volume?.sync()
            if (clock === dial) dial.updateTime()
            dateFormat.timeZone = TimeZone.getDefault()
            val date = dateFormat.format(Date())
            if (day.text != date) day.text = date
            setup.postDelayed(this, 1000)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        edgeToEdge()
        val root = FrameLayout(this)
        wallpaper = wallpaper()
        root.addView(wallpaper, MATCH_PARENT, MATCH_PARENT)
        body = FrameLayout(this).apply { safeArea() }
        root.addView(body, MATCH_PARENT, MATCH_PARENT)
        dial = ClockFace(this).apply { registerFamilyGesture() }
        digital = TextClock(this).apply {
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
        resumeButton = action("") {
            GuardService.active?.restoreProtection()
            refreshProtection()
        }.apply {
            background = surface(yellow, 18)
            setTextColor(ink)
        }
        relatives = column().apply { setPadding(0, dp(16), 0, 0) }
        setContentView(root)
    }

    private fun refreshProtection() {
        val remaining = GuardService.active?.pauseRemaining ?: 0L
        setup.visibility = if (!GuardService.connected && setup.childCount > 0) View.VISIBLE else View.GONE
        resumeButton.visibility = if (remaining > 0) View.VISIBLE else View.GONE
        if (remaining > 0) resumeButton.text = "防误触已暂停  ${pauseClock(remaining)}    立即恢复"
    }

    private fun updateHome() {
        val guarded = availableVideos()
        val chat = getString(R.string.call_target)
        val entries = if (options.getBoolean(SHOW_CHAT, true)) guarded + VideoChoice(chat, "微信")
            else guarded
        val count = entries.size
        val labels = showLabels
        setup.removeAllViews()
        if (guarded.isNotEmpty() || videoPackages(videos).isNotEmpty()) {
            val hint = if (guarded.isEmpty()) "添加应用" else "开启防误触"
            if (labels) setup.addView(action("家人设置   ·   $hint", true) { family() }.apply {
                background = surface(ink, 18)
            }, MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT)
            else setup.addView(iconButton(R.drawable.shield, "家人设置，$hint") { family() }.apply {
                background = surface(ink, 20)
                setColorFilter(android.graphics.Color.WHITE)
                pad(13, 13)
            }, FrameLayout.LayoutParams(dp(58), dp(58), Gravity.CENTER))
        }
        clock = if (analogClock) dial else digital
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
        val showVolume = options.getBoolean(SHOW_VOLUME, false)
        val usableHeight = height - if (showVolume) 86 else 0
        val grid = count >= 4
        val condensed = count > 0 && when (relatives.childCount) {
            3 -> grid || usableHeight < 820 || (showVolume && count < 3)
            2 -> usableHeight < if (grid) 890 else 720
            1 -> grid && usableHeight < 770
            else -> grid && usableHeight < 630
        }
        val many = count >= 7
        val compactClock = condensed || many
        val clockSize = when {
            compactClock -> 68
            usableHeight < 700 -> 84
            else -> 108
        }
        digital.setAutoSizeTextTypeUniformWithConfiguration(36, clockSize, 2, TypedValue.COMPLEX_UNIT_DIP)
        digital.minHeight = dp(if (compactClock) 80 else if (usableHeight < 700) 104 else 134)
        day.minHeight = dp(if (compactClock) 32 else 48)
        val dialSize = when {
            many && relatives.childCount > 0 -> 150
            condensed || (showVolume && relatives.childCount == 3) -> 162
            grid || usableHeight < 700 || many || (showVolume && relatives.childCount == 2) -> 188
            else -> 224
        }
        refreshProtection()
        val width = resources.configuration.screenWidthDp
        val margin = ((width - 460) / 2).coerceAtLeast(20)
        val rows = shortcutRows(count, width)
        val columns = shortcutColumns(count, width)
        val gap = if (many) 8 else if (count >= 3) 10 else 16
        fun strip(position: Int): LinearLayout {
            val group = line().apply { gravity = Gravity.CENTER }
            val missing = columns - rows[position]
            fun centerSpace() {
                if (missing > 0) group.addView(Space(this),
                    LinearLayout.LayoutParams(0, 1, missing / 2f).apply { marginStart = dp(gap * missing) / 2 })
            }
            centerSpace()
            repeat(rows[position]) { col ->
                val app = entries[position * columns + col]
                val fallback = when (app.pkg) {
                    videos.hongguo -> R.drawable.drama
                    chat -> R.drawable.chat
                    else -> R.drawable.play
                }
                val tile = appTile(app.pkg, app.title, fallback, condensed, columns, count)
                if (count == 1) group.addView(tile, dp(196), LinearLayout.LayoutParams.WRAP_CONTENT)
                else group.flex(tile, if (col == 0) 0 else gap)
            }
            centerSpace()
            return group
        }

        // Long lists render only visible rows. Keep the dial and relatives fixed whenever
        // the remaining viewport can still fit a full row, including on short phones.
        val first = appList?.firstVisiblePosition ?: 0
        val offset = appList?.getChildAt(0)?.top ?: 0
        body.removeAllViews()
        appList = null
        for (v in listOf(digital, dial, day, relatives, setup, resumeButton)) {
            (v.parent as? ViewGroup)?.removeView(v)
        }
        volume = if (showVolume) HomeVolume(this) else null
        val header = column().apply {
            volume?.let {
                row(it)
                row(Space(context), 14)
            }
            if (clock === dial) addView(dial, MATCH_PARENT, dp(dialSize)) else row(digital)
            row(day)
        }
        val footer = column().apply {
            row(relatives)
            row(setup, 10)
            row(resumeButton, 10)
        }
        val content = column().apply { pad(margin, 8) }
        val space = View.MeasureSpec.makeMeasureSpec(dp((width - 2 * margin).coerceAtLeast(1)), View.MeasureSpec.EXACTLY)
        val free = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        header.measure(space, free)
        footer.measure(space, free)
        // Leave space for the full clock, system bars and an app row above pinned calls.
        val remaining = dp(height) - footer.measuredHeight - header.measuredHeight
        val pinCalls = showVolume && relatives.childCount > 0 && remaining >= dp(184)
        if (!many) {
            val page = if (pinCalls) column().apply { setPadding(0, 0, 0, dp(4)) } else content
            if (!showVolume) page.row(Space(this), weight = .19f)
            page.row(header)
            page.row(Space(this), 16, 1f)
            for (i in rows.indices) page.row(strip(i), if (i == 0) 0 else gap)
            if (!pinCalls) {
                page.row(footer)
                page.row(Space(this), 12, .16f)
            }
            val scroll = ScrollView(this).apply {
                isFillViewport = true
                isVerticalScrollBarEnabled = false
                addView(page, MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT)
            }
            if (pinCalls) {
                content.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
                content.row(footer)
            }
            body.addView(if (pinCalls) content else scroll, MATCH_PARENT, MATCH_PARENT)
            return
        }
        val list = ListView(this).apply {
            divider = null
            clipToPadding = false
            isVerticalScrollBarEnabled = true
            isScrollbarFadingEnabled = false
            scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY
            setPadding(0, dp(4), 0, dp(4))
            selector = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
        }
        appList = list
        val pinned = remaining >= dp(246)
        if (pinned) content.row(header) else {
            list.addHeaderView(header, null, false)
            if (!pinCalls) list.addFooterView(footer, null, false)
        }
        content.addView(list, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply {
            if (pinned) topMargin = dp(10)
        })
        if (pinned || pinCalls) content.row(footer)
        list.adapter = object : BaseAdapter() {
            override fun getCount() = rows.size
            override fun getItem(position: Int) = position
            override fun getItemId(position: Int) = position.toLong()
            override fun areAllItemsEnabled() = false
            override fun isEnabled(position: Int) = false
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                if (convertView?.tag == position) return convertView
                return strip(position).apply {
                    tag = position
                    pad(0, gap / 2)
                }
            }
        }
        body.addView(content, MATCH_PARENT, MATCH_PARENT)
        if (first > 0) list.setSelectionFromTop(first.coerceAtMost(list.count - 1), offset)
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
        if (GuardService.active?.returnPlayback?.consume(SystemClock.elapsedRealtime()) == true) {
            // Give players time to stop themselves when their activity goes into the background.
            body.postDelayed(pausePlayback, 600)
        }
        GuardService.active?.endPreview()
        changes.start(this)
        CallReturn.onHomeResumed()
        WeChatAssist.cancel()
        ClockAlarms(this).sync()
        CareMonitor.sync(this)
        CareMonitor.resetVideo()
        updateHome()
        refresh.run()
    }

    override fun onPause() {
        body.removeCallbacks(pausePlayback)
        unregisterReceiver(changes)
        setup.removeCallbacks(refresh)
        stopHold()
        super.onPause()
    }

    private fun family() = startActivity(Intent(this, FamilyActivity::class.java))

    private fun appTile(pkg: String, title: String, fallback: Int, condensed: Boolean, columns: Int, count: Int): View {
        val cfg = resources.configuration
        val labels = showLabels
        val narrow = columns >= 3 || count >= 7
        val compact = count >= 3 || condensed || cfg.screenHeightDp < 700 || cfg.screenWidthDp < 359
        val size = dp(when {
            narrow -> denseIconDp(count, cfg.screenWidthDp).coerceAtMost(if (condensed) 56 else 88)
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
        val horizontal = condensed && !narrow
        return (if (horizontal) line() else column()).apply {
            gravity = Gravity.CENTER
            background = surface(0xf5ffffff.toInt(), if (count >= 7) 21 else if (compact) 30 else 36)
            elevation = dp(3).toFloat()
            pad(if (narrow) 4 else 10, if (count >= 7) 9 else if (condensed) 10 else if (compact) 16 else 22)
            contentDescription = "打开$title"
            isFocusable = true
            addView(icon, size, size)
            if (labels) {
                val font = if (narrow) ((cfg.screenWidthDp - 96) / (columns * 4)).coerceIn(14, 23)
                    else if (compact || title.length > 2) 30 else 36
                val name = label(title, font, ink, true).apply {
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    minHeight = dp(if (count >= 7) 24 else if (narrow) 30 else if (compact) 40 else 50)
                    setAutoSizeTextTypeUniformWithConfiguration(12, font, 1, TypedValue.COMPLEX_UNIT_DIP)
                }
                if (horizontal) flex(name, 6) else row(name, if (condensed || count >= 7) 3 else if (compact) 9 else 14)
            }
            setOnClickListener { launch(pkg, title) }
        }
    }

    private fun launch(pkg: String, title: String) {
        val guarded = pkg != getString(R.string.call_target)
        val intent = if (guarded) videoIntent(pkg) else launcherIntent(pkg)
        if (intent == null) {
            alert("暂时找不到$title", "请家人检查这台手机是否已安装" + title + "。")
            return
        }
        if (guarded) {
            val service = GuardService.active
            if (service == null) {
                alert("请家人开启防误触", "请长按首页时钟 3 秒进入家人设置，开启防误触后再看$title。")
                return
            }
            if (service.pauseRemaining == 0L && !service.canIdentifyWarm()) {
                alert("防误触尚未就绪", "请稍后重试。若仍无法打开，请家人在系统无障碍设置里重新开启暖伴长辈防误触。")
                return
            }
        }
        runCatching { startActivity(intent) }.onFailure {
            alert("暂时无法打开$title", "请家人检查应用是否可用。")
        }
    }

    private fun alert(title: String, message: String) {
        messageBox(title, message, "回到首页")
    }
}
