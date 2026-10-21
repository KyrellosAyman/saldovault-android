package com.saldovault.core

import java.time.*
import java.time.temporal.TemporalAdjusters

data class RetentionCopy(val id:String,val createdAt:Instant,val verified:Boolean)
data class RetentionPolicy(val daily:Int=7,val weekly:Int=4,val monthly:Int=12,val maxAgeDays:Int=0) {
    init { require(daily in 0..365&&weekly in 0..104&&monthly in 0..120&&maxAgeDays in 0..3650) }
}
object BackupRetention {
    /** Unknown/unverified copies are never removed. Always preserve the latest verified copy. */
    fun deletions(copies:List<RetentionCopy>,policy:RetentionPolicy,now:Instant,zone:ZoneId=ZoneId.of("Africa/Cairo")):Set<String> {
        require(copies.map { it.id }.distinct().size==copies.size)
        val verified=copies.filter { it.verified }.sortedWith(compareByDescending<RetentionCopy> { it.createdAt }.thenBy { it.id })
        if(verified.isEmpty())return emptySet()
        val kept=mutableSetOf(verified.first().id)
        fun retain(count:Int,bucket:(RetentionCopy)->Any) { verified.groupBy(bucket).values.take(count).forEach { kept+=it.first().id } }
        retain(policy.daily){it.createdAt.atZone(zone).toLocalDate()}
        retain(policy.weekly){it.createdAt.atZone(zone).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))}
        retain(policy.monthly){YearMonth.from(it.createdAt.atZone(zone))}
        val oldest=if(policy.maxAgeDays==0)null else now.minusSeconds(policy.maxAgeDays*86400L)
        return verified.filter { it.id!=verified.first().id&&(it.id !in kept||oldest!=null&&it.createdAt<oldest) }.map { it.id }.toSet()
    }
}
