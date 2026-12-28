package family.care

/** The simulator substitutes two separate, local touch receivers. Never match by app label. */
internal class VideoApps(val douyin: String, val hongguo: String) {
    fun protects(pkg: String?, dramaEnabled: Boolean) =
        pkg == douyin || (dramaEnabled && pkg == hongguo)
}
