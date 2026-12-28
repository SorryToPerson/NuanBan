package family.care

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.telecom.TelecomManager
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.accessibility.AccessibilityWindowInfo
import java.lang.ref.WeakReference

internal const val AUTO_RETURN = "call_auto_return"
internal const val CALL_HOME = "call_home_button"

/** The session contains no contact data. It outlives WeChat navigation, never its screenshot reader. */
internal object CallReturn {
    // The main looper owns the scheduled callback. Do not retain a service between sessions.
    private var scheduled = WeakReference<Session>(null)
    private val current get() = scheduled.get()

    fun begin(mode: CallMode) {
        stop()
        val service = if (mode == CallMode.PHONE) GuardService.active ?: WeChatAssist.active
            else WeChatAssist.active
        if (service == null) return
        val auto = service.options.getBoolean(AUTO_RETURN, true)
        val button = service.options.getBoolean(CALL_HOME, true)
        if (!auto && !button) return
        val session = Session(service, mode, auto, button)
        scheduled = WeakReference(session)
        session.handler.postDelayed(session, 500)
    }

    fun detach(service: AccessibilityService) {
        if (current?.service === service) stop()
    }

    fun onHomeResumed() {
        // ACTION_CALL can resume Home briefly while Android hands off to the in-call UI.
        if (current?.hasReachedTarget == true) stop()
    }

    private fun stop() {
        val old = current ?: return
        scheduled.clear()
        old.handler.removeCallbacks(old)
        old.hide()
    }

    private class Session(
        val service: AccessibilityService, mode: CallMode, automatic: Boolean, button: Boolean
    ) : Runnable {
        val handler = Handler(Looper.getMainLooper())
        private val started = SystemClock.elapsedRealtime()
        private val plan = CallReturnPlan(mode, automatic, button)
        val hasReachedTarget get() = plan.seenTarget
        private val wm = service.getSystemService(WindowManager::class.java)
        private val audio = service.getSystemService(AudioManager::class.java)
        private val power = service.getSystemService(PowerManager::class.java)
        private val keyguard = service.getSystemService(KeyguardManager::class.java)
        private val targets = if (mode == CallMode.PHONE) {
            // Some phones use a separate system UI for an active carrier call.
            val dialer = runCatching { service.getSystemService(TelecomManager::class.java)
                ?.defaultDialerPackage }.getOrNull()
            setOfNotNull(dialer, "com.android.incallui", "com.android.dialer")
        } else setOf(service.getString(R.string.call_target))
        private var overlay: View? = null

        @Suppress("DEPRECATION")
        private fun foreground(): CallWindow {
            if (!power.isInteractive || keyguard.isKeyguardLocked) return CallWindow.HIDDEN
            val windows = service.windows
            try {
                val top = windows.firstOrNull { it.isFocused } ?: return CallWindow.HIDDEN
                if (top.type != AccessibilityWindowInfo.TYPE_APPLICATION || top.isInPictureInPictureMode ||
                    windows.any { it.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER })
                    return CallWindow.HIDDEN
                val root = (if (Build.VERSION.SDK_INT >= 33) top.getRoot(0) else top.root)
                    ?: return CallWindow.HIDDEN
                return try {
                    if (root.packageName?.toString() in targets) CallWindow.TARGET else CallWindow.OTHER
                } finally { root.recycle() }
            } finally { windows.forEach { it.recycle() } }
        }

        private fun state() = when (audio.mode) {
            AudioManager.MODE_NORMAL -> CallAudio.NORMAL
            AudioManager.MODE_IN_CALL, AudioManager.MODE_CALL_REDIRECT -> CallAudio.PHONE
            AudioManager.MODE_IN_COMMUNICATION, AudioManager.MODE_COMMUNICATION_REDIRECT -> CallAudio.CHAT
            else -> CallAudio.OTHER
        }

        override fun run() {
            if (current !== this) return
            val window = runCatching { foreground() }.getOrDefault(CallWindow.HIDDEN)
            val ms = SystemClock.elapsedRealtime() - started
            val audioState = runCatching { state() }.getOrDefault(CallAudio.OTHER)
            when (plan.next(ms, window, audioState)) {
                ReturnStep.STOP -> return stop()
                ReturnStep.HOME -> home()
                ReturnStep.SHOW -> show()
                ReturnStep.HIDE -> hide()
            }
            if (current === this) handler.postDelayed(this, if (window == CallWindow.HIDDEN) 1_000 else 500)
        }

        private fun home() {
            if (current !== this) return
            // Some vendors silently block background launches. Keep manual return until Home resumes.
            runCatching {
                service.startActivity(Intent(service, HomeActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            }.onFailure { service.tip("请按手机主屏幕键返回") }
        }

        private fun show() {
            if (overlay != null) return
            val width = if (service.showLabels) 118 else 60
            val params = LayoutParams(service.dp(width), service.dp(60), LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or (if (service.options.getBoolean(HOME_RIGHT, false))
                    Gravity.END else Gravity.START)
                x = service.dp(12)
                y = service.dp(88)
                title = "Care call home"
            }
            val view = service.homeButton(::home)
            runCatching { wm.addView(view, params) }.onSuccess { overlay = view }
        }

        fun hide() {
            val view = overlay ?: return
            overlay = null
            runCatching { wm.removeViewImmediate(view) }
        }
    }
}
