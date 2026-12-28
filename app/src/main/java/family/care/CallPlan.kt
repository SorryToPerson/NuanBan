package family.care

/** The phone setting retains the 0.4 preference, independently of the two new modes. */
internal enum class CallMode(val label: String, val shortLabel: String, val key: String) {
    PHONE("手机拨号", "电话", "care_CALL"),
    VOICE("微信语音", "语音", "call_wx_voice"),
    VIDEO("微信视频", "视频", "call_wx_video")
}

internal data class Person(
    val slot: Int, val name: String, val number: String, val remark: String = "", val account: String = ""
) {
    fun routes(enabled: List<CallMode>) = enabled.filter {
        if (it == CallMode.PHONE) number.isNotBlank() else remark.isNotBlank()
    }
}

internal fun List<CallMode>.preferred(saved: String?): CallMode? =
    firstOrNull { it.name == saved } ?: firstOrNull()

internal object WeChatNames {
    const val missingStar = "未找到亲人，请在微信中将对方设为星标好友，核对备注并确保通讯录首屏可见"
    fun section(text: String) = text.length == 1 && (text[0] in 'A'..'Z' || text == "#")

    fun control(value: CharSequence?, label: String): Boolean {
        val text = value?.toString()?.trim() ?: return false
        return text == label || (text.startsWith(label) &&
            text.substring(label.length).trimStart('，', ',', ' ', '、') == "按钮")
    }

    fun tab(value: CharSequence?, label: String): Boolean {
        val text = value?.toString()?.trim() ?: return false
        if (!text.startsWith(label)) return false
        val rest = text.substring(label.length)
        return rest.isEmpty() || rest.first() in "，,、（(" ||
            (rest.first().isWhitespace() && rest.trim().let {
                it.startsWith("选项卡") || it.startsWith("标签") || it.startsWith("按钮") ||
                    it.firstOrNull()?.isDigit() == true
            })
    }

    private val controls = setOf("微信", "通讯录", "发现", "我", "新的朋友", "群聊", "标签", "公众号",
        "星标朋友", "星标好友", "微信团队", "文件传输助手", "服务号", "发消息", "音视频通话", "视频通话", "语音通话",
        "返回", "取消", "添加朋友", "搜索")
    fun valid(name: String) = name.isNotBlank() && name.length <= 32 && name !in controls &&
        !(name.length == 1 && (name[0].isLetter() && name[0].code < 128 || name[0] == '#'))

    fun matchesAccount(value: String, expected: String): Boolean {
        val cleaned = value.trim().replace('：', ':')
        return expected.isNotBlank() && cleaned.startsWith("微信号:") &&
            cleaned.substringAfter(':').trim().equals(expected, ignoreCase = true)
    }
}
