package family.care

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import java.util.Calendar
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

internal const val ANALOG_CLOCK = "analog_clock"
internal val Context.analogClock get() = options.getBoolean(ANALOG_CLOCK, false)

internal fun hourDegrees(hour: Int, minute: Int) = (hour % 12) * 30f + minute * .5f
internal fun minuteDegrees(minute: Int) = minute * 6f

/** A quiet, high-contrast, two-hand dial. Home already ticks for the date and reminders. */
internal class ClockFace(context: Context) : View(context) {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
    }
    private var hour = -1
    private var minute = -1

    init { updateTime() }

    fun updateTime() {
        val time = Calendar.getInstance()
        val h = time.get(Calendar.HOUR_OF_DAY)
        val m = time.get(Calendar.MINUTE)
        if (h == hour && m == minute) return
        hour = h
        minute = m
        contentDescription = String.format(Locale.CHINA, "现在是%d点%02d分", h, m)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val scale = minOf(width, height) / 210f
        canvas.save()
        canvas.translate(width / 2f, height / 2f)
        canvas.scale(scale, scale)
        pen.color = 0x19112445
        canvas.drawCircle(0f, 2f, 102f, pen)
        pen.color = Color.WHITE
        canvas.drawCircle(0f, 0f, 102f, pen)
        pen.color = ink
        canvas.drawCircle(0f, 0f, 99f, pen)
        pen.color = 0xfffffefa.toInt()
        canvas.drawCircle(0f, 0f, 95f, pen)
        pen.textSize = 22f
        val baseline = -(pen.ascent() + pen.descent()) / 2
        for (tick in 0 until 60) {
            val angle = tick * Math.PI / 30
            val x = sin(angle).toFloat()
            val y = -cos(angle).toFloat()
            val major = tick % 5 == 0
            pen.color = if (major) ink else 0xff8291a5.toInt()
            pen.strokeWidth = if (major) 3.4f else 1.35f
            val inner = if (major) 84f else 88f
            canvas.drawLine(x * inner, y * inner, x * 91, y * 91, pen)
            if (major) canvas.drawText(if (tick == 0) "12" else (tick / 5).toString(),
                x * 69, y * 69 + baseline, pen)
        }
        // Stop inside the ring of numbers so the hands never hide a numeral.
        hand(canvas, hourDegrees(hour, minute), 39f, 8.6f, ink)
        hand(canvas, minuteDegrees(minute), 55f, 5.4f, 0xffc43520.toInt())
        pen.color = ink
        canvas.drawCircle(0f, 0f, 7f, pen)
        pen.color = Color.WHITE
        canvas.drawCircle(0f, 0f, 2.8f, pen)
        canvas.restore()
    }

    private fun hand(canvas: Canvas, degrees: Float, length: Float, width: Float, color: Int) {
        canvas.save()
        canvas.rotate(degrees)
        pen.color = color
        pen.strokeWidth = width
        canvas.drawLine(0f, 7f, 0f, -length, pen)
        canvas.restore()
    }
}
