package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class BackupCadenceTest {
    private val zone=ZoneId.of("Africa/Cairo")
    private val time=LocalTime.of(9,0)
    private fun at(date:String)=LocalDate.parse(date).atTime(time).atZone(zone).toInstant()
    @Test fun delayedWeeklyJobKeepsTwoWeekPhase(){assertEquals(at("2026-11-03"),BackupCadence.following(at("2026-10-20"),at("2026-10-29"),zone,time,"weekly",2,1))}
    @Test fun monthEndReturnsToDay31(){val feb=BackupCadence.following(at("2027-01-31"),at("2027-01-31"),zone,time,"monthly",1,31);assertEquals(at("2027-02-28"),feb);assertEquals(at("2027-03-31"),BackupCadence.following(feb,feb,zone,time,"monthly",1,31))}
    @Test fun longOfflinePeriodSkipsMissedCopiesWithoutDrift(){assertEquals(at("2026-11-07"),BackupCadence.following(at("2026-10-20"),at("2026-11-06"),zone,time,"daily",3,1))}
    @Test fun initialWeeklyChoosesRequestedWeekday(){assertEquals(at("2026-10-23"),BackupCadence.initial(at("2026-10-20"),zone,time,"weekly",1,DayOfWeek.FRIDAY,1))}
    @Test(expected=IllegalArgumentException::class) fun badPeriodRejected(){BackupCadence.following(at("2026-10-20"),at("2026-10-20"),zone,time,"daily",0,1)}
    @Test fun dailyKeepsLocalHourAcrossDst(){val ny=ZoneId.of("America/New_York");val first=LocalDate.parse("2026-10-31").atTime(time).atZone(ny).toInstant();val next=BackupCadence.following(first,first,ny,time,"daily",1,1);assertEquals(25L,Duration.between(first,next).toHours());assertEquals(time,next.atZone(ny).toLocalTime())}
}
