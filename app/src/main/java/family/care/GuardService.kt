package family.care

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast

class GuardService : AccessibilityService() {
    companion object {
        internal var active: GuardService? = null
            private set
        val connected get() = active != null
    }

    private val targets by lazy { videoApps }
    private val main = Handler(Looper.getMainLooper())
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
    private val power by lazy { getSystemService(PowerManager::class.java) }
    private var shield: Shield? = null
    private data class Target(val id: Int, val pkg: String, val canSwipe: Boolean)
    private var targetWindow: Target? = null
    private var retries = 0

    override fun onServiceConnected() {
        active = this
        CareMonitor.sync(this)
        refresh()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!connected) return
        retries = 0
        main.removeCallbacks(checkWindow)
        main.post(checkWindow)
    }

    private val checkWindow = Runnable { refresh() }

    @Suppress("DEPRECATION")
    private fun windowPackage(w: AccessibilityWindowInfo): String? {
        // Only read the root package. On API 33+ explicitly turn off prefetching children.
        val root = (if (Build.VERSION.SDK_INT >= 33) w.getRoot(0) else w.root) ?: return null
        return try {
            root.packageName?.toString()
        } finally {
            root.recycle()
        }
    }

    private fun fillsScreen(w: AccessibilityWindowInfo): Boolean {
        val bounds = Rect()
        w.getBoundsInScreen(bounds)
        val metrics = resources.displayMetrics
        return bounds.width() >= metrics.widthPixels * .90f &&
            bounds.height() >= metrics.heightPixels * .78f
    }

    @Suppress("DEPRECATION")
    private fun videoWindow(): Target? {
        if (!power.isInteractive || keyguard.isKeyguardLocked) return null
        val list = runCatching { windows }.getOrNull() ?: return null
        try {
            val w = list.firstOrNull { it.isFocused } ?: return null
            if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION ||
                w.isInPictureInPictureMode ||
                list.any { it.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER }) return null
            val pkg = windowPackage(w) ?: return null
            if (!targets.protects(pkg, options.getBoolean(SHOW_DRAMA, false))) return null
            // A modal may hide the task behind it from the accessibility window list.
            // Guard it passively. Do not cover an adjacent app in split-screen mode.
            if (list.any {
                    it.id != w.id && it.type == AccessibilityWindowInfo.TYPE_APPLICATION &&
                        !it.isInPictureInPictureMode && windowPackage(it) != pkg
                }) return null
            return Target(w.id, pkg, fillsScreen(w))
        } catch (_: IllegalStateException) {
            // Some ROMs invalidate window handles during rotation or an app transition.
            return null
        } finally {
            list.forEach { it.recycle() }
        }
    }

    private fun refresh() {
        if (!connected) return
        main.removeCallbacks(checkWindow)
        val current = videoWindow()
        CareMonitor.video(this, current?.canSwipe == true)
        if (current != targetWindow) {
            removeShield()
            if (current != null) {
                targetWindow = current
                val next = Shield(this, {
                    current.canSwipe && targetWindow == current && videoWindow() == current
                }, ::home, ::shieldFailed)
                shield = next
                if (!next.show(current.canSwipe)) {
                    shieldFailed()
                    return
                }
            }
        }
        // Apps sometimes publish a focus event before exposing the new root.
        if (current != null) main.postDelayed(checkWindow, 1200)
        else if (retries++ < 6) main.postDelayed(checkWindow, if (retries < 4) 150 else 400)
    }

    private fun shieldFailed() {
        removeShield()
        home()
        Toast.makeText(this, "防误触启动失败，请家人检查无障碍设置", Toast.LENGTH_LONG).show()
        disableSelf()
    }

    private fun removeShield() {
        targetWindow = null
        shield?.close()
        shield = null
    }

    private fun home() {
        CareMonitor.resetVideo()
        val intent = Intent(this, HomeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        runCatching { startActivity(intent) }.onFailure { performGlobalAction(GLOBAL_ACTION_HOME) }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        removeShield()
        main.post(checkWindow)
    }

    override fun onInterrupt() {
        shield?.cancelSwipe()
    }

    private fun disconnect() {
        CareMonitor.resetVideo()
        CallReturn.detach(this)
        if (active === this) active = null
        main.removeCallbacksAndMessages(null)
        removeShield()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }
}
