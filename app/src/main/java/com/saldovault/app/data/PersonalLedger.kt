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
suspend fun VaultRepository.correctPayment(original:String,account:String,category:String,amount:Long,kind:EntryKind,note:String,at:Instant,reason:String,key:String,tags:List<String>)=db.withTransaction {
    if(dao.countKey("correction:$key")>0)return@withTransaction
    require(reason.isNotBlank()&&reason.length<=500)
    val s=snapshot();val old=s.entries.first { it.id==original }
    require(old.kind in setOf(EntryKind.EXPENSE,EntryKind.INCOME,EntryKind.REFUND)&&s.entries.none { it.reversesId==original }) { "This record needs its original correction workflow" }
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
