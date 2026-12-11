package com.saldovault.app.integration

import com.saldovault.app.data.VaultRepository
import com.saldovault.app.data.ledgerTransaction
import com.saldovault.core.*
import java.time.*

class CsvImport(private val repo:VaultRepository) {
    suspend fun preview(text:String):ImportPreview {
        val s=repo.metadata(listOf("category","setting"))
        return TransactionCsv.parse(text,s.accounts.map { it.domain() },s.categoryRows(),LocalDate.now(s.homeZone()))
    }
    suspend fun commit(text:String,separatePayments:Boolean):Int=repo.ledgerTransaction {
        val zone=repo.metadata(listOf("setting")).homeZone()
        val preview=preview(text);require(preview.issues.isEmpty()) { "Fix every row error before importing" };require(preview.transactions.isNotEmpty()) { "No transactions to import" }
        var added=0
        for(row in preview.transactions) {
            if(repo.dao.countKey(row.key)>0)continue
            val at=row.date.atTime(12,0).atZone(zone).toInstant().let { minOf(it,Instant.now()) }
            val matches=repo.possiblePayments(row.accountId,row.amount,row.kind,at)
            require(matches.isEmpty()||separatePayments) { "Row ${row.row} resembles an existing payment. Review it before choosing separate payments." }
            repo.postPayment(row.accountId,row.categoryId?:"income",row.amount.minor,row.kind,row.note,at,row.key)
            added++
        }
        added
    }
}
