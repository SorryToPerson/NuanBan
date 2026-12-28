package family.care

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SwipeTest {
    private val swipe = Swipe(64f)
    private fun start() = swipe.begin(200f, 200f, 1000)

    @Test fun verticalDirection() {
        start()
        assertEquals(Page.NEXT, swipe.finish(220f, 136f, 1260))
        start()
        assertEquals(Page.PREVIOUS, swipe.finish(180f, 330f, 1220))
        assertNull(swipe.finish(180f, 440f, 1260))
    }

    @Test fun tapDoubleTapAndJitter() {
        repeat(2) {
            start()
            assertNull(swipe.finish(200f, 200f, 1080))
        }
        start()
        assertNull(swipe.finish(206f, 137f, 1300))
    }

    @Test fun longPressAndLateDrag() {
        start()
        swipe.sample(200f, 201f, 1820)
        assertNull(swipe.finish(200f, 380f, 1960))
        start()
        swipe.sample(200f, 140f, 1230)
        assertNull(swipe.finish(200f, 10f, 2800))
    }

    @Test fun horizontalDiagonalAndReturnTrip() {
        start()
        assertNull(swipe.finish(400f, 200f, 1300))
        start()
        assertNull(swipe.finish(310f, 320f, 1300))
        start()
        swipe.sample(50f, 200f, 1220)
        assertNull(swipe.finish(209f, 330f, 1440))
        start()
        swipe.sample(200f, 40f, 1200)
        assertNull(swipe.finish(200f, 100f, 1340))
    }

    @Test fun cancelledOrMultiplePointers() {
        start()
        swipe.cancel()
        assertNull(swipe.finish(200f, 380f, 1200))
        start()
        assertEquals(Page.NEXT, swipe.finish(220f, 80f, 1500))
    }

    @Test fun lowThresholdStillFiltersSmallMovement() {
        val short = Swipe(34f)
        short.begin(80f, 60f, 0)
        assertNull(short.finish(80f, 74f, 135))
        short.begin(80f, 60f, 0)
        assertEquals(Page.PREVIOUS, short.finish(80f, 102f, 245))
    }

    @Test fun deliberateLongerStrokesOnly() {
        val firm = Swipe(100f)
        firm.begin(240f, 240f, 100)
        assertNull(firm.finish(240f, 310f, 400))
        firm.begin(240f, 240f, 500)
        assertEquals(Page.NEXT, firm.finish(248f, 100f, 770))
    }
}
