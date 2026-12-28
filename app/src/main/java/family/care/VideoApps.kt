package family.care

/** Only the first upgrade reads the legacy switches. An explicitly empty list stays empty. */
internal class VideoApps(val douyin: String, val hongguo: String, private val excluded: Set<String>) {
    companion object {
        private val reserved = setOf("android", "com.android.systemui", "com.android.settings",
            "com.android.phone", "com.android.contacts", "com.android.dialer",
            "com.android.permissioncontroller", "com.google.android.permissioncontroller",
            "com.tencent.mm", "family.care", "family.care.simulator")
    }

    fun allowed(pkg: String) = pkg.isNotBlank() && ',' !in pkg && pkg !in excluded && pkg !in reserved

    fun normalize(packages: List<String>) = packages.filter(::allowed).distinct()

    fun selection(saved: String?, video: Boolean, drama: Boolean): List<String> =
        normalize(saved?.split(',') ?: listOfNotNull(douyin.takeIf { video }, hongguo.takeIf { drama }))

    fun add(current: List<String>, pkg: String): List<String>? =
        if (pkg in current || !allowed(pkg)) null else current + pkg

    fun move(current: List<String>, from: Int, to: Int): List<String> {
        if (from !in current.indices || to !in current.indices || from == to) return current
        return current.toMutableList().apply { add(to, removeAt(from)) }
    }
}

/** Lives with the service. Reconnecting always starts protected, never in a paused state. */
internal class GuardSession {
    private var resumeAt = 0L
    var trial: String? = null
        private set

    fun remaining(now: Long) = (resumeAt - now).coerceAtLeast(0)
    fun pause(now: Long) {
        trial = null
        resumeAt = now + 300_000L
    }

    fun resume() { resumeAt = 0L }

    fun preview(pkg: String?, now: Long) {
        trial = pkg.takeIf { remaining(now) == 0L }
    }

    fun protects(pkg: String, selected: Collection<String>, now: Long) =
        remaining(now) == 0L && (pkg in selected || pkg == trial)
}

/** The last row may be shorter. Keep at least 72 dp per tile on normal phones. */
internal fun shortcutColumns(count: Int, widthDp: Int): Int = when {
    count <= 1 -> 1
    count == 2 || count == 4 || widthDp < 280 -> 2
    count >= 10 && widthDp >= 360 -> 4
    else -> 3
}

internal fun shortcutRows(count: Int, widthDp: Int): List<Int> {
    val columns = shortcutColumns(count, widthDp)
    return (0 until count step columns).map { minOf(count - it, columns) }
}

internal fun denseIconDp(count: Int, widthDp: Int): Int {
    val max = when {
        count >= 16 -> 50
        count >= 10 -> 56
        count >= 7 -> 66
        else -> 88
    }
    val columns = shortcutColumns(count, widthDp)
    val cell = (minOf(widthDp - 40, 460) - 10 * (columns - 1)) / columns
    return (cell - 22).coerceIn(44, max)
}
