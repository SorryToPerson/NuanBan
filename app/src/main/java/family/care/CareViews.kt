package family.care

import android.app.Activity
import android.app.TimePickerDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.text.InputFilter
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*

internal fun Activity.carePage(heading: String): LinearLayout {
    edgeToEdge()
    val margin = ((resources.configuration.screenWidthDp - 520) / 2).coerceAtLeast(18)
    val content = column().apply {
        setPadding(dp(margin), dp(8), dp(margin), dp(28))
    }
    setContentView(column().apply {
        safeArea(avoidKeyboard = true)
        row(line().apply {
            pad(margin - 12, 5)
            addView(iconButton(R.drawable.back, "返回") { finish() }, dp(48), dp(48))
            flex(label(heading, 21, ink, true), 4)
        })
        addView(ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            // Avoid a pending cursor-only scroll overriding the full field after resize.
            isSmoothScrollingEnabled = false
            addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
                if (bottom - top < oldBottom - oldTop) {
                    (findFocus() as? EditText)?.revealField()
                }
            }
            addView(content, MATCH_PARENT, WRAP_CONTENT)
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
    })
    return content
}

internal fun LinearLayout.note(text: String, top: Int = 10) {
    row(context.label(text, 14, muted).apply {
        pad(4, 0)
        setLineSpacing(context.dp(3).toFloat(), 1f)
    }, top)
}

internal fun LinearLayout.heading(text: String) {
    row(context.label(text, 16, ink, true).apply { pad(4, 0) }, 22)
}

internal fun Context.editField(placeholder: String, limit: Int) = EditText(this).apply {
    hint = placeholder
    contentDescription = placeholder
    setTextColor(ink)
    setHintTextColor(muted)
    textSize = 17f
    setSingleLine()
    background = shape(Color.WHITE, 16)
    minHeight = dp(56)
    filters = arrayOf(InputFilter.LengthFilter(limit))
    pad(16, 10)
    setOnFocusChangeListener { _, focused ->
        if (focused) post { if (hasFocus()) revealField() }
    }
}

private fun EditText.revealField() {
    val bounds = Rect()
    getDrawingRect(bounds)
    bounds.inset(0, -context.dp(16))
    requestRectangleOnScreen(bounds, true)
}

internal fun Activity.askTime(minute: Int, change: (Int) -> Unit) {
    TimePickerDialog(this, { _, hour, min -> change(hour * 60 + min) },
        minute / 60, minute % 60, true).show()
}

internal fun Context.tip(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

internal fun Activity.deleteButton(title: String, confirm: () -> Unit) = action(title) {
    panel("确定要$title？") { dialog ->
        row(action("确认删除") { dialog.dismiss(); confirm() }.apply { setTextColor(0xffae3429.toInt()) }, 18)
        row(action("取消", true) { dialog.dismiss() }, 10)
    }
}.apply {
    gravity = Gravity.CENTER
    setTextColor(0xffae3429.toInt())
    background = surface(Color.TRANSPARENT, 14)
}
