package family.care

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent

/** A single, short-lived request. Never trust an intent extra on the exported launcher. */
internal class ReturnPlayback {
    private var requestedAt: Long? = null

    fun request(now: Long, enabled: Boolean, protectedVideo: Boolean, playing: Boolean) {
        requestedAt = if (enabled && protectedVideo && playing) now else null
    }

    fun consume(now: Long): Boolean {
        val start = requestedAt ?: return false
        requestedAt = null
        return now - start in 0L..2000L
    }
}

internal fun Context.playingOutsideCall(): Boolean = runCatching {
    val audio = getSystemService(AudioManager::class.java)
    audio.mode == AudioManager.MODE_NORMAL && audio.isMusicActive
}.getOrDefault(false)

internal fun HomeActivity.pauseRemainingPlayback() {
    if (!hasWindowFocus() || !options.getBoolean(PAUSE_ON_RETURN, false) || !playingOutsideCall()) return
    val audio = getSystemService(AudioManager::class.java)
    val now = SystemClock.uptimeMillis()
    // Send PAUSE only. A play/pause toggle could restart a player that just stopped.
    runCatching {
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            audio.dispatchMediaKeyEvent(KeyEvent(now, now, action, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
        }
    }
}
