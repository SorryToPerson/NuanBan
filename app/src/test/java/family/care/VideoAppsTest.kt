package family.care

import org.junit.Assert.*
import org.junit.Test

class VideoAppsTest {
    private val apps = VideoApps("test.video", "test.drama", setOf("our.home", "our.chat", "phone"))

    @Test fun migrateBothSwitchesOnceAndHonorAnEmptySelection() {
        assertEquals(listOf("test.video", "test.drama"), apps.selection(null, true, true))
        assertEquals(listOf("test.video"), apps.selection(null, true, false))
        assertEquals(listOf("test.drama"), apps.selection(null, false, true))
        assertEquals(emptyList<String>(), apps.selection(null, false, false))
        assertEquals(emptyList<String>(), apps.selection("", true, true))
        assertEquals(listOf("new.app"), apps.selection("new.app", true, true))
    }

    @Test fun storagePreservesOrderExcludesWeChatAndDeduplicates() {
        val saved = "our.chat,a,b,a,,com.tencent.mm,c,d,e,our.home"
        val selected = apps.selection(saved, false, false)
        assertEquals(listOf("a", "b", "c", "d", "e"), selected)
        assertNull(apps.add(selected, "e"))
        assertNull(apps.add(selected.dropLast(1), "a"))
        assertEquals(listOf("a", "b", "c", "d", "new"), apps.add(selected.dropLast(1), "new"))
        for (blocked in listOf("our.home", "our.chat", "com.tencent.mm", "com.android.settings",
            "phone", "a,b", "", "com.android.phone", "com.android.systemui"))
            assertNull(apps.add(emptyList(), blocked))
    }

    @Test fun dragAndAccessibleMoveHaveTheSameOrder() {
        val before = listOf("a", "b", "c", "d")
        val after = apps.move(before, 0, 2)
        assertEquals(listOf("b", "c", "a", "d"), after)
        assertEquals(before, apps.move(after, 2, 0))
        assertEquals(before, apps.move(before, 3, 4))
    }

    @Test fun eachShortcutHasOneVisibleSlotIncludingAnIndependentChatApp() {
        assertEquals(listOf(emptyList(), listOf(1), listOf(2), listOf(3), listOf(2, 2), listOf(3, 2)),
            (0..5).map { shortcutRows(it, 360) })
    }

    @Test fun noStoredLimitAndEveryItemRemainsReachable() {
        val large = (1..300).map { "video.app$it" }
        assertEquals(large, apps.selection(large.joinToString(","), false, false))
        assertEquals(large + "extra", apps.add(large, "extra"))
        for (width in listOf(260, 320, 360, 412, 620)) {
            for (count in 1..301) {
                val rows = shortcutRows(count, width)
                val columns = shortcutColumns(count, width)
                assertEquals(count, rows.sum())
                assertTrue(rows.all { it in 1..columns })
                assertTrue(rows.dropLast(1).all { it == columns })
                if (count >= 7) assertTrue(denseIconDp(count, width) in 44..66)
            }
        }
        assertEquals(listOf(4, 4, 4, 1), shortcutRows(13, 360))
        assertEquals(listOf(3, 3, 3, 3, 1), shortcutRows(13, 320))
    }

    @Test fun theHourHandMovesBetweenNumbersAndWrapsAtNoon() {
        assertEquals(0f, hourDegrees(12, 0))
        assertEquals(0f, hourDegrees(0, 0))
        assertEquals(105f, hourDegrees(15, 30))
        assertEquals(180f, minuteDegrees(30))
        assertEquals(359.5f, hourDegrees(23, 59))
        assertEquals(354f, minuteDegrees(59))
    }

    @Test fun onlyProtectExactPackagesAndNeverPersistATrial() {
        val selected = listOf("test.video", "other.app")
        val session = GuardSession()
        assertTrue(session.protects("other.app", selected, 0))
        for (pkg in listOf("test.video.beta", "test.drama", "other", "app"))
            assertFalse(session.protects(pkg, selected, 0))
        session.preview("test.drama", 100)
        assertTrue(session.protects("test.drama", selected, 100))
        assertTrue(session.protects("test.video", selected, 100))
        assertFalse(GuardSession().protects("test.drama", selected, 100))
        session.preview(null, 200)
        assertFalse(session.protects("test.drama", selected, 200))
    }

    @Test fun pauseIsExactlyFiveMinutesAndDoesNotRestoreAnOldTrial() {
        val selected = listOf("other.app")
        val session = GuardSession()
        session.preview("trial", 20)
        session.pause(1200)
        assertEquals(300_000L, session.remaining(1200))
        assertFalse(session.protects("other.app", selected, 301199))
        assertFalse(session.protects("trial", selected, 301199))
        session.preview("trial", 301199)
        assertEquals(0L, session.remaining(301200))
        assertTrue(session.protects("other.app", selected, 301200))
        assertFalse(session.protects("trial", selected, 301200))
        assertTrue(session.protects("other.app", selected, 1_000_000))
    }

    @Test fun earlyResumeAndServiceRestartBothProtectImmediately() {
        val selected = listOf("a")
        val session = GuardSession()
        session.pause(1000)
        assertFalse(session.protects("a", selected, 1100))
        assertTrue(GuardSession().protects("a", selected, 1100))
        session.resume()
        assertTrue(session.protects("a", selected, 1100))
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
