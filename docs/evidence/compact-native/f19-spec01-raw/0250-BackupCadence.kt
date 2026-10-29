package com.saldovault.core

import java.time.*
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

object BackupCadence {
    private fun validate(unit:String,every:Int,day:Int){require(unit in listOf("daily","weekly","monthly")&&every in 1..365&&day in 1..31)}
    fun initial(after:Instant,zone:ZoneId,time:LocalTime,unit:String,every:Int,weekday:DayOfWeek,day:Int):Instant {
        validate(unit,every,day)
        var d=after.atZone(zone).toLocalDate()
        if(unit=="weekly")d=d.with(TemporalAdjusters.nextOrSame(weekday))
        if(unit=="monthly")d=YearMonth.from(d).let { it.atDay(minOf(day,it.lengthOfMonth())) }
        val candidate=d.atTime(time).atZone(zone).toInstant()
        return if(candidate>after)candidate else following(candidate,after,zone,time,unit,every,day)
    }
    fun following(scheduled:Instant,after:Instant,zone:ZoneId,time:LocalTime,unit:String,every:Int,day:Int):Instant {
        validate(unit,every,day)
        val base=scheduled.atZone(zone).toLocalDate();val now=after.atZone(zone).toLocalDate()
        var index=maxOf(1L,when(unit){"daily"->ChronoUnit.DAYS.between(base,now)/every;"weekly"->ChronoUnit.DAYS.between(base,now)/(7L*every);else->ChronoUnit.MONTHS.between(YearMonth.from(base),YearMonth.from(now))/every})
        fun at(i:Long):Instant {
            val d=when(unit){"daily"->base.plusDays(Math.multiplyExact(i,every.toLong()));"weekly"->base.plusWeeks(Math.multiplyExact(i,every.toLong()));else->YearMonth.from(base).plusMonths(Math.multiplyExact(i,every.toLong())).let { it.atDay(minOf(day,it.lengthOfMonth())) }}
            return d.atTime(time).atZone(zone).toInstant()
        }
        var result=at(index)
        while(result<=after){index++;result=at(index)}
        return result
    }
}
