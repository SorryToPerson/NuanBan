package family.care

import android.accessibilityservice.AccessibilityService.GestureResultCallback
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.*
import android.view.WindowManager.LayoutParams
import android.widget.*

/**
 * Two fixed panels and a thin strip cover the video. For the start of a
 * synthetic stroke we remove only the two-pixel strip. Android
 * picks the touch target on DOWN, so the edge can be restored during the stroke.
 * Never make the whole overlay click-through, even for a single frame.
 */
internal class Shield(
    private val service: GuardService,
    private val stillInVideo: () -> Boolean,
    private val home: () -> Unit,
    private val onFailure: () -> Unit
) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val swipe = Swipe(service.dp(service.sensitivity.distance).toFloat())
    private val width = service.resources.displayMetrics.widthPixels
    private val split = (width * 0.46f).toInt()
    private val left = pane()
    private val right = pane()
    private val strip = pane()
    private val stripParams = params(split - 1, 2)
    private var open = false
    private var ready = false
    private var busy = false
    private var closed = false

    @Suppress("RtlHardcoded")
    private fun params(start: Int, size: Int) = LayoutParams(
        size, LayoutParams.MATCH_PARENT, LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or
            LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        x = start
        title = "Care touch guard"
    }

    fun show(canSwipe: Boolean): Boolean = runCatching {
        val rightHand = service.options.getBoolean(HOME_RIGHT, false)
        val homePane = if (rightHand) right else left
        // WindowManager registers windows before their first frames reach the display.
        // Begin with plain touch blockers. Reveal the ready signal only after all three draw.
        var pending = 3
        for (panel in listOf(left, right, strip)) {
            panel.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    panel.viewTreeObserver.removeOnPreDrawListener(this)
                    panel.postOnAnimation {
                        if (!closed && --pending == 0) {
                            homePane.addHome(rightHand, minOf(split, width - split), home)
                            if (canSwipe && service.options.getBoolean(ARROWS, false)) {
                                right.addPageArrows(::requestPage)
                            }
                            ready = true
                        }
                    }
                    return true
                }
            })
        }
        wm.addView(left, params(0, split - 1))
        wm.addView(right, params(split + 1, width - split - 1))
        wm.addView(strip, stripParams)
    }.isSuccess

    private fun pane() = TouchPanel(service, swipe, { !ready || busy || closed }, ::requestPage)

    fun cancelSwipe() = swipe.cancel()

    private fun requestPage(page: Page) {
        if (busy || closed || !stillInVideo() || left.height == 0) return
        val position = IntArray(2)
        left.getLocationOnScreen(position)
        val x = position[0] + split.toFloat()
        val high = position[1] + left.height * .28f
        val low = position[1] + left.height * .72f
        val path = Path().apply {
            moveTo(x, if (page == Page.NEXT) low else high)
            lineTo(x, if (page == Page.NEXT) high else low)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 280))
            .build()
        busy = true
        try {
            wm.removeViewImmediate(strip)
        } catch (_: RuntimeException) {
            onFailure()
            return
        }
        open = true
        // Give WindowManager time to apply the new hit-test region.
        handler.postDelayed({
            if (closed || !stillInVideo()) {
                finishStroke()
                return@postDelayed
            }
            val sent = runCatching {
                service.dispatchGesture(gesture, object : GestureResultCallback() {
                    override fun onCompleted(gesture: GestureDescription) = finishStroke()
                    override fun onCancelled(gesture: GestureDescription) = finishStroke()
                }, handler)
            }.getOrDefault(false)
            if (!sent) finishStroke()
        }, 50)
        handler.postDelayed({ seal() }, 130)
        handler.postDelayed({ finishStroke() }, 900)
    }

    private fun seal() {
        if (!open || closed) return
        open = false
        try {
            wm.addView(strip, stripParams)
        } catch (_: RuntimeException) {
            onFailure()
        }
    }

    private fun finishStroke() {
        if (closed || !busy) return
        handler.removeCallbacksAndMessages(null)
        seal()
        busy = false
    }

    fun close() {
        closed = true
        handler.removeCallbacksAndMessages(null)
        cancelSwipe()
        for (view in listOf(left, right, strip)) {
            runCatching { wm.removeViewImmediate(view) }
        }
    }
}
