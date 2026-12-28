package family.care

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.ActivityManager
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.media.AudioManager
import android.os.*
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Only an in-process request from a call button or contact check starts a short session. */
class WeChatAssist : AccessibilityService() {
    companion object {
        internal var active: WeChatAssist? = null
            private set
        internal val connected get() = active != null
        internal fun prepare(person: Person, mode: CallMode, checkOnly: Boolean, taskId: Int) =
            active?.start(person, mode, checkOnly, taskId) == true
        internal fun cancel() {
            active?.finish("W05 已返回暖伴，本次操作取消", false)
        }
    }

    private class Request(val person: Person, val mode: CallMode, val checkOnly: Boolean,
                          val taskId: Int, visual: Boolean) {
        val route = WeChatRoute(mode, checkOnly, person.account.isNotEmpty())
        val vision = if (visual) VisualRoute(person, mode, checkOnly) else null
        val started = SystemClock.elapsedRealtime()
        val until = started + if (visual) 22_000 else 14_000
        val title = if (checkOnly) "检查" else mode.label
        var opened = false
        var navigating = false
        var requestedTab = false
        var startup = "W01 还没有可用的微信窗口"
    }

    private val main = Handler(Looper.getMainLooper())
    private val target by lazy { getString(R.string.call_target) }
    private var current: Request? = null
    private var reader: WindowReader? = null

    override fun onServiceConnected() { active = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = finish("W06 通话助手被系统中断", false)
    override fun onUnbind(intent: android.content.Intent?): Boolean {
        release()
        return super.onUnbind(intent)
    }
    override fun onDestroy() {
        release()
        super.onDestroy()
    }

    private fun release() {
        CallReturn.detach(this)
        finish("W07 通话助手已断开，请重新开启", false)
        if (active === this) active = null
    }

    private fun start(person: Person, mode: CallMode, checkOnly: Boolean, taskId: Int): Boolean {
        if (current != null || mode == CallMode.PHONE || !WeChatNames.valid(person.remark) ||
            !people().contains(person) || mode !in person.routes(callModes)) return false
        val request = Request(person, mode, checkOnly, taskId, useWeChatVision)
        current = request
        main.postDelayed({
            if (current === request) routeFailed(request)
        }, request.until - request.started)
        record(request, "W00 已请求打开微信，尚未收到结果")
        later(if (request.vision != null) 950 else 250)
        return true
    }

    private fun record(request: Request, message: String) {
        val time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))
        options.edit().putString("wx_result_${request.person.slot}", "$time  ${request.title} · $message").apply()
    }

    private fun finish(message: String, notify: Boolean = true) {
        val request = current ?: return
        main.removeCallbacksAndMessages(null)
        current = null
        if (Build.VERSION.SDK_INT >= 34) reader?.close()
        reader = null
        if (request.person in people()) record(request, message)
        if (notify) tip(message)
    }

    private fun sent(request: Request) {
        finish("已点选通话按钮，请以微信显示为准", false)
        if (!request.checkOnly) CallReturn.begin(request.mode)
    }

    private fun routeFailed(request: Request) {
        if (!request.opened) return finish(request.startup)
        val message = request.vision?.reason ?: request.route.reason
        finish(message, false)
        // Restore the exact initiating screen. Never send Back through unrelated windows.
        val stillInWeChat = runCatching {
            if (Build.VERSION.SDK_INT >= 33) clearCache()
            val root = rootInActiveWindow
            val window = root?.window
            root != null && target.contentEquals(root.packageName) && window?.isFocused == true &&
                window.type == AccessibilityWindowInfo.TYPE_APPLICATION && !window.isInPictureInPictureMode &&
                windows.none { it.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER } &&
                getSystemService(PowerManager::class.java).isInteractive &&
                !getSystemService(KeyguardManager::class.java).isKeyguardLocked &&
                getSystemService(AudioManager::class.java).mode == AudioManager.MODE_NORMAL
        }.getOrDefault(false)
        if (!stillInWeChat) return
        val restored = runCatching {
            val origin = getSystemService(ActivityManager::class.java).appTasks.firstOrNull {
                val info = it.taskInfo
                @Suppress("DEPRECATION")
                (if (Build.VERSION.SDK_INT >= 29) info.taskId else info.id) == request.taskId
            }
            origin?.moveToFront()
            origin != null
        }.getOrDefault(false)
        if (!restored) runCatching {
            val intent = if (request.checkOnly) Intent(this, CareActivity::class.java)
                .putExtra("feature", Feature.CALL.name) else Intent(this, HomeActivity::class.java)
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
        tip(message.substringAfter(' '))
    }

    private fun later(delay: Long) {
        main.postDelayed(::tick, delay)
    }

    private fun tick() {
        val request = current ?: return
        if (SystemClock.elapsedRealtime() >= request.until) {
            return routeFailed(request)
        }
        if (!getSystemService(PowerManager::class.java).isInteractive ||
            getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
            return finish("W08 屏幕已锁定，操作停止")
        }
        if (getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL) {
            return finish("W09 手机处于通话或音频占用状态")
        }
        if (request.mode !in request.person.routes(callModes) || request.person !in people()) {
            return finish("通话设置已更改，操作停止")
        }
        try {
            advance(request)
        } catch (_: RuntimeException) {
            finish("W10 微信界面暂时不可用，请稍后再试")
        }
    }

    private fun advance(request: Request) {
        if (Build.VERSION.SDK_INT >= 33) clearCache()
        val root = rootInActiveWindow ?: return later(220)
        if (!target.contentEquals(root.packageName)) {
            // The launcher, a system splash or a vendor transition can still be foreground.
            // Do not inspect or act on it. Once navigation starts, switching apps cancels.
            if (request.navigating) return finish("W04 操作中已离开微信，已停止", false)
            request.startup = "W02 启动时未等到微信前台窗口，请检查应用锁或分身"
            if (SystemClock.elapsedRealtime() - request.started >= 7_000) return finish(request.startup)
            return later(220)
        }
        val window = root.window
        if (window == null || !window.isFocused) {
            request.startup = "W03 微信窗口还未获得焦点，请关闭遮挡窗口"
            return later(200)
        }
        if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION || window.isInPictureInPictureMode ||
            windows.any { it.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER }) {
            return finish("W14 请在全屏微信中操作")
        }
        request.opened = true
        if (request.vision != null && Build.VERSION.SDK_INT >= 34) {
            if (!useWeChatVision) return finish("V02 本机画面识别已关闭")
            return readWeChat(request, window)
        }
        val screen = WeChatScreen(root, target, request.person)
        val step = request.route.next(screen.page)
        if (screen.page.contacts || screen.page.tabs || step == Step.BACK) request.navigating = true
        when (step) {
            Step.WAIT -> later(350)
            Step.STOP -> routeFailed(request)
            Step.CHECKED -> finish("已核对亲人资料，未拨出。请检查头像是否正确")
            else -> operate(request, root, screen, step)
        }
    }

    @androidx.annotation.RequiresApi(34)
    private fun readWeChat(request: Request, window: AccessibilityWindowInfo) {
        val vision = request.vision ?: return
        val id = window.id
        val bounds = Rect().also(window::getBoundsInScreen)
        if (bounds.isEmpty) return later(350)
        val engine = reader ?: WindowReader(this).also { reader = it }
        engine.read(id) { lines, error ->
            if (current !== request) return@read
            if (error == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) return@read later(680)
            if (error == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW)
                return@read finish("V03 微信限制读取当前窗口，已停止")
            if (lines == null) return@read finish("V04 当前窗口无法识别，请检查服务（$error）")
            try {
                if (SystemClock.elapsedRealtime() >= request.until || !useWeChatVision ||
                    request.mode !in request.person.routes(callModes) || request.person !in people() ||
                    !getSystemService(PowerManager::class.java).isInteractive ||
                    getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
                    getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL)
                    return@read finish("V05 手机状态改变，已停止")
                clearCache()
                val root = rootInActiveWindow
                val now = root?.window
                if (root == null || !target.contentEquals(root.packageName) ||
                    now == null || !now.isFocused || now.type != AccessibilityWindowInfo.TYPE_APPLICATION ||
                    now.isInPictureInPictureMode ||
                    windows.any { it.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER })
                    return@read finish("V06 微信窗口已切换，已停止")
                // Ignore the frame captured while a WeChat window was animating. Never act on it.
                if (root.windowId != id || Rect().also(now::getBoundsInScreen) != bounds)
                    return@read later(680)
                val selected = vision.next(lines)
                when (selected.step) {
                    VisualStep.WAIT -> later(640)
                    VisualStep.STOP -> routeFailed(request)
                    VisualStep.BACK -> {
                        request.navigating = true
                        if (performGlobalAction(GLOBAL_ACTION_BACK)) later(900)
                        else finish("V13 请先返回微信通讯录")
                    }
                    VisualStep.VERIFIED -> finish("亲人资料和通话菜单已核对，未拨出。请点取消")
                    else -> {
                        if (request.checkOnly && selected.step == VisualStep.CHOOSE)
                            return@read finish("检查结束，未拨出")
                        val pos = selected.point ?: return@read finish("V07 未找到按钮，已停止")
                        if (pos.x !in 1..999 || pos.y !in 1..999) return@read finish("V07 位置无效")
                        val tap = Path().apply {
                            moveTo(bounds.left + bounds.width() * pos.x / 1000f,
                                bounds.top + bounds.height() * pos.y / 1000f)
                        }
                        val gesture = GestureDescription.Builder()
                            .addStroke(GestureDescription.StrokeDescription(tap, 0, 75)).build()
                        request.navigating = true
                        if (!dispatchGesture(gesture, null, null)) return@read finish("V08 微信无法操作")
                        if (selected.step == VisualStep.CHOOSE)
                            sent(request)
                        else later(870)
                    }
                }
            } catch (_: RuntimeException) {
                finish("V09 本机识别中断，已停止")
            }
        }
    }

    private fun operate(request: Request, root: AccessibilityNodeInfo, screen: WeChatScreen, step: Step) {
        val action = screen.action(step)
        val retryTab = step == Step.CONTACTS && request.requestedTab
        if (step == Step.CONTACTS) request.requestedTab = true
        val rect = if (step == Step.CONTACTS && (retryTab || action == null))
            screen.navigationTarget() else null
        val front = rootInActiveWindow
        if (SystemClock.elapsedRealtime() >= request.until || front == null ||
            !target.contentEquals(front.packageName) || front.windowId != root.windowId ||
            front.window?.isFocused != true) {
            return finish("W15 微信窗口已变化，操作停止")
        }
        if (rect != null) {
            val point = Path().apply { moveTo(rect.exactCenterX(), rect.exactCenterY()) }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(point, 0, 80)).build()
            if (!dispatchGesture(gesture, null, null)) return finish("W16 无法轻点微信通讯录")
            return later(850)
        }
        if (action == null || !action.refresh() || !action.isVisibleToUser || !action.isEnabled ||
            !target.contentEquals(action.packageName) || action.windowId != front.windowId) {
            return finish("W17 微信控件已变化，操作停止")
        }
        val command = when (step) {
            Step.TOP -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            else -> AccessibilityNodeInfo.ACTION_CLICK
        }
        if (!action.performAction(command)) {
            if (step == Step.CONTACTS && !retryTab) return later(450)
            return finish(when (step) {
                Step.CONTACTS -> "W16 无法切换微信通讯录"
                Step.TOP -> "W23 无法滚动通讯录，请手动回到顶部"
                Step.PERSON -> "W24 无法打开亲人资料"
                Step.MENU -> "W35 无法打开音视频通话菜单"
                Step.BACK -> "W18 请先返回微信首页"
                else -> "W42 微信未响应通话操作，已停止"
            })
        }
        if (step == Step.VOICE || step == Step.VIDEO) {
            sent(request)
        } else {
            later(if (step == Step.BACK || step == Step.CONTACTS) 740 else 550)
        }
    }
}
