package family.care

import kotlin.math.abs

/** Centers in thousandths of the current WeChat window. A frame only lives for one decision. */
internal data class Reading(val text: String, val x: Int, val y: Int)
internal enum class VisualStep { WAIT, BACK, TAB, PERSON, MENU, CHOOSE, VERIFIED, STOP }
internal data class Selection(val step: VisualStep, val point: Reading? = null)

/** No coordinates are saved. Never use a partial contact name, or guess a missing menu item. */
internal class VisualRoute(private val person: Person, private val mode: CallMode, private val check: Boolean) {
    private enum class Stage { START, CONTACTS, PROFILE, MENU, DONE }
    private var stage = Stage.START
    private var tabTries = 0
    private var leftProfile = false
    private var misses = 0
    private var pending: List<Reading>? = null
    var reason = "V11 未识别微信底部导航，请回到微信聊天列表"
        private set

    private fun stop(message: String): Selection {
        reason = message
        stage = Stage.DONE
        return Selection(VisualStep.STOP)
    }

    private fun waitFor(message: String): Selection {
        reason = message
        return Selection(VisualStep.WAIT)
    }

    private fun moved(a: Reading, b: Reading) = abs(a.x - b.x) > 12 || abs(a.y - b.y) > 12

    fun next(lines: List<Reading>): Selection {
        if (stage == Stage.DONE || mode == CallMode.PHONE || !WeChatNames.valid(person.remark))
            return stop("V01 本次检查或通话已停止")
        fun hits(text: String) = lines.filter { it.text == text }
        fun bottom(text: String, lo: Int, hi: Int) = hits(text).singleOrNull {
            it.y > 815 && it.x in lo..hi
        }
        val peers = listOfNotNull(bottom("微信", 0, 250), bottom("发现", 505, 745), bottom("我", 756, 1000))
        // The inactive tab may lose the middle glyph. Only accept this in a complete, aligned bar.
        val tab = bottom("通讯录", 256, 493) ?: lines.singleOrNull { row ->
            peers.size == 3 && row.x in 315..435 && row.y > 815 && row.text.length == 3 &&
                row.text.first() == '通' && row.text.last() == '录' &&
                peers.all { abs(it.y - row.y) < 23 }
        }
        val navigation = tab != null && peers.count { abs(it.y - tab.y) < 36 } >= 2
        val title = hits("通讯录").any { it.y < 195 }
        val star = lines.singleOrNull {
            (it.text == "星标朋友" || it.text == "星标好友") && it.x < 450 && it.y > 90
        }
        // The title and bottom bar suffice to report a missing section. A row still requires its header.
        val directory = navigation && title
        // WeChat places an outlined icon directly before both profile actions.
        fun profileAction(label: String) = lines.singleOrNull {
            val value = it.text.replace(" ", "")
            it.x in 335..665 && value.endsWith(label) && value.length <= label.length + 2
        }
        val message = profileAction("发消息")
        val menu = profileAction("音视频通话")
        val profile = !navigation && message != null && menu != null && message.y < menu.y
        val name = person.remark
        val verifiedId = person.account.isNotEmpty() &&
            lines.any { WeChatNames.matchesAccount(it.text.replace(" ", ""), person.account) && it.y < 460 }
        // The profile may place a small gender icon immediately after the remark.
        // If OCR merges an unknown symbol, require the independently verified full account.
        val verifiedName = lines.count {
            if (it.y >= 335 || !it.text.startsWith(name)) false else {
                val suffix = it.text.substring(name.length).trim()
                suffix.isEmpty() || suffix in setOf("♀", "♂", "☆", "★") ||
                    (verifiedId && suffix.length <= 2 && it.x in 180..760)
            }
        } == 1
        if (stage == Stage.START && profile) {
            // WeChat can restore the previous relative's profile. Start again from the list.
            if (leftProfile) return waitFor("V13 请先返回微信通讯录")
            leftProfile = true
            return Selection(VisualStep.BACK)
        }
        if (stage == Stage.START || stage == Stage.CONTACTS) {
            if (!directory) {
                misses = 0
                if (navigation && tabTries < 2) {
                    tabTries++
                    stage = Stage.CONTACTS
                    return Selection(VisualStep.TAB, tab)
                }
                return waitFor(if (tabTries == 0) "V11 未识别微信底部导航，请回到微信聊天列表"
                    else "V12 未认出通讯录，请手动打开微信通讯录顶部")
            }
            stage = Stage.CONTACTS
            tabTries = 2
            val people = hits(name).filter { it.y > 90 && it.y < tab!!.y - 35 }
            if (people.size > 1) return stop("V22 发现重名，请改成唯一备注")
            val row = people.singleOrNull()
            if (star == null || row == null || row.y <= star.y || lines.any {
                    it.x < 210 && it.y in (star.y + 1) until row.y && WeChatNames.section(it.text)
                }) {
                val message = "V21 " + WeChatNames.missingStar
                return if (++misses >= 3) stop(message) else waitFor(message)
            }
            if (row.x !in 90..730)
                return stop("V23 未能确认星标亲人所在行")
            stage = Stage.PROFILE
            return Selection(VisualStep.PERSON, row)
        }
        if (stage == Stage.PROFILE) {
            if (!profile) return waitFor("V31 未认出亲人资料页的音视频通话按钮")
            if (!verifiedName) return stop("V32 资料页备注无法核实，请核对备注并填写微信号")
            if (person.account.isNotEmpty() && !verifiedId) return stop("V33 资料页微信号无法核实，已停止")
            stage = Stage.MENU
            return Selection(VisualStep.MENU, menu)
        }
        if (navigation || (profile && (!verifiedName || (person.account.isNotEmpty() && !verifiedId))))
            return stop("V34 微信页面已变化，已停止")
        // In WeChat's separate three-row sheet an icon can be merged into the label.
        // Never apply this tolerance to a name, account, or an arbitrary full page.
        fun option(label: String) = lines.singleOrNull { row ->
            val text = row.text.replace(" ", "")
            text == label || (lines.size == 3 && text != "音视频通话" && !text.contains("多人") && !text.contains("群聊") &&
                text.length <= label.length + 2 && (text.startsWith(label) || text.endsWith(label)))
        }
        val voice = option("语音通话")
        val video = option("视频通话")
        val cancel = option("取消")
        if (voice == null || video == null || cancel == null ||
            listOf(voice, video, cancel).any { it.x !in 320..680 } || abs(voice.y - video.y) < 25 ||
            cancel.y <= maxOf(voice.y, video.y)) {
            pending = null
            return waitFor("V41 未看到完整的语音、视频和取消选项")
        }
        val target = if (mode == CallMode.VOICE) voice else video
        val previous = pending
        val choices = listOf(voice, video, cancel)
        pending = choices
        if (previous == null || previous.indices.any { moved(previous[it], choices[it]) })
            return waitFor("V42 正在确认通话菜单")
        stage = Stage.DONE
        return if (check) Selection(VisualStep.VERIFIED) else Selection(VisualStep.CHOOSE, target)
    }
}
