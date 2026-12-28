package family.care

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*

internal const val SENSITIVITY = "sensitivity"
internal enum class Sensitivity(val title: String, val distance: Int, val hint: String) {
    LIGHT("轻滑", 34, "手指移动较短距离就能翻页"),
    NORMAL("标准", 64, "适合大多数人的滑动幅度"),
    FIRM("大幅", 100, "需要滑得更远，减少意外翻页")
}
internal val Context.sensitivity get() =
    Sensitivity.entries.firstOrNull { it.name == options.getString(SENSITIVITY, null) }
        ?: if (options.getBoolean("small_swipes", false)) Sensitivity.LIGHT else Sensitivity.NORMAL

/** Both the offline practice screen and the service use this exact touch classifier. */
@SuppressLint("ViewConstructor") // Programmatic only, dependencies are provided by each host.
internal class TouchPanel(
    context: Context, private val swipe: Swipe, private val busy: () -> Boolean,
    private val page: (Page) -> Unit
) : FrameLayout(context) {
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (event.pointerCount > 1) {
            swipe.cancel()
            return true
        }
        return super.onInterceptTouchEvent(event)
    }

    // Deliberately swallow taps. The separate home and arrow buttons have click actions.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (busy() || event.pointerCount != 1) {
            swipe.cancel()
            return true
        }
        val time = event.eventTime
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> swipe.begin(event.x, event.y, time)
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.historySize) swipe.sample(event.getHistoricalX(i),
                    event.getHistoricalY(i), event.getHistoricalEventTime(i))
                swipe.sample(event.x, event.y, time)
            }
            MotionEvent.ACTION_UP -> swipe.finish(event.x, event.y, time)?.let { page(it) }
            else -> swipe.cancel()
        }
        return true
    }
}

internal fun Context.homeButton(home: () -> Unit): View {
    if (!showLabels) return iconButton(R.drawable.home, "回家", home).apply {
        background = surface(yellow, 22)
        elevation = dp(4).toFloat()
        pad(12, 12)
    }
    val c = this
    return c.action("回家") { home() }.apply {
        background = c.surface(yellow, 22)
        elevation = c.dp(4).toFloat()
        setTextColor(ink)
        typeface = Typeface.DEFAULT_BOLD
        maxLines = 1
        pad(14, 5)
        setAutoSizeTextTypeUniformWithConfiguration(14, 23, 1, TypedValue.COMPLEX_UNIT_DIP)
        setCompoundDrawablesWithIntrinsicBounds(R.drawable.home, 0, 0, 0)
        compoundDrawablePadding = c.dp(7)
    }
}

internal fun FrameLayout.addHome(right: Boolean, space: Int, home: () -> Unit) {
    val c = context
    val back = c.homeButton(home)
    val align = if (right) Gravity.END else Gravity.START
    val w = minOf(space - c.dp(16), c.dp(if (c.showLabels) 124 else 62))
    addView(back, FrameLayout.LayoutParams(w, c.dp(62), Gravity.TOP or align).apply {
        topMargin = c.dp(44)
        if (right) marginEnd = c.dp(14) else marginStart = c.dp(14)
    })
}

internal fun FrameLayout.addPageArrows(turn: (Page) -> Unit) {
    val c = context
    val group = c.column()
    for (page in Page.entries) {
        val arrow = ImageButton(c).apply {
            contentDescription = if (page == Page.PREVIOUS) "上一个视频" else "下一个视频"
            background = c.surface(0xed17243f.toInt(), 24, 0x90ffffff.toInt())
            setImageResource(R.drawable.up)
            if (page == Page.NEXT) rotation = 180f
            setOnClickListener { turn(page) }
        }
        val size = c.dp(if (resources.configuration.screenHeightDp < 480) 56 else 68)
        group.addView(arrow, LinearLayout.LayoutParams(size, size).apply {
            if (page == Page.NEXT) topMargin = c.dp(20)
        })
    }
    val shortRight = resources.configuration.screenHeightDp < 430 &&
        c.options.getBoolean(HOME_RIGHT, false)
    val side = if (shortRight) Gravity.START else Gravity.END
    addView(group, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT,
        Gravity.CENTER_VERTICAL or side).apply { marginStart = c.dp(14); marginEnd = c.dp(14) })
}
