package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class ReimbursementsTest {
    private val currency = Currency.EGP
    private val cash = Account("bank", "Bank", currency, AccountType.ASSET)
    private val dinner = Account("dinner:EGP", "Dinner", currency, AccountType.EXPENSE)
    private val income = Account("income:EGP", "Income", currency, AccountType.INCOME)
    private val receivable = Reimbursements.account("dinner", currency)
    private val accounts = listOf(cash, dinner, income, receivable).associateBy { it.id }
    private val day = Instant.parse("2026-11-01T13:00:00Z")

    private fun payment(id: String, amount: Long, kind: EntryKind, at: Instant = day) = Ledger.payment(
        id, id, cash, if (kind == EntryKind.INCOME) income else dinner, Money(amount, currency), kind,
        "Original $id", at, evidenceId = "evidence-$id")

    private fun link(source: JournalEntry, amount: Long, outlay: Boolean) = Reimbursements.adjustment(
        "journal-${source.id}", source.id, "dinner", source,
        checkNotNull(Reimbursements.source(source, accounts, outlay)), amount)

    @Test fun separatesGrossFromPersonalSpendingWithAccountAndCategoryFilters() {
        val original = payment("dinner", 60_000, EntryKind.EXPENSE)
        val entries = listOf(original, link(original, 40_000, outlay = true))
        entries.forEach { it.validate(accounts) }
        assertEquals(-60_000L, Ledger.balance(cash.id, entries))
        assertEquals(40_000L, Ledger.balance(receivable.id, entries))
        val date = LocalDate.parse("2026-11-01")
        val scope = ReportScope(date, date, cash.id, "dinner")
        val report = FinancialReports.spendingSummary(accounts.values.toList(), entries, emptyList(), currency, scope, ZoneOffset.UTC)
        assertEquals(20_000L, report.totals.expense.amount.minor)
        assertEquals(0L, report.totals.income.amount.minor)
        assertEquals("evidence-dinner", original.evidenceId)
    }

    @Test fun partialAndFinalRepaymentsSettleReceivableWithoutCountingCashTwice() {
        val original = payment("dinner", 60_000, EntryKind.EXPENSE)
        val first = payment("first", 10_000, EntryKind.INCOME, day.plusSeconds(86400))
        val second = payment("last", 30_000, EntryKind.REFUND, day.plusSeconds(172800))
        val entries = listOf(original, link(original, 40_000, true), first, link(first, 10_000, false),
            second, link(second, 30_000, false))
        entries.forEach { it.validate(accounts) }
        assertEquals(30_000L, Reimbursements.remaining(40_000, listOf(10_000)))
        assertEquals(0L, Reimbursements.remaining(40_000, listOf(10_000, 30_000)))
        assertEquals(0L, Ledger.balance(receivable.id, entries))
        assertEquals(-20_000L, Ledger.balance(cash.id, entries))
        val scope = ReportScope(LocalDate.parse("2026-11-01"), LocalDate.parse("2026-11-03"), cash.id)
        val report = FinancialReports.spendingSummary(accounts.values.toList(), entries, emptyList(), currency, scope, ZoneOffset.UTC)
        assertEquals(20_000L, report.totals.expense.amount.minor)
        assertEquals(0L, report.totals.income.amount.minor)
    }

    @Test fun unsupportedOrAmbiguousAmountsCannotBeAllocated() {
        assertThrows(IllegalArgumentException::class.java) { Reimbursements.remaining(Long.MAX_VALUE, listOf(Long.MAX_VALUE, 1)) }
        val first = payment("first", 12_000, EntryKind.INCOME)
        assertThrows(IllegalArgumentException::class.java) { link(first, 1_000, false) }
        val split = Ledger.splitPayment("split", "split", cash, listOf(dinner to Money(10, currency), dinner to Money(20, currency)), day, "")
        assertNull(Reimbursements.source(split, accounts, outlay = true))
        assertFalse(Ledger.isFundingAccount(receivable))
    }
}
