package family.care

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.ZonedDateTime

class CarePlanTest {
    @Test fun phoneNumbers() {
        assertEquals("+8613800000000", CarePlan.phone("+86 138-0000-0000"))
        assertEquals("01012345678", CarePlan.phone("(010) 12345678"))
        for (bad in listOf("100", "1234567890123456", "#1234567", "1234567,8", "1234567;8", "tel:1234567")) {
            assertNull(CarePlan.phone(bad))
        }
    }

    @Test fun wallClockMinutesAndNextDay() {
        val now = ZonedDateTime.parse("2026-12-31T23:34:01+08:00[Asia/Shanghai]")
        assertEquals("00:05", 5.clockText())
        assertEquals(now.withMinute(35).withSecond(0), CarePlan.next(now, 23 * 60 + 35))
        assertEquals(now.plusDays(1).withSecond(0), CarePlan.next(now, CarePlan.minute(now)))
        assertEquals(2027, CarePlan.next(now, 0).year)
    }

    @Test fun noDuplicateLocalAlarmOnChangeOfClock() {
        val before = ZonedDateTime.parse("2026-03-08T01:30:00-05:00[America/New_York]")
        assertEquals(9, CarePlan.next(before, 135).dayOfMonth)
        val fall = ZonedDateTime.parse("2026-11-01T01:30:00-04:00[America/New_York]")
        assertEquals(2, CarePlan.next(fall, 90).dayOfMonth)
    }

    @Test fun bothVolumeRangesIncludeTheirStartingMinute() {
        assertFalse(CarePlan.isDay(419, 420, 1260))
        assertTrue(CarePlan.isDay(420, 420, 1260))
        assertTrue(CarePlan.isDay(1259, 420, 1260))
        assertFalse(CarePlan.isDay(1260, 420, 1260))
        assertTrue(CarePlan.isDay(0, 1260, 420))
        assertTrue(CarePlan.isDay(1400, 1260, 420))
        assertFalse(CarePlan.isDay(420, 1260, 420))
        assertEquals(840, (0..1439).count { CarePlan.isDay(it, 420, 1260) })
    }

    @Test fun batteryReminderOnlyOnceWhileLowAndUnplugged() {
        assertTrue(CarePlan.lowBattery(20, 20, false, false))
        assertTrue(CarePlan.lowBattery(5, 20, false, false))
        assertFalse(CarePlan.lowBattery(21, 20, false, false))
        assertFalse(CarePlan.lowBattery(-1, 20, false, false))
        assertFalse(CarePlan.lowBattery(15, 20, false, true))
        assertFalse(CarePlan.lowBattery(15, 20, true, false))
    }

    @Test fun watchTimerRepeatsResetsAndHandlesShortTransientWindows() {
        val watch = ViewingTimer()
        fun sample(sec: Int, visible: Boolean = true) = watch.update(sec * 1000L, visible, 10_000L)
        assertFalse(sample(0))
        assertFalse(sample(4))
        assertFalse(sample(5, false))
        assertFalse(sample(8))
        assertTrue(sample(10))
        assertFalse(sample(14))
        assertFalse(sample(19))
        assertTrue(sample(20))
        assertFalse(sample(30))
        assertFalse(sample(35))
        watch.reset()
        assertFalse(sample(40))
        assertFalse(watch.update(45_000, true, 0L))
        assertFalse(sample(50))
    }

    @Test fun allOfflinePromptsAreCompletePcmFrames() {
        val folder = File("src/main/assets/prompts")
        val clips = Tone.entries.map { it.file }.toSet()
        assertEquals(clips, folder.listFiles()!!.map { it.nameWithoutExtension }.toSet())
        for (clip in clips) {
            val file = folder.resolve("$clip.pcm")
            assertTrue(clip, file.length() in 44_100L..264_600L && file.length() % 2 == 0L)
        }
    }
}
