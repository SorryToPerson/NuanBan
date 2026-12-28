package family.care

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/** A single foreground window. No node or screen text is retained across ticks. */
internal class WeChatScreen(
    private val root: AccessibilityNodeInfo, private val target: String, private val person: Person
) {
    private val box = bounds(root)
    private val cache = mutableMapOf<String, List<AccessibilityNodeInfo>>()

    private fun bounds(node: AccessibilityNodeInfo) = Rect().also { node.getBoundsInScreen(it) }
    private fun visible(node: AccessibilityNodeInfo) = node.isVisibleToUser && !node.isPassword &&
        !node.isEditable && target.contentEquals(node.packageName) && Rect.intersects(box, bounds(node))

    // Custom views sometimes provide labels only on the accessibility node. The framework's
    // text search need not return those views. Bound the fallback traversal to this window.
    private val nodes by lazy {
        val result = mutableListOf<AccessibilityNodeInfo>()
        var remaining = 350
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (--remaining < 0 || depth > 26 || node.isPassword || node.isEditable) return
            if (visible(node)) result.add(node)
            for (i in 0 until node.childCount.coerceAtMost(64)) {
                if (remaining <= 0) break
                visit(node.getChild(i) ?: continue, depth + 1)
            }
        }
        visit(root, 0)
        result
    }

    private fun find(label: String) = cache.getOrPut(label) {
        val result = root.findAccessibilityNodeInfosByText(label).filter(::visible)
        if (result.isNotEmpty() && label != person.remark) result
        else (result + nodes.filter {
            it.text?.contains(label) == true || it.contentDescription?.contains(label) == true
        }).distinct()
    }

    private fun exact(label: String) = find(label).filter {
        it.text?.toString()?.trim() == label || it.contentDescription?.toString()?.trim() == label
    }

    private fun button(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var item = node
        repeat(10) {
            if (item == root || !item.isEnabled || !target.contentEquals(item.packageName)) return null
            if ((item.isClickable || item.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK })
                && visible(item)) return item
            item = item.parent ?: return null
        }
        return null
    }

    private fun middle(node: AccessibilityNodeInfo) = bounds(node).centerY() - box.top
    private fun controls(label: String) = find(label).filter {
        WeChatNames.control(it.text, label) || WeChatNames.control(it.contentDescription, label)
    }
    private fun buttons(label: String) = controls(label).mapNotNull(::button).distinct()
    private fun tab(label: String) = find(label).filter { node ->
        val rect = bounds(node)
        middle(node) > box.height() * .68f && rect.width() < box.width() * .46f &&
            rect.height() < box.height() * .25f && tabText(node, label)
    }.minByOrNull { bounds(it).width() }

    private fun tabText(node: AccessibilityNodeInfo, label: String) =
        WeChatNames.tab(node.text, label) || WeChatNames.tab(node.contentDescription, label)

    private val tabLabel = tab("通讯录")
    private val directory = tabLabel?.let(::button)
    private val peers = if (tabLabel == null) 0 else listOf("微信", "发现", "我").count { name ->
        val peer = tab(name) ?: return@count false
        val rect = bounds(peer)
        val center = bounds(tabLabel).centerX()
        kotlin.math.abs(middle(peer) - middle(tabLabel)) < box.height() * .1f &&
            (if (name == "微信") rect.centerX() < center else rect.centerX() > center)
    }
    private val tabs = peers > 0 && (directory != null || peers >= 2)
    private val title = exact("通讯录").any { middle(it) < box.height() * .25f }
    private val star = if (tabs || title) (exact("星标朋友") + exact("星标好友"))
        .map(::middle).distinct().singleOrNull() else null
    private val top = star != null || ((tabs || title) && exact("新的朋友").any {
        middle(it) < box.height() * .88f
    })
    private val contacts = (tabs && (title || directory?.isSelected == true ||
        tabLabel?.isSelected == true || (top && exact("群聊").isNotEmpty()))) || (title && top)
    private val matches = if (contacts && star != null) {
        val rows = exact(person.remark).mapNotNull(::button).distinct()
        // A repeated remark anywhere in the visible list is ambiguous, even across sections.
        if (rows.size != 1) rows else rows.filter { row ->
            val y = middle(row)
            y > star && y < (tabLabel?.let(::middle) ?: box.height()) && nodes.none { node ->
                middle(node) in (star + 1) until y && bounds(node).left - box.left < box.width() * .2f &&
                    (WeChatNames.section(node.text?.toString().orEmpty()) ||
                        WeChatNames.section(node.contentDescription?.toString().orEmpty()))
            }
        }
    } else emptyList()
    private val menu = if (tabs || contacts) null else buttons("音视频通话").singleOrNull()
    private val profile = menu != null && controls("发消息").isNotEmpty()
    private val back = if (tabs || contacts) null else buttons("返回").filter {
        middle(it) < box.height() * .23f
    }.singleOrNull()
    private val video = if (tabs || contacts) null else buttons("视频通话").singleOrNull()
    private val voice = if (tabs || contacts) null else buttons("语音通话").singleOrNull()

    private fun accountMatches(): Boolean = find("微信号").any { node ->
        val fields = listOfNotNull(node.text, node.contentDescription).map { it.toString().trim() }
        if (fields.any { WeChatNames.matchesAccount(it, person.account) }) return@any true
        if (fields.none { it.trimEnd('：', ':', ' ') == "微信号" }) return@any false
        // Only accept an adjacent value in the same two-field row, never a loose account match.
        val parent = node.parent ?: return@any false
        if (parent.childCount != 2 || parent.getChild(0) != node) return@any false
        val value = parent.getChild(1) ?: return@any false
        visible(value) && WeChatNames.matchesAccount("微信号：" + value.text, person.account)
    }

    private val earlier = if (!contacts || top || matches.isNotEmpty()) null else
        nodes.filter { node ->
            val rect = bounds(node)
            node.isScrollable && rect.height() > box.height() * .3f && rect.width() > box.width() * .5f &&
                node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD }
        }.maxByOrNull { bounds(it).height() }

    val page = WeChatPage(
        tabs, contacts, top, matches.size, profile,
        nameMatches = profile && exact(person.remark).any { middle(it) < box.height() * .55f },
        accountMatches = profile && person.account.isNotEmpty() && accountMatches(),
        backFromChat = back != null && (profile || buttons("聊天信息").isNotEmpty()),
        voice = voice != null && voice != video && voice != menu,
        video = video != null && video != voice && video != menu,
        hasTabLabel = tabLabel != null,
        menuVisible = !tabs && controls("音视频通话").isNotEmpty(), canReturnToTop = earlier != null
    )

    // Only this navigation tab may receive a gesture. All other actions require a clickable node.
    fun navigationTarget(): Rect? {
        val node = tabLabel ?: return null
        if (contacts || peers < 2 || !node.refresh() || !visible(node) || !node.isEnabled ||
            !tabText(node, "通讯录")) return null
        val rect = bounds(node)
        if (!box.contains(rect) || rect.isEmpty || middle(node) < box.height() * .7f ||
            rect.exactCenterX() - box.left !in (box.width() * .24f)..(box.width() * .51f)) return null
        return rect
    }

    fun action(step: Step): AccessibilityNodeInfo? = when (step) {
        Step.CONTACTS -> directory
        Step.PERSON -> matches.singleOrNull()
        Step.MENU -> menu
        Step.VIDEO -> video
        Step.VOICE -> voice
        Step.BACK -> back
        Step.TOP -> earlier
        else -> null
    }
}
