package com.saldovault.core

import java.math.BigInteger

data class ReimbursementSource(val cash: Posting, val category: Posting) {
    val amount: Long get() = kotlin.math.abs(cash.signedMinor)
}

object Reimbursements {
    private const val accountPrefix = "managed:receivable:"
    private const val keyPrefix = "reimbursement:"
    const val outlayNote = "Reimbursable share"
    const val repaymentNote = "Repayment allocation"

    fun ownsAccount(id: String) = id.startsWith(accountPrefix)
    fun ownsJournal(key: String) = key.startsWith(keyPrefix)
    fun key(operation: String) = "$keyPrefix$operation"
    fun account(outlayId: String, currency: Currency) =
        Account("$accountPrefix$outlayId", "Reimbursements", currency, AccountType.ASSET)

    fun source(entry: JournalEntry, accounts: Map<String, Account>, outlay: Boolean): ReimbursementSource? {
        val kind = if (outlay) entry.kind == EntryKind.EXPENSE else entry.kind in setOf(EntryKind.INCOME, EntryKind.REFUND)
        if (!kind || entry.reversesId != null || entry.postings.size != 2) return null
        val cash = entry.postings.singleOrNull {
            val account = accounts[it.accountId]
            account?.type in Ledger.userTypes && !Ledger.isManagedAccountId(it.accountId)
        } ?: return null
        val category = entry.postings.single { it !== cash }
        val categoryType = if (entry.kind == EntryKind.INCOME) AccountType.INCOME else AccountType.EXPENSE
        if (accounts[category.accountId]?.type != categoryType || category.currency != cash.currency ||
            cash.signedMinor == Long.MIN_VALUE || category.signedMinor != -cash.signedMinor ||
            (if (outlay) cash.signedMinor >= 0 else cash.signedMinor <= 0)) return null
        return ReimbursementSource(cash, category)
    }

    fun adjustment(id: String, operation: String, outlayId: String, entry: JournalEntry,
        source: ReimbursementSource, amount: Long): JournalEntry {
        val outlay = entry.id == outlayId
        require(if (outlay) entry.kind == EntryKind.EXPENSE && amount in 1..source.amount
            else entry.kind in setOf(EntryKind.INCOME, EntryKind.REFUND) && amount == source.amount)
        val currency = source.cash.currency
        val receivable = account(outlayId, currency)
        val receivableDelta = if (outlay) amount else -amount
        // The zero cash posting keeps account-filtered reports tied to the original cash movement.
        val postings = listOf(Posting(receivable.id, receivableDelta, currency),
            source.category.copy(signedMinor = -receivableDelta), source.cash.copy(signedMinor = 0))
        return JournalEntry(id, key(operation), EntryKind.ADJUSTMENT, entry.occurredAt,
            if (outlay) outlayNote else repaymentNote, postings, entry.fxSnapshotId)
    }

    fun remaining(share: Long, repayments: Iterable<Long>): Long {
        require(share > 0 && repayments.all { it > 0 })
        val total = repayments.sumOf { BigInteger.valueOf(it) }
        require(total <= BigInteger.valueOf(share)) { "Repayment exceeds the outstanding amount." }
        return share - total.toLong()
    }
}
