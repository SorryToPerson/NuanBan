package family.care

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.media.AudioManager
import android.media.AudioManager.STREAM_MUSIC
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import kotlin.math.roundToInt

/** Large single-step keys. The meter is deliberately not a slider or mute switch. */
internal class HomeVolume(context: Context) : LinearLayout(context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val speaker = context.icon(R.drawable.sound, ink)
    private val level = Level(context)
    private val quieter = key(false)
    private val louder = key(true)
    private var previous: VolumeLevel? = null

    init {
        gravity = Gravity.CENTER_VERTICAL
        background = context.shape(0xfaffffff.toInt(), 28)
        elevation = context.dp(3).toFloat()
        pad(7, 7)
        val size = context.dp(58)
        addView(quieter, size, size)
        addView(speaker, LayoutParams(context.dp(30), context.dp(30)).apply {
            marginStart = context.dp(12)
        })
        addView(level, LayoutParams(0, context.dp(22), 1f).apply {
            marginStart = context.dp(8)
            marginEnd = context.dp(14)
        })
        addView(louder, size, size)
        sync()
    }

    private fun key(up: Boolean) = context.iconButton(
        if (up) R.drawable.volume_up else R.drawable.volume_down,
        if (up) "调大媒体音量" else "调小媒体音量"
    ) {
        val step = if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        try {
            audio.adjustStreamVolume(STREAM_MUSIC, step, 0)
            sync()
        } catch (_: SecurityException) {
            Toast.makeText(context, "请使用手机侧面的音量键", Toast.LENGTH_SHORT).show()
        }
    }.apply {
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        background = context.surface(if (up) blue else 0xffe5edff.toInt(), 22)
    }

    fun sync() {
        val min = if (Build.VERSION.SDK_INT >= 28) audio.getStreamMinVolume(STREAM_MUSIC) else 0
        val state = VolumeLevel(audio.getStreamVolume(STREAM_MUSIC), min,
            audio.getStreamMaxVolume(STREAM_MUSIC), audio.isVolumeFixed)
        if (previous == state) return
        previous = state
        quieter.isEnabled = state.canLower
        louder.isEnabled = state.canRaise
        quieter.alpha = if (quieter.isEnabled) 1f else .45f
        louder.alpha = if (louder.isEnabled) 1f else .45f
        speaker.setImageResource(if (state.current == 0) R.drawable.volume_muted else R.drawable.sound)
        level.fraction = state.fraction
        level.contentDescription = when {
            state.fixed -> "此设备的媒体音量固定"
            state.current == 0 -> "媒体已静音"
            else -> "媒体音量 ${(state.fraction * 100).roundToInt()}%"
        }
        level.invalidate()
    }

    private class Level(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        var fraction = 0f

        override fun onDraw(canvas: Canvas) {
            val radius = height / 2f
            paint.color = 0xffdbe3f1.toInt()
            canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, paint)
            if (fraction > 0) {
                paint.color = blue
                val end = (width * fraction).coerceAtLeast(radius).coerceAtMost(width.toFloat())
                canvas.drawRoundRect(0f, 0f, end, height.toFloat(), radius, radius, paint)
            }
        }
    }
}

internal data class VolumeLevel(val current: Int, val min: Int, val max: Int, val fixed: Boolean) {
    val canLower get() = !fixed && current > min
    val canRaise get() = !fixed && current < max
    val fraction get() = (current.toFloat() / max.coerceAtLeast(1)).coerceIn(0f, 1f)
}
