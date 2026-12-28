package family.care

internal enum class CallWindow { TARGET, HIDDEN, OTHER }
internal enum class CallAudio { NORMAL, PHONE, CHAT, OTHER }
internal enum class ReturnStep { HIDE, SHOW, HOME, STOP }

/** One outgoing request. Times are elapsed milliseconds since control passed to the call app. */
internal class CallReturnPlan(mode: CallMode, private val automatic: Boolean, private val button: Boolean) {
    private val expected = if (mode == CallMode.PHONE) CallAudio.PHONE else CallAudio.CHAT
    var seenTarget = false
        private set
    private var active = false
    private var attempted = false
    private var quietSince: Long? = null
    private var awaySince: Long? = null
    private var hiddenIdleSince: Long? = null
    private var done = false

    private fun finish(step: ReturnStep): ReturnStep {
        done = true
        return step
    }

    fun next(ms: Long, window: CallWindow, audio: CallAudio): ReturnStep {
        if (done || (!button && (!automatic || attempted))) return finish(ReturnStep.STOP)
        if (!seenTarget && ms > 30_000) return finish(ReturnStep.STOP)
        if (!button && !active && ms > 120_000) return finish(ReturnStep.STOP)
        if (window != CallWindow.HIDDEN || audio != CallAudio.NORMAL) hiddenIdleSince = null
        if (window != CallWindow.TARGET) {
            quietSince = null
            // A proximity sensor, keyguard or permission dialog can hide the call.
            if (window == CallWindow.HIDDEN) {
                awaySince = null
                if (audio == CallAudio.NORMAL) {
                    val since = hiddenIdleSince ?: ms.also { hiddenIdleSince = it }
                    if (ms - since >= 60_000) return finish(ReturnStep.STOP)
                }
                return ReturnStep.HIDE
            }
            if (seenTarget) {
                val since = awaySince ?: ms.also { awaySince = it }
                if (ms - since >= 1_200) return finish(ReturnStep.STOP)
            }
            return ReturnStep.HIDE
        }
        seenTarget = true
        awaySince = null
        // Never infer hang-up just from elapsed time, a ringing tone, or the launcher transition.
        if (audio == expected && ms <= 120_000) active = true
        if (automatic && !attempted && active && audio == CallAudio.NORMAL) {
            val since = quietSince ?: ms.also { quietSince = it }
            if (ms - since >= 2_000) {
                attempted = true
                return ReturnStep.HOME
            }
        } else quietSince = null
        return if (button) ReturnStep.SHOW else ReturnStep.HIDE
    }
}
