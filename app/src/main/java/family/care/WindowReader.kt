package family.care

import android.accessibilityservice.AccessibilityService
import androidx.annotation.RequiresApi
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions

internal const val WX_VISUAL = "wechat_visual"
internal val Context.useWeChatVision get() =
    Build.VERSION.SDK_INT >= 34 && options.getBoolean(WX_VISUAL, false)

/** Never capture the display. The caller supplies the focused, package-checked window id. */
@RequiresApi(34)
internal class WindowReader(private val service: AccessibilityService) : AutoCloseable {
    private val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    private var closed = false

    override fun close() {
        closed = true
        recognizer.close()
    }

    fun read(id: Int, done: (List<Reading>?, Int) -> Unit) {
        service.takeScreenshotOfWindow(id, service.mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
            override fun onFailure(errorCode: Int) {
                if (!closed) done(null, errorCode)
            }

            override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                val bitmap = result.hardwareBuffer.use { buffer ->
                    if (closed) return
                    runCatching {
                        val wrapped = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace) ?: return@runCatching null
                        try { wrapped.copy(Bitmap.Config.ARGB_8888, false) } finally { wrapped.recycle() }
                    }.getOrNull()
                } ?: return done(null, -1)
                try {
                    val input = InputImage.fromBitmap(bitmap, 0)
                    recognizer.process(input).addOnCompleteListener { task ->
                        val lines = try {
                            if (closed) return@addOnCompleteListener
                            if (!task.isSuccessful) null else task.result.textBlocks.flatMap { block ->
                                block.lines.mapNotNull { line ->
                                    val box = line.boundingBox ?: return@mapNotNull null
                                    Reading(line.text.trim(), box.centerX() * 1000 / bitmap.width,
                                        box.centerY() * 1000 / bitmap.height)
                                }
                            }
                        } finally { bitmap.recycle() }
                        done(lines, if (lines == null) -2 else 0)
                    }
                } catch (_: RuntimeException) {
                    bitmap.recycle()
                    done(null, -3)
                }
            }
        })
    }
}
