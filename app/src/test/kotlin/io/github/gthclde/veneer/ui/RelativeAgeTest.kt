package io.github.gthclde.veneer.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class RelativeAgeTest {
    private val now = 1_800_000_000_000L
    private fun ago(seconds: Long) = ageOf(now - seconds * 1000, now)

    @Test fun underAMinuteIsNow() {
        assertEquals(Age(AgeUnit.NOW, 0), ago(0))
        assertEquals(Age(AgeUnit.NOW, 0), ago(59))
        // A clock that is a little ahead must not give "in 2 seconds".
        assertEquals(Age(AgeUnit.NOW, 0), ago(-5))
    }

    @Test fun minutesHoursDays() {
        assertEquals(Age(AgeUnit.MINUTES, 1), ago(60))
        assertEquals(Age(AgeUnit.MINUTES, 59), ago(3_599))
        assertEquals(Age(AgeUnit.HOURS, 1), ago(3_600))
        assertEquals(Age(AgeUnit.HOURS, 23), ago(86_399))
        assertEquals(Age(AgeUnit.DAYS, 1), ago(86_400))
        assertEquals(Age(AgeUnit.DAYS, 6), ago(7 * 86_400 - 1))
    }

    @Test fun weeksMonthsYears() {
        assertEquals(Age(AgeUnit.WEEKS, 1), ago(7 * 86_400))
        assertEquals(Age(AgeUnit.WEEKS, 4), ago(29 * 86_400))
        assertEquals(Age(AgeUnit.MONTHS, 1), ago(30 * 86_400))
        assertEquals(Age(AgeUnit.MONTHS, 11), ago(364 * 86_400))
        assertEquals(Age(AgeUnit.YEARS, 1), ago(365 * 86_400))
        assertEquals(Age(AgeUnit.YEARS, 10), ago(3_660 * 86_400))
    }

    @Test fun futureTimes() {
        assertEquals(Age(AgeUnit.HOURS, 2, future = true), ago(-2 * 3_600))
        assertEquals(Age(AgeUnit.DAYS, 3, future = true), ago(-3 * 86_400))
    }
}
