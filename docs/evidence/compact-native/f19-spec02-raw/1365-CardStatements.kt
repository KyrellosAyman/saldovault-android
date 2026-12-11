package com.saldovault.app.integration

import androidx.room.withTransaction
import com.saldovault.app.data.*
import com.saldovault.core.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.*
import java.util.UUID

class CardStatements(private val repo:VaultRepository) {
    suspend fun configure(account:String,cycle:CardCycle)=repo.db.withTransaction {
        require(repo.dao.accounts().any { it.id==account&&it.type=="LIABILITY" })
        repo.dao.document(DocumentRow("card:$account","card",JSONObject().put("account",account).put("statementDay",cycle.statementDay).put("dueDay",cycle.dueDay).put("limit",cycle.creditLimit).toString()))
    }
    suspend fun save(id:String,account:String,date:LocalDate,due:LocalDate,total:Long,minimum:Long?)=repo.db.withTransaction {
        require(date<=LocalDate.now(repo.metadata(listOf("setting")).homeZone())) { "Statement date cannot be in the future." }
        require(due>date) { "Due date must be after the statement date." }
        require(total>=0&&(minimum==null||minimum in 0..total)) { "Use a non-negative statement balance and a minimum no greater than that balance." }
        val a=repo.dao.accounts().first { it.id==account };require(a.type=="LIABILITY"&&!a.archived)
        val old=repo.dao.document(id);require(old==null||old.kind=="statement"&&JSONObject(old.payload).getString("account")==account) { "Statement identity belongs to another account" };val allocations=old?.let { JSONObject(it.payload).getJSONArray("allocations") }?:JSONArray()
        val j=JSONObject().put("account",account).put("currency",a.currency).put("date",date.toString()).put("due",due.toString()).put("total",total).put("minimum",minimum).put("allocations",allocations)
        require(paid(repo.snapshot(),j)<=total) { "Undo excess statement allocations before reducing this balance" }
        if(old!=null)repo.dao.document(DocumentRow("statementRevision:$id:${UUID.randomUUID()}","statementRevision",old.payload))
        repo.dao.document(DocumentRow(id,"statement",j.toString()))
    }
    suspend fun link(statement:String,entry:String,expectedMinor:Long?=null)=repo.db.withTransaction {
        val s=repo.snapshot();val row=requireNotNull(repo.dao.document(statement));require(row.kind=="statement");val j=JSONObject(row.payload)
        val list=j.getJSONArray("allocations")
        list.objects().firstOrNull { it.getString("entry")==entry&&!it.optBoolean("voided") }?.let { existing->
            require(expectedMinor==null||existing.getLong("minor")==expectedMinor&&paymentCredit(s,j.getString("account"),entry)>0) { "Repayment details changed. Cancel and review the allocation again." }
            return@withTransaction
        }
        val credit=paymentCredit(s,j.getString("account"),entry);require(credit>0) { "Choose a confirmed card repayment" }
        val amount=allocationAmount(s,j,entry);require(amount>0) { "This payment is already allocated" }
        require(expectedMinor==null||expectedMinor==amount) { "Repayment details changed. Cancel and review the allocation again." }
        list.put(JSONObject().put("id",UUID.randomUUID().toString()).put("entry",entry).put("minor",amount).put("at",System.currentTimeMillis()).put("voided",false))
        repo.dao.document(row.copy(payload=j.toString(),updatedAt=System.currentTimeMillis()))
    }
    suspend fun unlink(statement:String,allocation:String)=repo.db.withTransaction {
        val row=requireNotNull(repo.dao.document(statement));require(row.kind=="statement");val j=JSONObject(row.payload)
        val a=j.getJSONArray("allocations").objects().first { it.getString("id")==allocation };if(a.optBoolean("voided"))return@withTransaction
        a.put("voided",true).put("voidedAt",System.currentTimeMillis())
        repo.dao.document(row.copy(payload=j.toString(),updatedAt=System.currentTimeMillis()))
    }
    companion object {
        fun allocationAmount(s:VaultState,j:JSONObject,entry:String):Long {
            if(j.getJSONArray("allocations").objects().any { it.getString("entry")==entry&&!it.optBoolean("voided") })return 0
            val account=j.getString("account");val credit=paymentCredit(s,account,entry)
            if(credit<=0)return 0
            val reserved=s.docs("statement").map { JSONObject(it.payload) }.filter { it.getString("account")==account }.flatMap { it.getJSONArray("allocations").objects() }.filter { it.getString("entry")==entry&&!it.optBoolean("voided") }.fold(0L){n,p->Math.addExact(n,p.getLong("minor"))}
            return minOf(Math.subtractExact(credit,reserved),Math.subtractExact(j.getLong("total"),paid(s,j))).coerceAtLeast(0)
        }
        fun paymentCredit(s:VaultState,account:String,entry:String):Long {
            val e=s.entries.firstOrNull { it.id==entry }?:return 0
            if(e.kind !in setOf(EntryKind.TRANSFER,EntryKind.INCOME,EntryKind.INSTALLMENT)||s.entries.any { it.reversesId==entry })return 0
            return e.postings.filter { it.accountId==account&&it.signedMinor>0 }.fold(0L){n,p->Math.addExact(n,p.signedMinor)}
        }
        fun paid(s:VaultState,j:JSONObject)=j.getJSONArray("allocations").objects().filter { !it.optBoolean("voided")&&paymentCredit(s,j.getString("account"),it.getString("entry"))>0 }.fold(0L){n,a->Math.addExact(n,a.getLong("minor"))}
        fun validate(s:VaultState) {
            val used=mutableMapOf<String,Long>()
            s.docs("card").forEach { row->val j=JSONObject(row.payload);require(s.accounts.any { it.id==j.getString("account")&&it.type=="LIABILITY" });CardCycle(j.getInt("statementDay"),j.getInt("dueDay"),if(j.isNull("limit"))null else j.getLong("limit")) }
            s.docs("statement").forEach { row->
                val j=JSONObject(row.payload);val a=s.accounts.first { it.id==j.getString("account") };require(a.type=="LIABILITY"&&a.currency==j.getString("currency"));require(LocalDate.parse(j.getString("due"))>LocalDate.parse(j.getString("date")))
                require(j.getLong("total")>=0&&(j.isNull("minimum")||j.getLong("minimum") in 0..j.getLong("total")))
                j.getJSONArray("allocations").objects().forEach { p->
                    require(p.getLong("minor")>0&&s.entries.any { it.id==p.getString("entry") })
                    if(!p.optBoolean("voided")) {
                        val entry=p.getString("entry");val original=s.entries.first { it.id==entry };require(original.kind in setOf(EntryKind.TRANSFER,EntryKind.INCOME,EntryKind.INSTALLMENT));val originalCredit=original.postings.filter { it.accountId==a.id&&it.signedMinor>0 }.fold(0L){n,posting->Math.addExact(n,posting.signedMinor)};require(p.getLong("minor")<=originalCredit)
                        val credit=paymentCredit(s,a.id,entry);val key="${a.id}:$entry"
                        if(credit>0){used[key]=Math.addExact(used[key]?:0,p.getLong("minor"));require(used.getValue(key)<=credit)}
                    }
                }
                require(paid(s,j)<=j.getLong("total"))
            }
        }
    }
}
