package family.care

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.widget.ImageView

/** Measure the transparent margins once per binding, but display the original artwork. */
internal class ShortcutIconSizer {
    private val side = 256
    private val sample = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    private val pixels = IntArray(side * side)

    fun fit(view: ImageView, icon: Drawable, size: Int) {
        val width = icon.intrinsicWidth
        val height = icon.intrinsicHeight
        if (width <= 0 || height <= 0) return

        // Sample in a bounded buffer shared by all shortcuts on this home screen.
        sample.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(sample)
        canvas.scale(side.toFloat() / width, side.toFloat() / height)
        icon.setBounds(0, 0, width, height)
        try {
            icon.draw(canvas)
        } catch (_: RuntimeException) {
            // Hardware-only drawables cannot be sampled on a software canvas.
            return
        }
        sample.getPixels(pixels, 0, side, 0, 0, side, side)
        val bounds = visibleIconBounds(pixels, side) ?: return
        val dx = width.toFloat() / side
        val dy = height.toFloat() / side
        val source = RectF(bounds.left * dx, bounds.top * dy, bounds.right * dx, bounds.bottom * dy)
        val target = RectF(0f, 0f, size.toFloat(), size.toFloat())
        view.scaleType = ImageView.ScaleType.MATRIX
        view.imageMatrix = Matrix().apply { setRectToRect(source, target, Matrix.ScaleToFit.CENTER) }
    }
}

internal data class IconBounds(val left: Int, val top: Int, val right: Int, val bottom: Int)

internal fun visibleIconBounds(pixels: IntArray, side: Int): IconBounds? {
    var left = side
    var top = side
    var right = 0
    var bottom = 0
    for (y in 0 until side) {
        for (x in 0 until side) {
            // Ignore transparent padding, faint shadows and anti-aliased fringes.
            if ((pixels[y * side + x] ushr 24) < 128) continue
            left = minOf(left, x)
            top = minOf(top, y)
            right = maxOf(right, x + 1)
            bottom = maxOf(bottom, y + 1)
        }
    }
    return if (left < right) IconBounds(left, top, right, bottom) else null
}
