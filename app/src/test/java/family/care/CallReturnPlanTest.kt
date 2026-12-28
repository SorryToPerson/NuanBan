package family.care

import org.junit.Assert.*
import org.junit.Test

class CallReturnPlanTest {
    private val call = CallWindow.TARGET
    private val normal = CallAudio.NORMAL

    @Test fun phoneLaunchCanTemporarilyResumeHome() {
        val plan = CallReturnPlan(CallMode.PHONE, true, true)
        assertEquals(ReturnStep.HIDE, plan.next(600, CallWindow.OTHER, normal))
        assertEquals(ReturnStep.HIDE, plan.next(1100, CallWindow.OTHER, CallAudio.PHONE))
        assertFalse(plan.seenTarget)
        assertEquals(ReturnStep.SHOW, plan.next(3600, call, CallAudio.PHONE))
        assertTrue(plan.seenTarget)
        assertEquals(ReturnStep.SHOW, plan.next(5_000, call, normal))
        assertEquals(ReturnStep.SHOW, plan.next(6_999, call, normal))
        assertEquals(ReturnStep.HOME, plan.next(7_000, call, normal))
        // If the OS rejected the launch, keep the button without launching twice.
        assertEquals(ReturnStep.SHOW, plan.next(8_000, call, normal))
        assertEquals(ReturnStep.SHOW, plan.next(12_000, call, normal))
    }

    @Test fun voipNeedsACompletedCommunicationModeAndContinuousQuiet() {
        for (mode in listOf(CallMode.VOICE, CallMode.VIDEO)) {
            val plan = CallReturnPlan(mode, true, false)
            for (time in listOf(500L, 5_500, 30_000))
                assertEquals(ReturnStep.HIDE, plan.next(time, call, normal))
            assertEquals(ReturnStep.HIDE, plan.next(32_000, call, CallAudio.CHAT))
            assertEquals(ReturnStep.HIDE, plan.next(34_000, call, normal))
            assertEquals(ReturnStep.HIDE, plan.next(35_200, call, CallAudio.CHAT))
            assertEquals(ReturnStep.HIDE, plan.next(36_000, call, normal))
            assertEquals(ReturnStep.HIDE, plan.next(37_900, call, normal))
            assertEquals(ReturnStep.HOME, plan.next(38_000, call, normal))
        }
    }

    @Test fun wrongAudioTypeRingingAndNoAnswerDoNotTriggerReturn() {
        for (mode in CallMode.entries) {
            val plan = CallReturnPlan(mode, true, true)
            val other = if (mode == CallMode.PHONE) CallAudio.CHAT else CallAudio.PHONE
            assertEquals(ReturnStep.SHOW, plan.next(500, call, CallAudio.OTHER))
            assertEquals(ReturnStep.SHOW, plan.next(1200, call, other))
            assertEquals(ReturnStep.SHOW, plan.next(3200, call, normal))
            assertEquals(ReturnStep.SHOW, plan.next(80_000, call, normal))
        }
    }

    @Test fun hiddenOrLockedScreenCannotShowButtonOrLaunchHome() {
        val plan = CallReturnPlan(CallMode.PHONE, true, true)
        plan.next(500, call, CallAudio.PHONE)
        plan.next(2_000, call, normal)
        assertEquals(ReturnStep.HIDE, plan.next(3_000, CallWindow.HIDDEN, normal))
        assertEquals(ReturnStep.HIDE, plan.next(9_000, CallWindow.HIDDEN, normal))
        assertEquals(ReturnStep.SHOW, plan.next(10_000, call, normal))
        assertEquals(ReturnStep.HOME, plan.next(12_000, call, normal))
    }

    @Test fun switchingAppsCancelsAndLaterAudioCannotRestartIt() {
        val plan = CallReturnPlan(CallMode.VIDEO, true, true)
        plan.next(500, call, CallAudio.CHAT)
        assertEquals(ReturnStep.HIDE, plan.next(1800, CallWindow.OTHER, normal))
        assertEquals(ReturnStep.STOP, plan.next(3200, CallWindow.OTHER, normal))
        assertEquals(ReturnStep.STOP, plan.next(6000, call, normal))
        val neverStarted = CallReturnPlan(CallMode.PHONE, true, true)
        assertEquals(ReturnStep.STOP, neverStarted.next(31_000, CallWindow.OTHER, normal))
    }

    @Test fun manualOnlyAndBothOff() {
        val plan = CallReturnPlan(CallMode.PHONE, false, true)
        assertEquals(ReturnStep.SHOW, plan.next(500, call, CallAudio.PHONE))
        assertEquals(ReturnStep.SHOW, plan.next(3200, call, normal))
        assertEquals(ReturnStep.SHOW, plan.next(5600, call, normal))
        assertEquals(ReturnStep.STOP, CallReturnPlan(CallMode.PHONE, false, false)
            .next(500, call, CallAudio.PHONE))
    }
}
