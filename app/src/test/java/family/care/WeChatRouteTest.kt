package family.care

import org.junit.Assert.*
import org.junit.Test

class WeChatRouteTest {
    private val home = WeChatPage(tabs = true)
    private val directory = home.copy(contacts = true, atTop = true, matches = 1)
    private val profile = WeChatPage(profile = true, nameMatches = true, accountMatches = true)
    private val sheet = WeChatPage(voice = true, video = true)
    private val wx = listOf(CallMode.VOICE, CallMode.VIDEO)

    @Test fun independentModesAndLegacyPhone() {
        val old = Person(0, "家人", "2025550107")
        val wxOnly = old.copy(number = "", remark = "星标亲人")
        val both = old.copy(remark = "星标亲人")
        assertEquals("care_CALL", CallMode.PHONE.key)
        for (mask in 0..7) {
            val selected = CallMode.entries.filter { (1 shl it.ordinal) and mask != 0 }
            assertEquals(selected, both.routes(selected))
            assertEquals(selected.filter { it == CallMode.PHONE }, old.routes(selected))
            assertEquals(selected.filter { it != CallMode.PHONE }, wxOnly.routes(selected))
            for (mode in CallMode.entries) {
                val expected = if (mode in selected) mode else selected.firstOrNull()
                assertEquals(expected, selected.preferred(mode.name))
            }
        }
    }

    @Test fun voiceAndVideoChooseExactlyOnce() {
        for (mode in wx) {
            val route = WeChatRoute(mode, false, true)
            assertEquals(Step.WAIT, route.next(sheet))
            assertEquals(Step.CONTACTS, route.next(home))
            assertEquals(Step.WAIT, route.next(home))
            assertEquals(Step.PERSON, route.next(directory))
            assertEquals(Step.WAIT, route.next(directory))
            assertEquals(Step.MENU, route.next(profile))
            assertEquals(Step.WAIT, route.next(profile))
            assertEquals(if (mode == CallMode.VIDEO) Step.VIDEO else Step.VOICE, route.next(sheet))
            assertEquals(Step.STOP, route.next(sheet))
        }
    }

    @Test fun checkNeverOpensTheCallMenu() {
        val route = WeChatRoute(CallMode.VIDEO, true, false)
        assertEquals(Step.CONTACTS, route.next(home))
        assertEquals(Step.PERSON, route.next(directory))
        assertEquals(Step.CHECKED, route.next(profile))
        assertEquals(Step.STOP, route.next(sheet))
    }

    @Test fun openDirectoryIsUsedWithoutTogglingTheTab() {
        val route = WeChatRoute(CallMode.VOICE, true, true)
        assertEquals(Step.PERSON, route.next(directory))
        assertEquals(Step.CHECKED, route.next(profile))
        assertEquals(Step.STOP, route.next(sheet))
    }

    @Test fun retryOnlyTheTabOnceWhileNavigationIsStable() {
        val route = WeChatRoute(CallMode.VIDEO, false, false)
        assertEquals(Step.CONTACTS, route.next(home))
        repeat(2) { assertEquals(Step.WAIT, route.next(home)) }
        assertEquals(Step.WAIT, route.next(WeChatPage()))
        repeat(2) { assertEquals(Step.WAIT, route.next(home)) }
        assertEquals(Step.CONTACTS, route.next(home))
        repeat(5) { assertEquals(Step.WAIT, route.next(home)) }
        assertTrue(route.reason.startsWith("W13"))
        assertEquals(Step.PERSON, route.next(directory))
        assertEquals(Step.MENU, route.next(profile))
        assertEquals(Step.VIDEO, route.next(sheet))
        assertEquals(Step.STOP, route.next(sheet))
    }

    @Test fun distinguishUnknownTabFromMissingPerson() {
        val route = WeChatRoute(CallMode.VIDEO, false, true)
        assertEquals(Step.WAIT, route.next(WeChatPage()))
        assertTrue(route.reason.startsWith("W11"))
        assertEquals(Step.WAIT, route.next(WeChatPage(hasTabLabel = true)))
        assertTrue(route.reason.startsWith("W12"))
        assertEquals(Step.WAIT, route.next(directory.copy(matches = 0)))
        assertTrue(route.reason.startsWith("W21"))
        repeat(6) { assertEquals(Step.WAIT, route.next(home)) }
    }

    @Test fun missingStarEndsTheSessionWithoutBrowsingOtherContacts() {
        for (check in listOf(true, false)) {
            val route = WeChatRoute(CallMode.VIDEO, check, true)
            val list = directory.copy(matches = 0)
            repeat(3) { assertEquals(Step.WAIT, route.next(list)) }
            assertEquals(Step.STOP, route.next(list))
            assertEquals("W21 " + WeChatNames.missingStar, route.reason)
            assertEquals(Step.STOP, route.next(directory))
        }
    }

    @Test fun navigationDescriptionsDoNotBroadenCallButtonMatching() {
        for (value in listOf("通讯录", "通讯录，标签", "通讯录 选项卡", "通讯录 2/4")) {
            assertTrue(WeChatNames.tab(value, "通讯录"))
        }
        assertFalse(WeChatNames.tab("通讯录管理", "通讯录"))
        assertTrue(WeChatNames.control("语音通话，按钮", "语音通话"))
        assertFalse(WeChatNames.control("音视频通话", "视频通话"))
        assertFalse(WeChatNames.control("视频通话记录", "视频通话"))
    }

    @Test fun repeatedNameIsTerminal() {
        val route = WeChatRoute(CallMode.VOICE, false, false)
        route.next(home)
        assertEquals(Step.STOP, route.next(directory.copy(matches = 2)))
        assertEquals(Step.STOP, route.next(directory))
    }

    @Test fun unmatchedProfileCannotDial() {
        for (mismatch in listOf(profile.copy(nameMatches = false), profile.copy(accountMatches = false))) {
            val route = WeChatRoute(CallMode.VIDEO, false, true)
            route.next(home)
            route.next(directory)
            assertEquals(Step.STOP, route.next(mismatch))
            assertEquals(Step.STOP, route.next(sheet))
        }
    }

    @Test fun incompleteMenuAndContextChangeCannotDial() {
        val route = WeChatRoute(CallMode.VOICE, false, false)
        route.next(home)
        route.next(directory)
        route.next(profile)
        assertEquals(Step.WAIT, route.next(sheet.copy(voice = false)))
        assertEquals(Step.WAIT, route.next(sheet.copy(video = false)))
        assertEquals(Step.STOP, route.next(home))
        assertEquals(Step.STOP, route.next(sheet))
    }

    @Test fun boundedRecoveryFromOldPage() {
        val route = WeChatRoute(CallMode.VOICE, false, false)
        repeat(2) { assertEquals(Step.BACK, route.next(WeChatPage(backFromChat = true))) }
        assertEquals(Step.WAIT, route.next(WeChatPage(backFromChat = true)))
        route.next(home)
        val scrolled = directory.copy(atTop = false, matches = 0)
        repeat(5) { assertEquals(Step.TOP, route.next(scrolled)) }
        assertEquals(Step.WAIT, route.next(scrolled))
        assertEquals(Step.WAIT, route.next(directory.copy(matches = 0)))
    }

    @Test fun fullAccountOnlyAndNoUiControlNames() {
        assertTrue(WeChatNames.valid("女儿小林"))
        for (s in listOf("搜索", "视频通话", "通讯录", "B", " ", "星标朋友")) assertFalse(WeChatNames.valid(s))
        assertTrue(WeChatNames.matchesAccount("微信号： wx_alice", "wx_alice"))
        assertFalse(WeChatNames.matchesAccount("微信号：wx_alice2", "wx_alice"))
        assertFalse(WeChatNames.matchesAccount("昵称：wx_alice", "wx_alice"))
    }
}
