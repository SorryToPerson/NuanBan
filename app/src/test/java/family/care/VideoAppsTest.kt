package family.care

import org.junit.Assert.*
import org.junit.Test

class VideoAppsTest {
    private val apps = VideoApps("test.video", "test.drama")

    @Test fun onlyEnableTheExactOptedInPlayer() {
        for (enabled in listOf(false, true)) {
            assertTrue(apps.protects("test.video", enabled))
            assertEquals(enabled, apps.protects("test.drama", enabled))
            for (pkg in listOf(null, "", "test.video.beta", "test.drama.web", "test.chat", "test"))
                assertFalse(apps.protects(pkg, enabled))
        }
    }

    @Test fun keepTheTwoSimulatorTargetsIsolatedFromProduction() {
        val test = VideoApps("family.care.fixture", "family.care.fixture.drama")
        assertFalse(test.protects("com.phoenix.read", true))
        assertFalse(test.protects("com.ss.android.ugc.aweme", true))
        assertTrue(test.protects("family.care.fixture.drama", true))
    }

    @Test fun manufacturerAndBrandBothSupportSubBrandsAndUnknownDevices() {
        for ((key, hint) in listOf("iQOO" to "耗电", "Redmi" to "省电", "POCO" to "自启动",
            "OnePlus" to "后台活动", "realme" to "自启动", "HONOR" to "启动管理",
            "HUAWEI" to "启动管理", "SAMSUNG" to "休眠", "other" to "电池优化")) {
            assertTrue(backgroundHints("", key).contains(hint))
            assertTrue(backgroundHints(key, "").contains(hint))
        }
    }
}
