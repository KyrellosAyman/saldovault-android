package com.saldovault.core

import java.time.Duration
import java.time.Instant

/**
 * Turns a reviewed spoken/captured candidate into a balanced own-account transfer. Pure and deterministic so it can be
 * tested on a JVM. Direction is always chosen by the user (from/to); nothing here infers it from words or aliases.
 */
object CaptureTransfer {
    /** The candidate id is the idempotency key: the same candidate can never post two transfers. */
    fun build(entryId:String,candidateId:String,evidenceId:String?,from:Account,to:Account,debit:Money,received:Money?,at:Instant,note:String,fxSnapshotId:String?):JournalEntry {
        require(!from.archived&&!to.archived) { "Restore the account before using it." }
        require(from.id!=to.id) { "Choose two different accounts." }
        require(debit.minor>0&&debit.currency==from.currency) { "Enter the amount in the source account currency." }
        val credit=if(from.currency==to.currency) debit else requireNotNull(received) { "Enter the amount received in the destination currency." }
        require(credit.currency==to.currency&&credit.minor>0) { "Enter the amount received in the destination currency." }
        return Ledger.transfer(entryId,candidateId,from,to,debit,credit,at,note,null,null,fxSnapshotId).copy(evidenceId=evidenceId)
    }
    /** Suggestions only (never proof): an existing, unreversed transfer between the same two accounts, same amounts, within 24 hours. */
    fun possibleDuplicates(entries:List<JournalEntry>,from:Account,to:Account,debit:Money,at:Instant):List<JournalEntry> {
        val reversed=entries.mapNotNull { it.reversesId }.toSet()
        return entries.filter { e->e.kind==EntryKind.TRANSFER&&e.id !in reversed&&Duration.between(e.occurredAt,at).abs()<Duration.ofHours(24)&&
            e.postings.any { it.accountId==from.id&&it.signedMinor==-debit.minor&&it.currency==debit.currency }&&e.postings.any { it.accountId==to.id&&it.signedMinor>0 } }
            .sortedBy { Duration.between(it.occurredAt,at).abs() }
    }
}
