package family.care

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.*
import kotlin.math.roundToInt

internal const val ARROWS = "arrows"
internal const val SHOW_VIDEO = "show_video"
internal const val SHOW_DRAMA = "show_hongguo"
internal const val SHOW_LABELS = "show_action_labels"
internal const val SHOW_CHAT = "show_chat"
internal const val HOME_RIGHT = "home_right"
internal const val SCENE = "scene"
internal val Context.options get() = getSharedPreferences("family", Context.MODE_PRIVATE)
internal val Context.showLabels get() = options.getBoolean(SHOW_LABELS, true)
internal val Context.videoApps: VideoApps
    get() {
        val values = packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA).metaData
        return VideoApps(requireNotNull(values.getString("family.care.videoApp")),
            requireNotNull(values.getString("family.care.dramaApp")))
    }
internal fun Context.launcherIntent(target: String): Intent? =
    packageManager.getLaunchIntentForPackage(target)
        ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

internal enum class Scene(val title: String, val art: Int) {
    SPRING("江南春晓", R.drawable.spring), AUTUMN("小桥秋色", R.drawable.autumn), PLAIN("素色", 0)
}
internal val Context.scene get() = Scene.entries.firstOrNull { it.name == options.getString(SCENE, null) }
    ?: Scene.SPRING

internal val ink = 0xff17243f.toInt()
internal val muted = 0xff5e6b83.toInt()
internal val blue = 0xff3459c5.toInt()
internal val pale = 0xffeef2fc.toInt()
internal val yellow = 0xffffd465.toInt()
internal val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
internal fun Context.dp(size: Int) = (size * resources.displayMetrics.density).roundToInt()
internal fun View.pad(horizontal: Int, vertical: Int) =
    setPadding(context.dp(horizontal), context.dp(vertical), context.dp(horizontal), context.dp(vertical))

internal fun Context.shape(color: Int, radius: Int, outline: Int = 0) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
    if (outline != 0) setStroke(dp(1), outline)
}

internal fun Context.surface(color: Int, corner: Int, outline: Int = 0) =
    RippleDrawable(ColorStateList.valueOf(0x25325599), shape(color, corner, outline),
        shape(Color.WHITE, corner))

internal fun Context.label(value: String, size: Int, color: Int = ink, bold: Boolean = false) =
    TextView(this).apply {
        text = value
        setTextColor(color)
        textSize = size.toFloat()
        if (bold) typeface = Typeface.DEFAULT_BOLD
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
    }

internal fun Context.icon(id: Int, tint: Int? = null) = ImageView(this).apply {
    setImageResource(id)
    if (tint != null) setColorFilter(tint)
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
}

internal fun Context.action(value: String, primary: Boolean = false, onClick: () -> Unit) =
    Button(this).apply {
        text = value
        isAllCaps = false
        textSize = 16f
        typeface = medium
        setTextColor(if (primary) Color.WHITE else blue)
        background = surface(if (primary) blue else pale, 15)
        stateListAnimator = null
        minHeight = dp(50)
        pad(12, 10)
        setOnClickListener { onClick() }
    }

internal fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
internal fun Context.line() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }

internal fun LinearLayout.row(child: View, top: Int = 0, weight: Float = 0f) {
    addView(child, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, weight).apply {
        topMargin = context.dp(top)
    })
}

internal fun LinearLayout.flex(child: View, margin: Int = 0) {
    addView(child, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
        marginStart = context.dp(margin)
    })
}

@Suppress("DEPRECATION")
internal fun View.safeArea(avoidKeyboard: Boolean = false) {
    setOnApplyWindowInsetsListener { v, i ->
        if (Build.VERSION.SDK_INT >= 30) {
            var types = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            // The keyboard already covers the navigation bar. Use their union, not the sum.
            if (avoidKeyboard) types = types or WindowInsets.Type.ime()
            val insets = i.getInsets(types)
            v.setPadding(insets.left, insets.top, insets.right, insets.bottom)
        } else v.setPadding(i.systemWindowInsetLeft, i.systemWindowInsetTop,
            i.systemWindowInsetRight, i.systemWindowInsetBottom)
        i
    }
}

@Suppress("DEPRECATION")
internal fun Activity.edgeToEdge() {
    if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
    else window.decorView.systemUiVisibility = window.decorView.systemUiVisibility or
        View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
    window.statusBarColor = Color.TRANSPARENT
    if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
    if (Build.VERSION.SDK_INT >= 30) window.navigationBarColor = Color.TRANSPARENT
}

internal fun Context.wallpaper() = ImageView(this).apply {
    scaleType = ImageView.ScaleType.CENTER_CROP
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    setBackgroundColor(0xffe3edfa.toInt())
}
