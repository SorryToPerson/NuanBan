package family.care

import java.io.File
import java.time.LocalDate
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class ClockPlanTest {
    private val morning = ZonedDateTime.parse("2026-12-28T07:00:00+08:00[Asia/Shanghai]")

    @Test fun nextChimeIsStrictlyInTheFuture() {
        assertEquals(morning, ClockPlan.next(morning.minusNanos(1), ClockPlan.daytime))
        assertEquals(morning.plusHours(1), ClockPlan.next(morning, ClockPlan.daytime))
        assertEquals(morning.plusDays(1), ClockPlan.next(morning.withHour(21), ClockPlan.daytime))
        assertEquals(morning.plusDays(1), ClockPlan.next(morning, 1 shl 7))
        assertNull(ClockPlan.next(morning, 0))
    }

    @Test fun presetsRespectLunchAndMidnight() {
        assertEquals(15, Integer.bitCount(ClockPlan.daytime))
        assertEquals(13, Integer.bitCount(ClockPlan.restAtNoon))
        assertEquals(morning.withHour(14), ClockPlan.next(morning.withHour(11), ClockPlan.restAtNoon))
        assertEquals(morning.plusDays(1).withHour(0),
            ClockPlan.next(morning.withHour(23).withMinute(50), ClockPlan.ALL))
    }

    @Test fun noStaleOrUnselectedAnnouncements() {
        val at = morning.toInstant().toEpochMilli()
        assertTrue(ClockPlan.due(morning.plusSeconds(59), at, ClockPlan.daytime))
        assertFalse(ClockPlan.due(morning.minusSeconds(1), at, ClockPlan.daytime))
        assertFalse(ClockPlan.due(morning.plusMinutes(1), at, ClockPlan.daytime))
        assertFalse(ClockPlan.due(morning.plusHours(1), at, ClockPlan.daytime))
        assertFalse(ClockPlan.due(morning, at, 1 shl 8))
    }

    @Test fun skipsMissingLocalHour() {
        val before = ZonedDateTime.parse("2026-03-08T01:59:59-05:00[America/New_York]")
        assertEquals(3, ClockPlan.next(before, ClockPlan.ALL)!!.hour)
        assertEquals(9, ClockPlan.next(before, 1 shl 2)!!.dayOfMonth)
        val halfHour = ZonedDateTime.parse("2026-10-04T01:59:59+10:30[Australia/Lord_Howe]")
        assertEquals(3, ClockPlan.next(halfHour, ClockPlan.ALL)!!.hour)
        assertEquals(0, ClockPlan.next(halfHour, ClockPlan.ALL)!!.minute)
    }

    @Test fun conversationalMandarin() {
        fun phrase(hour: Int, minute: Int) = ClockWords.time(hour, minute).joinToString(" ")
        assertEquals("dawn zero hour exact", phrase(0, 0))
        assertEquals("early seven hour zero three minute", phrase(7, 3))
        assertEquals("am ten one hour ten er minute", phrase(11, 12))
        assertEquals("noon ten er hour half", phrase(12, 30))
        assertEquals("pm two hour er ten er minute", phrase(14, 22))
        assertEquals("night ten one hour five ten nine minute", phrase(23, 59))
        assertEquals("today er month er ten nine day week day",
            ClockWords.date(2, 29, 7).joinToString(" "))
    }

    @Test fun offlineVoiceCoversEveryMinuteAndDate() {
        val dir = File("src/main/assets/voice")
        val sizes = dir.listFiles()!!.associate { it.nameWithoutExtension to it.length() }
        val spoken = mutableSetOf<String>()
        fun checkPhrase(words: List<String>) {
            spoken.addAll(words)
            val bytes = words.sumOf { sizes.getValue(it) }
            assertTrue("Duration of $words", bytes in 44_100L..(7 * 44_100L))
        }
        for (hour in 0..23) for (minute in 0..59) checkPhrase(ClockWords.time(hour, minute))
        repeat(366) {
            val date = LocalDate.ofYearDay(2024, it + 1)
            checkPhrase(ClockWords.date(date.monthValue, date.dayOfMonth, date.dayOfWeek.value))
        }
        assertTrue(sizes.values.all { it > 0L && it % 2L == 0L })
        assertEquals(sizes.keys, spoken)
    }
}
