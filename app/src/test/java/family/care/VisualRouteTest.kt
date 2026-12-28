package family.care

import org.junit.Assert.*
import org.junit.Test

class VisualRouteTest {
    private val person = Person(0, "测试", "", "星标小林", "test_id")
    private val tabs = listOf(Reading("微信", 120, 940), Reading("通讯录", 375, 940),
        Reading("发现", 625, 940), Reading("我", 870, 940))
    private val row = Reading(person.remark, 260, 545)
    private val contacts = tabs + listOf(Reading("通讯录", 500, 90), Reading("星标朋友", 170, 465), row)
    private val profile = listOf(Reading(person.remark, 300, 160), Reading("微信号：test_id", 390, 255),
        Reading("发消息", 505, 680), Reading("音视频通话", 525, 782))
    private val sheet = listOf(Reading("视频通话", 500, 705), Reading("语音通话", 500, 805),
        Reading("取消", 500, 950))

    @Test fun tolerateMiddleTabGlyphOnlyWithAllThreeAlignedNeighbors() {
        val misread = tabs.map { if (it.text == "通讯录") it.copy(text = "通迅录") else it }
        val flow = VisualRoute(person, CallMode.VIDEO, true)
        assertEquals(VisualStep.WAIT, flow.next(misread.dropLast(1)).step)
        assertEquals(VisualStep.WAIT, flow.next(misread.dropLast(1) + Reading("我", 878, 825)).step)
        assertEquals(VisualStep.TAB, flow.next(misread).step)
        assertEquals(VisualStep.PERSON, flow.next(contacts).step)
    }

    @Test fun onlyVisibleStarredRowsCanBeChosenAndMissesEndTheSession() {
        val noHeader = tabs + listOf(Reading("通讯录", 500, 90), Reading("群聊", 235, 300), row)
        val partial = contacts.dropLast(1) + row.copy(text = person.remark.dropLast(1))
        val alphabetical = contacts + Reading("A", 68, 510)
        for (frame in listOf(noHeader, partial, alphabetical, contacts.dropLast(1))) {
            for (check in listOf(true, false)) {
                val flow = VisualRoute(person, CallMode.VIDEO, check)
                repeat(2) { assertEquals(VisualStep.WAIT, flow.next(frame).step) }
                assertEquals(VisualStep.STOP, flow.next(frame).step)
                assertEquals("V21 " + WeChatNames.missingStar, flow.reason)
                assertEquals(VisualStep.STOP, flow.next(contacts).step)
            }
        }
    }

    @Test fun delayedRowCanAppearBeforeTimeout() {
        val flow = VisualRoute(person, CallMode.VOICE, false)
        repeat(2) { assertEquals(VisualStep.WAIT, flow.next(contacts.dropLast(1)).step) }
        assertEquals(VisualStep.PERSON, flow.next(contacts).step)
    }

    @Test fun oldProfileIsLeftOnceThenTheNewPersonMustMatch() {
        val other = profile.map { if (it.text == person.remark) it.copy(text = "另一位") else it }
        val flow = VisualRoute(person, CallMode.VIDEO, false)
        assertEquals(VisualStep.BACK, flow.next(other).step)
        assertEquals(VisualStep.WAIT, flow.next(other).step)
        assertEquals(VisualStep.PERSON, flow.next(contacts).step)
        assertEquals(VisualStep.STOP, flow.next(other).step)
    }

    @Test fun checkCannotDialEvenOnRepeatedMenuFrames() {
        val flow = VisualRoute(person, CallMode.VIDEO, true)
        assertEquals(VisualStep.TAB, flow.next(tabs).step)
        assertEquals(VisualStep.PERSON, flow.next(contacts).step)
        assertEquals(VisualStep.MENU, flow.next(profile).step)
        assertEquals(VisualStep.WAIT, flow.next(sheet).step)
        assertEquals(Selection(VisualStep.VERIFIED), flow.next(sheet))
        assertEquals(VisualStep.STOP, flow.next(sheet).step)
    }

    @Test fun selectOnlyTheRequestedModeOnceOnStableSheet() {
        for (mode in listOf(CallMode.VIDEO, CallMode.VOICE)) {
            val flow = VisualRoute(person, mode, false)
            assertEquals(row, flow.next(contacts).point)
            assertEquals(VisualStep.MENU, flow.next(profile).step)
            assertEquals(VisualStep.WAIT, flow.next(sheet).step)
            assertEquals(VisualStep.WAIT, flow.next(sheet.drop(1)).step)
            assertEquals(VisualStep.WAIT, flow.next(sheet).step)
            assertEquals(Selection(VisualStep.CHOOSE, if (mode == CallMode.VIDEO) sheet[0] else sheet[1]),
                flow.next(sheet))
            assertEquals(VisualStep.STOP, flow.next(sheet).step)
        }
    }

    @Test fun cannotSelectChatOrPartialNameOrDuplicate() {
        val flow = VisualRoute(person, CallMode.VOICE, false)
        assertEquals(VisualStep.TAB, flow.next(tabs + row).step)
        assertEquals(VisualStep.WAIT, flow.next(contacts.dropLast(1) + row.copy(text = person.remark + "哥")).step)
        assertEquals(VisualStep.STOP, flow.next(contacts + row.copy(y = 655)).step)
        assertEquals(VisualStep.STOP, flow.next(profile).step)
    }

    @Test fun refuseMismatchedIdentity() {
        for (bad in listOf(profile.drop(1), profile.filterNot { it.text.contains("test_id") })) {
            val flow = VisualRoute(person, CallMode.VOICE, false)
            assertEquals(VisualStep.PERSON, flow.next(contacts).step)
            assertEquals(VisualStep.STOP, flow.next(bad).step)
            assertEquals(VisualStep.STOP, flow.next(sheet).step)
        }
    }

    @Test fun combinedIconsOnProfileAndMenuStillRequireAFullAccountMatch() {
        val identified = profile.map {
            when (it.text) {
                person.remark -> it.copy(text = it.text + "9")
                "发消息", "音视频通话" -> it.copy(text = "▢" + it.text)
                else -> it
            }
        }
        val buttons = listOf(Reading("▣视频通话", 524, 833), Reading("☏语音通话", 490, 896),
            Reading("取消", 496, 968))
        for (mode in listOf(CallMode.VOICE, CallMode.VIDEO)) {
            val flow = VisualRoute(person, mode, false)
            assertEquals(VisualStep.TAB, flow.next(tabs).step)
            assertEquals(VisualStep.PERSON, flow.next(contacts).step)
            assertEquals(VisualStep.MENU, flow.next(identified).step)
            assertEquals(VisualStep.WAIT, flow.next(buttons).step)
            val answer = flow.next(buttons)
            assertEquals(VisualStep.CHOOSE, answer.step)
            assertEquals(buttons[if (mode == CallMode.VOICE) 1 else 0], answer.point)
        }
        for (account in listOf("", "test_id_wrong")) {
            val flow = VisualRoute(person.copy(account = account), CallMode.VOICE, false)
            flow.next(contacts)
            assertEquals(VisualStep.STOP, flow.next(identified).step)
        }
    }

    @Test fun refuseUnrelatedAndMovingControls() {
        val flow = VisualRoute(person, CallMode.VIDEO, false)
        flow.next(contacts)
        flow.next(profile)
        for (bad in listOf("音视频通话", "多人视频通话")) {
            val misleading = listOf(sheet[0].copy(text = bad)) + sheet.drop(1)
            repeat(2) { assertEquals(VisualStep.WAIT, flow.next(misleading).step) }
        }
        assertEquals(VisualStep.WAIT, flow.next(sheet).step)
        assertEquals(VisualStep.WAIT, flow.next(sheet.take(2) + sheet[2].copy(y = 910)).step)
        assertEquals(VisualStep.STOP, flow.next(tabs).step)
    }
}
