package family.care

import java.util.Locale

/** Search terms only. Always launch standard Android settings, not private vendor activities. */
internal fun backgroundHints(manufacturer: String, brand: String): String {
    val device = (manufacturer + " " + brand).lowercase(Locale.ROOT)
    fun has(vararg names: String) = names.any { device.contains(it) }
    return when {
        has("vivo", "iqoo") -> "「后台耗电管理」「自启动」"
        has("xiaomi", "redmi", "poco") -> "「自启动」「应用智能省电」"
        has("oppo", "oneplus", "realme") -> "「自启动管理」「允许后台活动」"
        has("huawei", "honor") -> "「应用启动管理」「允许后台活动」"
        has("samsung") -> "「后台使用限制」「休眠应用」"
        else -> "「后台运行」「电池优化」"
    }
}
