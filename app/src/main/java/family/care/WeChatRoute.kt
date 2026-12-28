package family.care

/** One user request, one route. All facts are from the current visible WeChat window. */
internal data class WeChatPage(
    val tabs: Boolean = false, val contacts: Boolean = false, val atTop: Boolean = false,
    val matches: Int = 0, val profile: Boolean = false, val nameMatches: Boolean = false,
    val accountMatches: Boolean = false, val backFromChat: Boolean = false,
    val voice: Boolean = false, val video: Boolean = false,
    val hasTabLabel: Boolean = false,
    val menuVisible: Boolean = false, val canReturnToTop: Boolean = true
)

internal enum class Step { BACK, CONTACTS, TOP, PERSON, MENU, VOICE, VIDEO, CHECKED, WAIT, STOP }

internal class WeChatRoute(
    private val mode: CallMode, private val checkOnly: Boolean, private val verifyAccount: Boolean
) {
    private enum class Stage { OPEN, DIRECTORY, PROFILE, CHOOSE, END }
    private var stage = Stage.OPEN
    private var backs = 0
    private var scrolls = 0
    private var attempts = 0
    private var stableTabs = 0
    private var enteredContacts = false
    private var sawTab = false
    private var sawMenu = false
    private var idleFrames = 0
    private var issue: String? = null
    val reason get() = issue ?: when (stage) {
        Stage.OPEN -> if (sawTab) "W12 未能确认底部导航，请先手动打开微信通讯录"
            else "W11 未识别微信底部的通讯录，请回到微信首页"
        Stage.DIRECTORY -> if (enteredContacts) "W21 " + WeChatNames.missingStar
            else "W13 微信没有切到通讯录，请先手动打开通讯录"
        Stage.PROFILE -> if (sawMenu) "W32 微信资料页的通话按钮不可用"
            else "W31 已选联系人，未识别微信资料页"
        Stage.CHOOSE -> "W41 未找到完整的语音和视频选项"
        Stage.END -> "操作已结束"
    }

    private fun stop(message: String): Step {
        issue = message
        stage = Stage.END
        return Step.STOP
    }

    fun next(page: WeChatPage): Step {
        if (mode == CallMode.PHONE) return stop("通话方式不匹配")
        sawTab = sawTab || page.hasTabLabel
        when (stage) {
            Stage.OPEN -> {
                if (page.contacts) {
                    stage = Stage.DIRECTORY
                    return directory(page)
                }
                if (page.tabs) {
                    stage = Stage.DIRECTORY
                    attempts++
                    return Step.CONTACTS
                }
                if (backs < 2 && page.backFromChat) {
                    backs++
                    return Step.BACK
                }
            }
            Stage.DIRECTORY -> return directory(page)
            Stage.PROFILE -> {
                sawMenu = sawMenu || page.menuVisible
                if (!page.profile || page.tabs) return Step.WAIT
                if (!page.nameMatches) return stop("W33 微信资料与备注不一致，已停止")
                if (verifyAccount && !page.accountMatches) return stop("W34 无法核实微信号，已停止")
                if (checkOnly) {
                    stage = Stage.END
                    return Step.CHECKED
                }
                stage = Stage.CHOOSE
                return Step.MENU
            }
            Stage.CHOOSE -> {
                if (page.tabs || (page.profile && (!page.nameMatches ||
                        (verifyAccount && !page.accountMatches)))) return stop("微信页面已变化，已停止")
                if (page.voice && page.video) {
                    stage = Stage.END
                    return if (mode == CallMode.VOICE) Step.VOICE else Step.VIDEO
                }
            }
            Stage.END -> return Step.STOP
        }
        return Step.WAIT
    }

    private fun directory(page: WeChatPage): Step {
        if (!page.contacts) {
            idleFrames = 0
            // Only retry the tab itself, and only while the same navigation remains visible.
            stableTabs = if (page.tabs) stableTabs + 1 else 0
            if (!enteredContacts && attempts == 1 && stableTabs >= 3) {
                attempts++
                return Step.CONTACTS
            }
            return Step.WAIT
        }
        enteredContacts = true
        if (page.matches > 1) return stop("W22 备注重复，请给亲人设置独有的备注")
        if (page.matches == 1) {
            stage = Stage.PROFILE
            return Step.PERSON
        }
        if (!page.atTop && page.canReturnToTop && scrolls < 5) {
            idleFrames = 0
            scrolls++
            return Step.TOP
        }
        // Give the first page time to populate. Never advance into the alphabetical list.
        if (++idleFrames >= 4) return stop(reason)
        return Step.WAIT
    }
}
