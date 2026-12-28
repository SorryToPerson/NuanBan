package family.care

import org.junit.Assert.*
import org.junit.Test

class HomeAudioTest {
    @Test fun mediaVolumeHonorsDeviceLimits() {
        val silent = VolumeLevel(0, 0, 15, false)
        assertFalse(silent.canLower)
        assertTrue(silent.canRaise)
        assertEquals(0f, silent.fraction, 0f)
        assertFalse(VolumeLevel(2, 2, 30, false).canLower)
        assertEquals(.5f, VolumeLevel(15, 0, 30, false).fraction, 0f)
        val max = VolumeLevel(15, 0, 15, false)
        assertTrue(max.canLower)
        assertFalse(max.canRaise)
        assertEquals(1f, max.fraction, 0f)
    }

    @Test fun fixedVolumeAndUnavailableRoute() {
        val fixed = VolumeLevel(5, 0, 15, true)
        assertFalse(fixed.canLower)
        assertFalse(fixed.canRaise)
        assertEquals(0f, VolumeLevel(0, 0, 0, true).fraction, 0f)
    }

    @Test fun pauseOnlyForOptedInPlayingVideo() {
        for (enabled in listOf(false, true)) for (video in listOf(false, true)) {
            for (playing in listOf(false, true)) {
                val request = ReturnPlayback()
                request.request(500, enabled, video, playing)
                assertEquals(enabled && video && playing, request.consume(650))
                assertFalse(request.consume(660))
            }
        }
    }

    @Test fun noStaleRequestAfterTimeoutOrAnotherReturn() {
        val request = ReturnPlayback()
        assertFalse(request.consume(0))
        request.request(50, true, true, true)
        assertFalse(request.consume(2051))
        request.request(2100, true, true, true)
        request.request(2250, true, false, true)
        assertFalse(request.consume(2400))
    }
}
