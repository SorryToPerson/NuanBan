package family.care

import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

internal object ClockPlan {
    const val ALL = (1 shl 24) - 1
    val daytime = (7..21).fold(0) { mask, hour -> mask or (1 shl hour) }
    val restAtNoon = daytime and ((1 shl 12) or (1 shl 13)).inv()

    fun selected(mask: Int, hour: Int) = mask and (1 shl hour) != 0

    // Follow local wall time, including zones where a DST transition moves by 30 minutes.
    fun next(now: ZonedDateTime, mask: Int): ZonedDateTime? {
        if (mask and ALL == 0) return null
        var t = now.truncatedTo(ChronoUnit.MINUTES)
        repeat(72) {
            t = t.plusMinutes((60 - t.minute).toLong())
            if (t.minute == 0 && selected(mask, t.hour)) return t
        }
        return null
    }

    fun due(now: ZonedDateTime, scheduled: Long, mask: Int): Boolean =
        scheduled > 0 && now.minute == 0 && selected(mask, now.hour) &&
            now.toInstant().toEpochMilli() - scheduled in 0L..59_999L
}

/** Each word names one offline recording in assets/voice. */
internal object ClockWords {
    private val numbers = "zero one er three four five six seven eight nine ten".split(" ")

    private fun number(value: Int) = buildList {
        if (value <= 10) add(numbers[value]) else {
            if (value >= 20) add(numbers[value / 10])
            add("ten")
            if (value % 10 != 0) add(numbers[value % 10])
        }
    }

    fun time(hour: Int, minute: Int) = buildList {
        add(when (hour) {
            in 0..4 -> "dawn"
            in 5..8 -> "early"
            in 9..11 -> "am"
            12 -> "noon"
            in 13..17 -> "pm"
            else -> "night"
        })
        val h = if (hour > 12) hour - 12 else hour
        if (h == 2) add("two") else addAll(number(h))
        add("hour")
        when (minute) {
            0 -> add("exact")
            30 -> add("half")
            else -> {
                if (minute < 10) add("zero")
                addAll(number(minute))
                add("minute")
            }
        }
    }

    fun date(month: Int, day: Int, weekday: Int) = buildList {
        add("today")
        addAll(number(month))
        add("month")
        addAll(number(day))
        add("day")
        add("week")
        add(if (weekday == 7) "day" else numbers[weekday])
    }
}
