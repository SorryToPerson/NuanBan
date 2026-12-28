package family.care

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout

/** No AccessibilityService, third-party app or network is needed for practice. */
class PracticeActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        edgeToEdge()
        val art = wallpaper()
        var current = if (scene == Scene.AUTUMN) Scene.AUTUMN else Scene.SPRING
        art.setImageResource(current.art)
        val caption = label("上下滑动试试看", 26, ink, true).apply {
            gravity = Gravity.CENTER
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        val helper = label("试滑体验   /   " + sensitivity.title, 15, ink).apply { gravity = Gravity.CENTER }
        var count = 0
        fun turn(direction: Page) {
            current = if (current == Scene.SPRING) Scene.AUTUMN else Scene.SPRING
            art.setImageResource(current.art)
            count++
            caption.text = if (direction == Page.NEXT) "已翻到下一页" else "已翻到上一页"
            helper.text = getString(R.string.page_count, count)
            caption.translationY = dp(if (direction == Page.NEXT) 12 else -12).toFloat()
            caption.animate().translationY(0f).setDuration(180).start()
        }
        val panel = TouchPanel(this, Swipe(dp(sensitivity.distance).toFloat()), { false }, ::turn)
        panel.addView(column().apply {
            row(caption)
            row(helper, 7)
        }, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.TOP).apply {
            topMargin = dp(if (resources.configuration.screenHeightDp < 550) 114 else 139)
        })
        panel.addHome(options.getBoolean(HOME_RIGHT, false), resources.displayMetrics.widthPixels) {
            startActivity(Intent(this, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
        }
        if (options.getBoolean(ARROWS, false)) panel.addPageArrows(::turn)
        panel.addView(action("返回家人设置") { finish() }.apply {
            background = surface(0xfaffffff.toInt(), 18)
            setTextColor(ink)
            pad(24, 12)
        }, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            .apply { bottomMargin = dp(22) })
        setContentView(FrameLayout(this).apply {
            addView(art, MATCH_PARENT, MATCH_PARENT)
            addView(FrameLayout(context).apply {
                safeArea()
                addView(panel, MATCH_PARENT, MATCH_PARENT)
            }, MATCH_PARENT, MATCH_PARENT)
        })
    }
}
