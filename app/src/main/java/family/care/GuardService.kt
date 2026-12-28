package family.care

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast

class GuardService : AccessibilityService() {
    companion object {
        internal var active: GuardService? = null
            private set
        val connected get() = active != null
    }

    private val session = GuardSession()
    internal val returnPlayback = ReturnPlayback()
    private var packages = emptySet<String>()
    internal val pauseRemaining get() = session.remaining(SystemClock.elapsedRealtime())
    private val resumeGuard = Runnable { restoreProtection() }
    private val changes = VideoChanges { updatePackages(videoPackages()) }
    private val wake = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Handler time excludes deep sleep. Always recheck the elapsed deadline on wake.
            if (pauseRemaining == 0L) restoreProtection() else scheduleRestore()
        }
    }
    private val expireTrial = Runnable { endPreview() }
    private var trialVisible = false
    private val main = Handler(Looper.getMainLooper())
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
    private val power by lazy { getSystemService(PowerManager::class.java) }
    private var shield: Shield? = null
    private data class Target(val id: Int, val pkg: String, val canSwipe: Boolean)
    private var targetWindow: Target? = null
    private var retries = 0

    override fun onServiceConnected() {
        if (active !== this) {
            changes.start(this)
            registerReceiver(wake, IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            })
        }
        active = this
        packages = videoPackages().toSet()
        CareMonitor.sync(this)
        refresh()
    }

    internal fun updatePackages(next: List<String>) {
        val targets = next.toSet()
        if (packages == targets) return
        packages = targets
        refresh()
    }

    internal fun pauseProtection() {
        endPreview()
        session.pause(SystemClock.elapsedRealtime())
        scheduleRestore()
        refresh()
    }

    private fun scheduleRestore() {
        main.removeCallbacks(resumeGuard)
        main.postDelayed(resumeGuard, pauseRemaining)
    }

    internal fun restoreProtection() {
        main.removeCallbacks(resumeGuard)
        session.resume()
        retries = 0
        refresh()
    }

    internal fun beginPreview(pkg: String): Boolean {
        if (pauseRemaining > 0 || pkg in packages || !videoApps.allowed(pkg) || !canIdentifyWarm()) return false
        endPreview()
        session.preview(pkg, SystemClock.elapsedRealtime())
        main.postDelayed(expireTrial, 15_000L)
        return true
    }

    internal fun endPreview(): Boolean {
        if (session.trial == null) return false
        main.removeCallbacks(expireTrial)
        val shown = trialVisible
        trialVisible = false
        session.preview(null, SystemClock.elapsedRealtime())
        refresh()
        return shown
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

    // During an APK update the OS can report a bound service before window access works.
    // Only start protected playback if the service can identify the current Warm screen.
    @Suppress("DEPRECATION")
    internal fun canIdentifyWarm(): Boolean {
        val list = runCatching { windows }.getOrNull() ?: return false
        return try {
            list.any { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && windowPackage(it) == packageName }
        } catch (_: IllegalStateException) {
            false
        } finally {
            list.forEach { it.recycle() }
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
            if (!session.protects(pkg, packages, SystemClock.elapsedRealtime())) return null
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
        if (session.trial != null) {
            if (current?.pkg == session.trial) {
                main.removeCallbacks(expireTrial)
                trialVisible = true
            } else if (targetWindow?.pkg == session.trial) {
                // Allow short gaps between windows of the same player.
                main.postDelayed(expireTrial, 2500)
            }
        }
        CareMonitor.video(this, current?.canSwipe == true && current.pkg in packages)
        if (current != targetWindow) {
            removeShield()
            if (current != null) {
                targetWindow = current
                val next = Shield(this, {
                    current.canSwipe && targetWindow == current && videoWindow() == current
                }, { home(fromButton = true) }, ::shieldFailed)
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

    private fun home(fromButton: Boolean = false) {
        CareMonitor.resetVideo()
        val enabled = fromButton && options.getBoolean(PAUSE_ON_RETURN, false)
        val current = targetWindow
        val fromVideo = enabled && session.trial == null && current != null &&
            current.canSwipe && current.pkg in packages && videoWindow() == current
        returnPlayback.request(SystemClock.elapsedRealtime(), enabled, fromVideo,
            fromVideo && playingOutsideCall())
        if (session.trial != null && targetWindow?.pkg == session.trial) {
            val picker = Intent(this, VideoPickerActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (runCatching { startActivity(picker) }.isSuccess) return
        }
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
        if (active === this) {
            unregisterReceiver(changes)
            unregisterReceiver(wake)
            active = null
        }
        session.resume()
        session.preview(null, SystemClock.elapsedRealtime())
        trialVisible = false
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
