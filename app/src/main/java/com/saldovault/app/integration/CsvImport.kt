package com.saldovault.app.integration

import com.saldovault.app.data.VaultRepository
import com.saldovault.app.data.ledgerTransaction
import com.saldovault.core.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.time.*
import java.util.UUID

class CsvImport(private val repo:VaultRepository) {
    suspend fun preview(text:String):ImportPreview {
        val s=repo.metadata(listOf("category","setting"))
        return TransactionCsv.parse(text,s.accounts.map { it.domain() },s.categoryRows(),LocalDate.now(s.homeZone()))
    }
    suspend fun commit(text:String,separatePayments:Boolean,reviewed:ImportPreview?=null):Int=repo.ledgerTransaction {
        val state=repo.metadata(listOf("category","setting","fx"))
        val zone=state.homeZone()
        val accounts=state.accounts.associate { it.id to it.domain() }
        val preview=TransactionCsv.parse(text,accounts.values.toList(),state.categoryRows(),LocalDate.now(zone))
        require(reviewed==null||preview==reviewed) { "The import preview changed. Reopen the file and review it again." }
        require(preview.issues.isEmpty()) { "Fix every row error before importing" }
        require(preview.transactions.isNotEmpty()) { "No transactions to import" }
        val alreadyPosted=preview.transactions.map { it.key }.chunked(500).flatMap { repo.dao.existingKeys(it) }.toSet()
        val pending=preview.transactions.filterNot { it.key in alreadyPosted }
        if(pending.isEmpty())return@ledgerTransaction 0
        val now=Instant.ofEpochMilli(Instant.now().toEpochMilli())
        val dated=pending.map { it to minOf(it.date.atTime(12,0).atZone(zone).toInstant(),now) }
        val matches=if(separatePayments)null else RecordMatcher.BatchIndex(repo.dao.activeImportCandidates(
            dated.minOf { it.second }.minusSeconds(86400).toEpochMilli(),dated.maxOf { it.second }.plusSeconds(86400).toEpochMilli()
        ).map { it.domain() },pending.map { it.accountId }.toSet())
        val rates=state.fxSnapshots()
        val quotes=mutableMapOf<Instant,FxSnapshot?>()
        val execution=currentCoroutineContext()
        val entries=dated.map { (row,at)->
            execution.ensureActive()
            require(matches?.contains(row.accountId,row.amount,row.kind,at)!=true) {
                "Row ${row.row} resembles an existing payment. Review it before choosing separate payments."
            }
            val currency=row.amount.currency
            val category=if(row.kind==EntryKind.INCOME)"income:$currency" else "${row.categoryId}:$currency"
            if(at !in quotes)quotes[at]=rates.filter { it.effectiveAt<=at&&!it.refreshDueAt(at) }
                .maxWithOrNull(compareBy<FxSnapshot> { it.effectiveAt }.thenBy { it.fetchedAt })
            Ledger.payment(UUID.randomUUID().toString(),row.key,accounts.getValue(row.accountId),accounts.getValue(category),
                row.amount,row.kind,row.note,at,quotes[at]?.id).also { matches?.add(it) }
        }
        repo.postImportedPayments(entries,accounts)
        entries.size
    }
}
