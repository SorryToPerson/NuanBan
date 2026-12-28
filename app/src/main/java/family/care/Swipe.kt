package family.care

import kotlin.math.abs

internal enum class Page { PREVIOUS, NEXT }

/** Distances use physical pixels, times use MotionEvent's monotonic clock. */
internal class Swipe(private val minimum: Float) {
    private var tracking = false
    private var startX = 0f
    private var startY = 0f
    private var startTime = 0L
    private var maxHorizontal = 0f
    private var peak = 0f
    private var moving = false

    fun begin(x: Float, y: Float, time: Long) {
        tracking = true
        startX = x
        startY = y
        startTime = time
        maxHorizontal = 0f
        peak = 0f
        moving = false
    }

    fun cancel() { tracking = false }

    fun sample(x: Float, y: Float, time: Long) {
        if (!tracking) return
        val elapsed = time - startTime
        // A long stationary press followed by a drag isn't a page request.
        if (elapsed !in 0..1600 || (!moving && elapsed > 650)) {
            cancel()
            return
        }
        val dy = y - startY
        maxHorizontal = maxOf(maxHorizontal, abs(x - startX))
        if (abs(dy) > minimum * 0.25f) moving = true
        if (abs(peak) > minimum * 0.6f && abs(dy - peak) > minimum * 0.55f &&
            (dy - peak) * peak < 0) {
            cancel()
            return
        }
        if (abs(dy) > abs(peak)) peak = dy
    }

    fun finish(x: Float, y: Float, time: Long): Page? {
        sample(x, y, time)
        if (!tracking) return null
        cancel()
        val dy = y - startY
        if (abs(dy) < minimum || abs(dy) < maxHorizontal * 1.65f) return null
        return if (dy < 0) Page.NEXT else Page.PREVIOUS
    }
}
