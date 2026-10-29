package com.saldovault.core

import java.time.*
import java.time.temporal.TemporalAdjusters

enum class RepeatUnit { DAYS, WEEKS, MONTHS, YEARS, MONTH_WEEKDAY }
data class Recurrence(
    val id: String, val anchor: LocalDate, val time: LocalTime = LocalTime.of(9,0),
    val zone: ZoneId = ZoneId.of("Africa/Cairo"), val every: Int = 1,
    val unit: RepeatUnit = RepeatUnit.MONTHS, val weekday: DayOfWeek = DayOfWeek.FRIDAY,
    val nth: Int = -1, val end: LocalDate? = null, val maxCount: Int? = null
) {
    init { require(id.isNotBlank() && every in 1..365 && nth in listOf(-1,1,2,3,4)); require(end == null || end >= anchor); require(maxCount == null || maxCount > 0) }
    fun dateAt(index: Long): LocalDate {
        require(index >= 0)
        val n = Math.multiplyExact(index, every.toLong())
        return when(unit) {
            RepeatUnit.DAYS -> anchor.plusDays(n)
            RepeatUnit.WEEKS -> anchor.plusWeeks(n)
            RepeatUnit.MONTHS -> YearMonth.from(anchor).plusMonths(n).let { it.atDay(minOf(anchor.dayOfMonth,it.lengthOfMonth())) }
            RepeatUnit.YEARS -> anchor.plusYears(n)
            RepeatUnit.MONTH_WEEKDAY -> YearMonth.from(anchor).plusMonths(n).atDay(1).let {
                if(nth == -1) it.with(TemporalAdjusters.lastInMonth(weekday)) else it.with(TemporalAdjusters.dayOfWeekInMonth(nth,weekday))
            }
        }
    }
    /** Bounded by the requested window; old daily schedules do not require replaying decades. */
    fun between(start: LocalDate, endInclusive: LocalDate, limit: Int = 500): List<Occurrence> {
        require(endInclusive >= start && limit in 1..10000)
        if(end != null && start > end) return emptyList()
        var low=0L;var high=1L
        while(dateAt(high) < start && high < 4_000_000L) high *= 2
        while(low < high) { val mid=(low+high)/2; if(dateAt(mid) < start) low=mid+1 else high=mid }
        val out=mutableListOf<Occurrence>();var i=low
        while(true) {
            val d=dateAt(i)
            if(d>endInclusive || end!=null&&d>end || maxCount!=null&&i>=maxCount) break
            if(d>=anchor) { require(out.size<limit) { "Occurrence window exceeds batch limit" }; out+=Occurrence("$id:$d:$time",d,d.atTime(time).atZone(zone).toInstant()) }
            i++
        }
        return out
    }
}
data class Occurrence(val key: String, val date: LocalDate, val dueAt: Instant)
data class Allocation(val id: String, val principalMinor: Long, val interestMinor: Long, val feesMinor: Long) {
    init { require(id.isNotBlank() && principalMinor>=0 && interestMinor>=0 && feesMinor>=0); require(total()>0) }
    fun total(): Long = Math.addExact(Math.addExact(principalMinor,interestMinor),feesMinor)
}
enum class InstallmentStatus { UPCOMING, DUE, OVERDUE, PARTIAL, PAID }
data class Installment(val key: String, val expectedMinor: Long, val dueAt: Instant, val allocations: List<Allocation> = emptyList()) {
    init { require(expectedMinor>0); require(allocations.map { it.id }.distinct().size==allocations.size); require(principalPaid()<=expectedMinor) }
    fun principalPaid(): Long = allocations.fold(0L) { n,a -> Math.addExact(n,a.principalMinor) }
    fun remaining(): Long = expectedMinor-principalPaid()
    fun allocate(a: Allocation): Installment {
        if(allocations.any { it.id==a.id }) { require(allocations.first { it.id==a.id }==a); return this }
        require(a.principalMinor<=remaining());return copy(allocations=allocations+a)
    }
    fun status(now: Instant): InstallmentStatus = when {
        remaining()==0L -> InstallmentStatus.PAID
        allocations.isNotEmpty() -> InstallmentStatus.PARTIAL
        now>dueAt -> InstallmentStatus.OVERDUE
        now==dueAt -> InstallmentStatus.DUE
        else -> InstallmentStatus.UPCOMING
    }
    fun shortfall(nativeBalance: Long, earlierCommitments: Long): Long {
        require(earlierCommitments>=0)
        return maxOf(0,Math.subtractExact(remaining(),Math.subtractExact(nativeBalance,earlierCommitments)))
    }
    fun warningDue(now: Instant, zone: ZoneId, leadDays: Long=7): Boolean = now >= dueAt.atZone(zone).minusDays(leadDays).toInstant() && remaining()>0
}
