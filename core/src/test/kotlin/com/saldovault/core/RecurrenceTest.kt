package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class RecurrenceTest {
    @Test fun selectedWeekdaysUseAnchorWeeksCountAndInclusiveEnd() {
        val rule=Recurrence("weekdays",LocalDate.parse("2027-01-06"),every=2,unit=RepeatUnit.SELECTED_WEEKDAYS,
            maxCount=5,weekdays=setOf(DayOfWeek.FRIDAY,DayOfWeek.MONDAY,DayOfWeek.WEDNESDAY))
        val expected=listOf("2027-01-06","2027-01-08","2027-01-18","2027-01-20","2027-01-22")
        assertEquals(expected,(0L..4L).map { rule.dateAt(it).toString() })
        assertEquals(expected,rule.between(rule.anchor,rule.anchor.plusMonths(3)).map { it.date.toString() })
        assertEquals(expected.take(3),rule.copy(end=LocalDate.parse("2027-01-18")).between(rule.anchor,rule.anchor.plusMonths(3)).map { it.date.toString() })
        assertEquals(expected.drop(2),rule.between(LocalDate.parse("2027-01-09"),rule.anchor.plusMonths(3)).map { it.date.toString() })
        val nextWeek=rule.copy(anchor=LocalDate.parse("2027-01-09"),weekdays=setOf(DayOfWeek.WEDNESDAY,DayOfWeek.MONDAY))
        assertEquals("2027-01-18",nextWeek.dateAt(0).toString())
        val afterEmptyWeek=listOf("2027-01-18","2027-01-20","2027-02-01","2027-02-03","2027-02-15")
        assertEquals(afterEmptyWeek,nextWeek.between(nextWeek.anchor,nextWeek.anchor.plusMonths(3)).map { it.date.toString() })
        assertEquals(afterEmptyWeek.take(3),nextWeek.copy(end=LocalDate.parse("2027-02-01")).between(nextWeek.anchor,nextWeek.anchor.plusMonths(3)).map { it.date.toString() })
        assertTrue(runCatching { rule.copy(weekdays=emptySet()) }.isFailure)
    }

    @Test fun lastDayAndClampedAnchorsRecoverAcrossLeapYears() {
        val last=Recurrence("last-day",LocalDate.parse("2027-01-20"),unit=RepeatUnit.MONTH_LAST_DAY,maxCount=3)
        assertEquals(listOf("2027-01-31","2027-02-28","2027-03-31"),last.between(last.anchor,last.anchor.plusMonths(4)).map { it.date.toString() })
        val month=Recurrence("month",LocalDate.parse("2028-01-31"))
        assertEquals(listOf("2028-01-31","2028-02-29","2028-03-31","2028-04-30"),(0L..3L).map { month.dateAt(it).toString() })
        val leap=Recurrence("leap",LocalDate.parse("2024-02-29"),unit=RepeatUnit.YEARS)
        assertEquals(listOf("2024-02-29","2025-02-28","2026-02-28","2027-02-28","2028-02-29"),(0L..4L).map { leap.dateAt(it).toString() })
    }

    @Test fun countStartsAtFirstValidNthWeekdayAfterAnchor() {
        val rule=Recurrence("first-monday",LocalDate.parse("2027-01-20"),unit=RepeatUnit.MONTH_WEEKDAY,weekday=DayOfWeek.MONDAY,nth=1,maxCount=2)
        assertEquals(listOf("2027-02-01","2027-03-01"),rule.between(rule.anchor,LocalDate.parse("2027-05-01")).map { it.date.toString() })
        assertEquals("2027-02-01",rule.dateAt(0).toString())
    }

    @Test fun everySupportedNthWeekdayMatchesCalendarDates() {
        val anchor=LocalDate.parse("2027-01-01")
        val cases=listOf(
            1 to listOf("2027-01-01","2027-02-05"),
            2 to listOf("2027-01-08","2027-02-12"),
            3 to listOf("2027-01-15","2027-02-19"),
            4 to listOf("2027-01-22","2027-02-26"),
            -1 to listOf("2027-01-29","2027-02-26")
        )
        for((nth,expected) in cases) {
            val rule=Recurrence("friday-$nth",anchor,unit=RepeatUnit.MONTH_WEEKDAY,weekday=DayOfWeek.FRIDAY,nth=nth,maxCount=2)
            assertEquals("nth=$nth",expected,rule.between(anchor,anchor.plusMonths(4)).map { it.date.toString() })
        }
    }

    @Test fun periodsRespectIntervalEndCountAndWindow() {
        val anchor=LocalDate.parse("2027-01-01")
        val cases=listOf(
            RepeatUnit.DAYS to listOf("2027-01-01","2027-01-03","2027-01-05"),
            RepeatUnit.WEEKS to listOf("2027-01-01","2027-01-15","2027-01-29"),
            RepeatUnit.MONTHS to listOf("2027-01-01","2027-03-01","2027-05-01"),
            RepeatUnit.YEARS to listOf("2027-01-01","2029-01-01","2031-01-01"),
            RepeatUnit.MONTH_WEEKDAY to listOf("2027-01-29","2027-03-26","2027-05-28"),
            RepeatUnit.MONTH_LAST_DAY to listOf("2027-01-31","2027-03-31","2027-05-31")
        )
        for((unit,expected) in cases) {
            val rule=Recurrence(unit.name,anchor,every=2,unit=unit,maxCount=3)
            assertEquals(unit.name,expected,rule.between(anchor,anchor.plusYears(10)).map { it.date.toString() })
            val last=LocalDate.parse(expected[1])
            assertEquals(unit.name,expected.take(2),rule.copy(end=last).between(anchor,anchor.plusYears(10)).map { it.date.toString() })
            assertEquals(unit.name,expected.drop(1),rule.between(LocalDate.parse(expected.first()).plusDays(1),anchor.plusYears(10)).map { it.date.toString() })
        }
    }

    @Test fun localGapUsesFirstValidTimeAndRepeatedTimeUsesEarlierOffset() {
        val zone=ZoneId.of("America/New_York")
        val gap=Recurrence("gap",LocalDate.parse("2027-03-14"),LocalTime.of(2,30),zone,unit=RepeatUnit.DAYS,maxCount=1)
        val repeat=Recurrence("repeat",LocalDate.parse("2027-11-07"),LocalTime.of(1,30),zone,unit=RepeatUnit.DAYS,maxCount=1)
        val occurrence=gap.between(gap.anchor,gap.anchor).single()
        assertEquals(Instant.parse("2027-03-14T07:00:00Z"),occurrence.dueAt)
        assertEquals("gap:2027-03-14:02:30",occurrence.key)
        assertEquals(Instant.parse("2027-11-07T05:30:00Z"),repeat.between(repeat.anchor,repeat.anchor).single().dueAt)
    }
}
