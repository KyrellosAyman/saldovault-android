package com.saldovault.app

import com.saldovault.core.*
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class RecurringPreviewTest {
    private val anchor=LocalDate.of(2026,1,31)
    @Test fun allSevenPatternsPreviewAtMostThreeOriginalAnchoredDates() {
        for(unit in RepeatUnit.entries) {
            val r=Recurrence("preview",anchor,unit=unit,weekdays=setOf(DayOfWeek.MONDAY,DayOfWeek.FRIDAY))
            val actual=recurringPreview(r,anchor)
            assertEquals("$unit",3,actual.size)
            assertEquals((0L..2L).map(r::dateAt),actual.map { it.date })
        }
    }
    @Test fun oldDailyScheduleSeeksToTodayInsteadOfReplayingHistory() {
        val r=Recurrence("old",LocalDate.of(1900,1,1),unit=RepeatUnit.DAYS)
        val today=LocalDate.of(2026,10,28)
        assertEquals((0L..2L).map(today::plusDays),recurringPreview(r,today).map { it.date })
    }
    @Test fun sparse365YearScheduleIsBoundedAndKeepsOriginalAnchor() {
        val r=Recurrence("years",anchor,every=365,unit=RepeatUnit.YEARS)
        assertEquals(listOf(anchor,anchor.plusYears(365),anchor.plusYears(730)),recurringPreview(r,anchor).map { it.date })
    }
    @Test fun endAndCountCanLeaveFewerThanThreeDates() {
        val r=Recurrence("limited",anchor,unit=RepeatUnit.MONTHS,end=anchor.plusMonths(1))
        assertEquals(listOf(anchor,LocalDate.of(2026,2,28)),recurringPreview(r,anchor).map { it.date })
        assertEquals(1,recurringPreview(r.copy(maxCount=1),anchor).size)
        assertTrue(recurringPreview(r,anchor.plusYears(1)).isEmpty())
        assertTrue(recurringPreview(r.copy(end=null,maxCount=2),anchor.plusYears(1)).isEmpty())
    }
    @Test fun nthWeekdayAndSelectedDaysRespectOriginalPattern() {
        for(nth in listOf(1,2,3,4,-1)) {
            val r=Recurrence("nth",anchor,unit=RepeatUnit.MONTH_WEEKDAY,weekday=DayOfWeek.MONDAY,nth=nth)
            assertEquals((0L..2L).map(r::dateAt),recurringPreview(r,anchor).map { it.date })
        }
        val r=Recurrence("selected",anchor,every=365,unit=RepeatUnit.SELECTED_WEEKDAYS,weekdays=DayOfWeek.entries.toSet())
        assertEquals(3,recurringPreview(r,anchor.plusYears(1)).size)
    }
    @Test fun previewRetainsSavedZoneAndDueTime() {
        val r=Recurrence("zone",anchor,time=LocalTime.of(16,45),zone=ZoneId.of("Asia/Tokyo"))
        recurringPreview(r,anchor).forEach { assertEquals(r.time,it.dueAt.atZone(r.zone).toLocalTime()) }
    }
}
