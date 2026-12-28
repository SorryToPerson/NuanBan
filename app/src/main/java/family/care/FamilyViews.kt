package family.care

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.widget.*

/** Short, scrollable sheets keep permission details and less common actions off the main list. */
internal fun Activity.panel(title: String, build: LinearLayout.(Dialog) -> Unit) {
    val dialog = Dialog(this)
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val content = column().apply {
        pad(24, 24)
        row(label(title, 22, ink, true))
        build(dialog)
    }
    dialog.setContentView(ScrollView(this).apply { addView(content) })
    dialog.window?.apply {
        setBackgroundDrawable(shape(Color.WHITE, 26))
        setDimAmount(.40f)
        setGravity(Gravity.BOTTOM)
        attributes = attributes.apply { y = dp(16) }
        setLayout(minOf(resources.displayMetrics.widthPixels - dp(24), dp(520)), WRAP_CONTENT)
    }
    dialog.setCanceledOnTouchOutside(true)
    dialog.show()
}

internal fun Activity.messageBox(title: String, body: String, done: String = "知道了") {
    panel(title) { dialog ->
        row(label(body, 16, muted).apply { setLineSpacing(dp(4).toFloat(), 1f) }, 12)
        row(action(done, true) { dialog.dismiss() }, 22)
    }
}

internal fun Context.iconButton(id: Int, hint: String, onClick: () -> Unit) =
    ImageButton(this).apply {
        contentDescription = hint
        background = surface(Color.TRANSPARENT, 24)
        setImageResource(id)
        pad(11, 11)
        setOnClickListener { onClick() }
    }

internal fun Context.group() = column().apply {
    background = shape(Color.WHITE, 21)
    clipToOutline = true
}

internal fun LinearLayout.divider() {
    addView(View(context).apply { setBackgroundColor(0xffedf0f6.toInt()) },
        LinearLayout.LayoutParams(MATCH_PARENT, 1).apply { marginStart = context.dp(53) })
}

internal fun LinearLayout.item(
    id: Int, title: String, value: String = "", toggle: PreferenceSwitch? = null,
    onClick: () -> Unit = {}
): TextView {
    val detail = context.label(value, 14, muted).apply {
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
    }
    val item = context.line().apply {
        minimumHeight = context.dp(54)
        pad(16, 9)
        background = context.surface(Color.TRANSPARENT, 0)
        isFocusable = true
        addView(context.icon(id, blue), context.dp(21), context.dp(21))
        val cfg = resources.configuration
        val stack = toggle == null && cfg.screenWidthDp / cfg.fontScale < 270f
        if (stack) {
            detail.gravity = Gravity.START
            flex(context.column().apply {
                row(context.label(title, 16))
                row(detail, 4)
            }, 14)
        } else {
            flex(context.label(title, 16), 14)
        }
        if (toggle == null) {
            if (!stack) {
                detail.maxWidth = context.dp(99)
                detail.setPaddingRelative(context.dp(6), 0, 0, 0)
                addView(detail)
            }
            addView(context.icon(R.drawable.chevron, 0xff8994a9.toInt()), context.dp(17), context.dp(17))
            setOnClickListener { onClick() }
        } else {
            addView(toggle, context.dp(46), context.dp(27))
            accessibilityDelegate = object : View.AccessibilityDelegate() {
                @Suppress("DEPRECATION") // Boolean checked state also works on API 26.
                override fun onInitializeAccessibilityNodeInfo(
                    host: View, info: android.view.accessibility.AccessibilityNodeInfo
                ) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = Switch::class.java.name
                    info.isCheckable = true
                    info.isChecked = toggle.checked
                    info.contentDescription = title
                }
            }
            setOnClickListener { toggle.flip() }
        }
    }
    if (childCount > 0) divider()
    row(item)
    return detail
}

@SuppressLint("ViewConstructor") // Instantiated in code with a preference key.
internal class PreferenceSwitch(context: Context, private val key: String?, default: Boolean) :
    FrameLayout(context) {
    var afterChange: (Boolean) -> Unit = {}
    var checked = if (key == null) default else context.options.getBoolean(key, default)
        private set
    private val thumb = View(context).apply { background = context.shape(Color.WHITE, 12) }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(thumb, LayoutParams(context.dp(21), context.dp(21), Gravity.CENTER_VERTICAL)
            .apply { marginStart = context.dp(3) })
        render(false)
    }

    fun flip() {
        checked = !checked
        if (key != null) context.options.edit().putBoolean(key, checked).apply()
        render(true)
        afterChange(checked)
    }

    private fun render(animated: Boolean) {
        background = context.shape(if (checked) blue else 0xffb5bfd0.toInt(), 14)
        val end = if (checked) context.dp(19).toFloat() else 0f
        if (animated) thumb.animate().translationX(end).setDuration(150).start()
        else thumb.translationX = end
    }
}

internal fun Context.settingSwitch(key: String, default: Boolean = false) =
    PreferenceSwitch(this, key, default)
