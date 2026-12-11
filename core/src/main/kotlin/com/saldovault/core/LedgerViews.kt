package com.saldovault.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/** A reporting month is named by its start month, even when it crosses into the next one. */
object LedgerPeriods {
    fun start(month: YearMonth, startDay: Int): LocalDate {
        require(startDay in 1..31)
        return month.atDay(minOf(startDay, month.lengthOfMonth()))
    }
    fun monthFor(date: LocalDate, startDay: Int): YearMonth {
        val month = YearMonth.from(date)
        return if (date < start(month, startDay)) month.minusMonths(1) else month
    }
    fun bounds(month: YearMonth, startDay: Int): ClosedRange<LocalDate> =
        start(month, startDay)..start(month.plusMonths(1), startDay).minusDays(1)
    fun weekStart(date: LocalDate, first: DayOfWeek): LocalDate = date.with(TemporalAdjusters.previousOrSame(first))
    fun weekdays(first: DayOfWeek): List<DayOfWeek> = (0L..6L).map(first::plus)
    fun calendar(month: YearMonth, first: DayOfWeek): List<List<LocalDate?>> {
        val offset = (month.atDay(1).dayOfWeek.value - first.value + 7) % 7
        val dates = List<LocalDate?>(offset) { null } + (1..month.lengthOfMonth()).map(month::atDay)
        return dates.chunked(7).map { it + List<LocalDate?>(7 - it.size) { null } }
    }
}

/** Group metadata is presentation-only; no group operation may change ledger postings. */
data class AccountGroup(val id: String, val name: String, val archived: Boolean = false)
data class AccountOrganization(val groups: List<AccountGroup>, val assignments: Map<String, String> = emptyMap()) {
    fun validate(accountIds: Set<String>): AccountOrganization {
        require(groups.size in 1..100)
        require(groups.all { it.id.isNotBlank() && it.name.isNotBlank() && it.name.length <= 80 })
        require(groups.map { it.id }.distinct().size == groups.size)
        require(groups.map { it.name.trim().lowercase() }.distinct().size == groups.size)
        require(assignments.keys.all { it in accountIds })
        require(assignments.values.all { id -> groups.any { it.id == id && !it.archived } })
        require(defaultGroups.all { default -> groups.any { it.id == default.id } })
        require(protectedIds.all { id -> groups.any { it.id == id && !it.archived } })
        return this
    }
    fun assign(account: String, group: String?): AccountOrganization = copy(assignments =
        if (group == null) assignments - account else assignments + (account to group))
    fun move(id: String, direction: Int): AccountOrganization {
        require(direction == -1 || direction == 1)
        val index = groups.indexOfFirst { it.id == id }
        require(index >= 0)
        val next = index + direction
        if (next !in groups.indices) return this
        return copy(groups = groups.toMutableList().apply { add(next, removeAt(index)) })
    }
    fun archive(id: String, archived: Boolean): AccountOrganization {
        require(groups.any { it.id == id })
        require(!archived || id !in protectedIds) { "Default groups cannot be archived" }
        require(!archived || id !in assignments.values) { "Move accounts out of this group first" }
        return copy(groups = groups.map { if (it.id == id) it.copy(archived = archived) else it })
    }
    companion object {
        val protectedIds = setOf("cash","bank","credit","debit","other")
        val defaultGroups = listOf(
            AccountGroup("cash", "Cash"), AccountGroup("bank", "Bank accounts"),
            AccountGroup("credit", "Credit cards"), AccountGroup("debit", "Debit cards"),
            AccountGroup("savings", "Savings"), AccountGroup("prepaid", "Prepaid"),
            AccountGroup("investments", "Investments"), AccountGroup("gold", "Gold"),
            AccountGroup("overdraft", "Overdrafts"), AccountGroup("loan", "Loans"),
            AccountGroup("insurance", "Insurance"), AccountGroup("other", "Other")
        )
        fun defaults() = AccountOrganization(defaultGroups)
    }
}

/** Positive and negative positions are independent; the net retains exact FX rounding. */
data class WealthBreakdown(val assets: Valuation, val liabilities: Valuation, val net: Valuation)
fun wealthBreakdown(balances: List<Money>, currency: Currency, rates: FxSnapshot?): WealthBreakdown = WealthBreakdown(
    Valuator.total(balances.filter { it.minor > 0 }, currency, rates),
    Valuator.total(balances.filter { it.minor < 0 }, currency, rates),
    Valuator.total(balances, currency, rates)
)
