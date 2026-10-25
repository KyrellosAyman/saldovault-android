package com.saldovault.app.data

import androidx.room.withTransaction
import com.saldovault.core.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

suspend fun VaultRepository.setEntryTags(entry:String,tags:List<String>)=db.withTransaction {
    requireNotNull(dao.entryById(entry)) { "Transaction no longer exists" }
    val valid=EntryTags.validate(tags)
    dao.document(DocumentRow("entrymeta:$entry","entrymeta",JSONObject().put("entry",entry).put("tags",JSONArray(valid)).toString()))
}

/** One atomic correction: preserve the original, reverse it, then post the reviewed replacement. */
suspend fun VaultRepository.correctPayment(original:String,account:String,category:String,amount:Long,kind:EntryKind,note:String,at:Instant,reason:String,key:String,tags:List<String>)=ledgerTransaction {
    if(dao.countKey("correction:$key")>0)return@ledgerTransaction
    require(reason.isNotBlank()&&reason.length<=500) { "Enter a correction reason, up to 500 characters." }
    val s=snapshot();val old=s.entries.first { it.id==original }
    require(old.kind in setOf(EntryKind.EXPENSE,EntryKind.INCOME,EntryKind.REFUND)&&s.entries.none { it.reversesId==original }) { "This record needs its original correction workflow" }
    require(old.postings.count { p->s.accounts.any { it.id==p.accountId&&it.type=="EXPENSE" } }<=1) { "Use split correction to retain all categories" }
    if(kind==EntryKind.EXPENSE)require(s.categoryRows().any { it.id==category&&(it.archivedAt==null||old.postings.any { p->p.accountId=="$category:${p.currency}" }) }) { "Choose an active category" }
    reverse(original,reason)
    val a=s.accounts.first { it.id==account }.domain()
    require(kind in setOf(EntryKind.EXPENSE,EntryKind.INCOME,EntryKind.REFUND)&&amount>0)
    val counterpart=s.accounts.first { it.id==if(kind==EntryKind.INCOME)"income:${a.currency}"else"$category:${a.currency}" }.domain()
    val oldAccount=s.accounts.first { row->old.postings.any { it.accountId==row.id }&&row.type in listOf("ASSET","LIABILITY") }
    val sameDay=old.occurredAt.atZone(java.time.ZoneId.of("Africa/Cairo")).toLocalDate()==at.atZone(java.time.ZoneId.of("Africa/Cairo")).toLocalDate()
    val quote=if(oldAccount.currency==a.currency.name&&sameDay)old.fxSnapshotId else s.fxSnapshots().filter { it.effectiveAt<=at.plusSeconds(300) }.maxWithOrNull(compareBy<FxSnapshot>{it.effectiveAt}.thenBy{it.fetchedAt})?.id
    post(Ledger.payment(java.util.UUID.randomUUID().toString(),"correction:$key",a,counterpart,Money(amount,a.currency),kind,note,at,quote,old.evidenceId))
    setEntryTags(requireNotNull(dao.entryByKey("correction:$key")).id,tags)
    val replacement=requireNotNull(dao.entryByKey("correction:$key"))
    dao.document(DocumentRow("correction:$key","correction",JSONObject().put("original",original).put("corrected",replacement.id).put("reason",reason).put("at",System.currentTimeMillis()).toString()))
}


suspend fun VaultRepository.correctSplit(original:String,account:String,parts:List<Pair<String,Long>>,note:String,at:Instant,reason:String,key:String,tags:List<String>)=ledgerTransaction {
    if(dao.countKey("correction:$key")>0)return@ledgerTransaction
    require(reason.isNotBlank()&&reason.length<=500) { "Enter a correction reason, up to 500 characters." }
    require(parts.size in 1..100)
    val s=snapshot();val old=s.entries.first { it.id==original }
    require(old.kind==EntryKind.EXPENSE&&s.entries.none { it.reversesId==original })
    require(parts.all { (id,_)->s.categoryRows().any { it.id==id&&(it.archivedAt==null||old.postings.any { p->p.accountId=="$id:${p.currency}" }) } }) { "Choose an active category" }
    val a=s.accounts.first { it.id==account }.domain()
    val categories=parts.map { (id,amount)->s.accounts.first { it.id=="$id:${a.currency}" }.domain() to Money(amount,a.currency) }
    val oldAccount=s.accounts.first { row->old.postings.any { it.accountId==row.id }&&row.type in listOf("ASSET","LIABILITY") }
    val sameDay=old.occurredAt.atZone(java.time.ZoneId.of("Africa/Cairo")).toLocalDate()==at.atZone(java.time.ZoneId.of("Africa/Cairo")).toLocalDate()
    val quote=if(oldAccount.currency==a.currency.name&&sameDay)old.fxSnapshotId else s.fxSnapshots().filter { it.effectiveAt<=at.plusSeconds(300) }.maxWithOrNull(compareBy<FxSnapshot>{it.effectiveAt}.thenBy{it.fetchedAt})?.id
    val replacement=Ledger.splitPayment(java.util.UUID.randomUUID().toString(),"correction:$key",a,categories,at,note,quote).copy(evidenceId=old.evidenceId)
    reverse(original,reason);post(replacement);setEntryTags(replacement.id,tags)
    dao.document(DocumentRow("correction:$key","correction",JSONObject().put("original",original).put("corrected",replacement.id).put("reason",reason).put("at",System.currentTimeMillis()).toString()))
}
