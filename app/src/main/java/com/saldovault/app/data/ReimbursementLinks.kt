package com.saldovault.app.data

import com.saldovault.core.AccountType
import com.saldovault.core.EntryKind
import com.saldovault.core.JournalEntry
import com.saldovault.core.Reimbursements
import org.json.JSONObject
import java.util.UUID

internal data class ReimbursementLink(val operation: String, val outlay: String, val source: String,
    val minor: Long, val journal: String) {
    val isOutlay get() = outlay == source

    fun row() = DocumentRow("reimbursement:$operation", "reimbursement", JSONObject()
        .put("outlay", outlay).put("source", source).put("minor", minor).put("journal", journal).toString())
}

internal object ReimbursementLinks {
    private const val kind = "reimbursement"

    fun owns(row: DocumentRow) = row.kind == kind || row.id.startsWith("$kind:")

    fun links(state: VaultState) = state.documents.filter(::owns).map { row ->
        val body = JSONObject(row.payload)
        require(row.kind == kind && row.id.startsWith("$kind:") && body.keys().asSequence().toSet() ==
            setOf("outlay", "source", "minor", "journal"))
        val operation = row.id.removePrefix("$kind:")
        require(operation.isNotBlank())
        ReimbursementLink(operation, body.strictString("outlay"), body.strictString("source"),
            body.strictLong("minor"), body.strictString("journal"))
    }

    fun active(state: VaultState): List<ReimbursementLink> {
        val links = links(state)
        if (links.isEmpty()) return emptyList()
        val ids = state.entries.asSequence().filter { it.reversesId == null }.map { it.id }.toSet()
        val reversed = state.entries.mapNotNull { it.reversesId }.toSet()
        return links.filter { it.journal in ids && it.journal !in reversed }
    }

    fun validate(state: VaultState) {
        val links = links(state)
        val outlayIds = links.filter { it.isOutlay }.map { it.outlay }.toSet()
        val managed = state.accounts.filter { Reimbursements.ownsAccount(it.id) }.associate { it.id to it.domain() }
        val accounts = state.accounts.associate { it.id to it.domain() }
        val journal = state.entries.associateBy { it.id }
        val reversals = state.entries.filter { it.reversesId != null }.groupBy { it.reversesId }
        val owned = mutableSetOf<String>()
        val usedAccounts = mutableSetOf<String>()
        for (link in links) {
            require(link.outlay in outlayIds)
            val original = journal.getValue(link.outlay)
            val payment = requireNotNull(Reimbursements.source(original, accounts, outlay = true))
            val source = journal.getValue(link.source)
            val transaction = requireNotNull(Reimbursements.source(source, accounts, outlay = link.isOutlay))
            require(source.occurredAt >= original.occurredAt && transaction.cash.currency == payment.cash.currency)
            val account = Reimbursements.account(original.id, payment.cash.currency)
            require(managed[account.id] == account)
            usedAccounts.add(account.id)
            val adjusted = journal.getValue(link.journal)
            val expected = Reimbursements.adjustment(adjusted.id, link.operation, original.id, source, transaction, link.minor)
            require(adjusted.samePostingsAs(expected) && owned.add(adjusted.id))
            val undo = reversals[adjusted.id].orEmpty()
            require(undo.size <= 1)
            undo.singleOrNull()?.let { row ->
                require(row.note.isNotBlank() && row.kind == EntryKind.REVERSAL &&
                    row.samePostingsAs(adjusted.reversal(Reimbursements.key("undo:${link.operation}"), adjusted.occurredAt)
                        .copy(id = row.id, note = row.note)) && owned.add(row.id))
                require(reversals[row.id].isNullOrEmpty())
            }
        }
        require(managed.keys == usedAccounts)
        require(state.entries.none { entry -> (Reimbursements.ownsJournal(entry.idempotencyKey) ||
            entry.postings.any { Reimbursements.ownsAccount(it.accountId) }) && entry.id !in owned })
        val active = links.filter { reversals[it.journal].isNullOrEmpty() }
        require(active.map { it.source }.toSet().size == active.size)
        for ((_, group) in active.groupBy { it.outlay }) {
            val header = group.singleOrNull { it.isOutlay }
            require(header != null && group.all { reversals[it.source].isNullOrEmpty() })
            Reimbursements.remaining(header.minor, group.filterNot { it.isOutlay }.map { it.minor })
        }
    }

    private fun JournalEntry.samePostingsAs(expected: JournalEntry) =
        copy(postings = expected.postings) == expected && postings.groupingBy { it }.eachCount() ==
            expected.postings.groupingBy { it }.eachCount()
}

internal suspend fun VaultRepository.linkReimbursement(outlay: String, source: String, minor: Long,
    operation: String) = ledgerTransaction {
    require(operation.isNotBlank() && ':' !in operation)
    val before = snapshot()
    val known = ReimbursementLinks.links(before)
    known.firstOrNull { it.operation == operation }?.let { previous ->
        require(previous.outlay == outlay && previous.source == source && previous.minor == minor)
        return@ledgerTransaction
    }
    val active = ReimbursementLinks.active(before)
    require(active.none { it.source == source }) { "This transaction already has a reimbursement link." }
    val accounts = before.accounts.associate { it.id to it.domain() }
    val output = before.entries.first { it.id == outlay }
    val sourceEntry = before.entries.first { it.id == source }
    val payment = requireNotNull(Reimbursements.source(output, accounts, outlay = true))
    val actual = requireNotNull(Reimbursements.source(sourceEntry, accounts, outlay = outlay == source))
    require(before.entries.none { it.reversesId == source || it.reversesId == outlay })
    require(actual.cash.currency == payment.cash.currency && sourceEntry.occurredAt >= output.occurredAt)
    require(accounts.getValue(actual.cash.accountId).let { !it.archived } &&
        accounts.getValue(actual.category.accountId).let { !it.archived })
    val account = Reimbursements.account(outlay, payment.cash.currency)
    if (outlay != source) {
        val claim = active.single { it.outlay == outlay && it.isOutlay }
        val open = Reimbursements.remaining(claim.minor,
            active.filter { it.outlay == outlay && !it.isOutlay }.map { it.minor })
        require(minor in 1..open) { "Repayment exceeds the outstanding amount." }
    } else if (account.id !in accounts) {
        dao.account(AccountRow(account.id, account.name, account.currency.name, AccountType.ASSET.name))
    }
    val adjustment = Reimbursements.adjustment(UUID.randomUUID().toString(), operation, outlay, sourceEntry, actual, minor)
    dao.document(ReimbursementLink(operation, outlay, source, minor, adjustment.id).row())
    postManagedReimbursement(adjustment)
    ReimbursementLinks.validate(snapshot())
}

internal suspend fun VaultRepository.unlinkReimbursement(operation: String, reason: String) = ledgerTransaction {
    require(reason.isNotBlank() && reason.length <= 500) { "Enter a correction reason, up to 500 characters." }
    val state = snapshot()
    val links = ReimbursementLinks.active(state)
    val current = links.singleOrNull { it.operation == operation }
    if (current == null) {
        require(ReimbursementLinks.links(state).any { it.operation == operation })
        return@ledgerTransaction
    }
    require(!current.isOutlay || links.none { it.outlay == current.outlay && !it.isOutlay }) {
        "Undo repayment links before undoing this claim."
    }
    val entry = state.entries.first { it.id == current.journal }
    postManagedReimbursement(entry.reversal(Reimbursements.key("undo:$operation"), entry.occurredAt).copy(note = reason))
    ReimbursementLinks.validate(snapshot())
}
