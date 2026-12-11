package com.saldovault.app.integration

import androidx.room.withTransaction
import com.saldovault.app.data.*
import com.saldovault.core.*
import org.json.JSONObject

class SavingsPlans(private val repo:VaultRepository) {
    suspend fun budget(id:String,name:String,target:Money,account:String?,category:String?,rollover:BudgetRollover=BudgetRollover.RESET,effective:java.time.YearMonth?=null)=repo.db.withTransaction {
        require(name.isNotBlank()&&name.length<=80) { "Use a name from 1 to 80 characters." }
        require(target.minor>0) { "Enter an amount greater than zero." }
        val s=repo.metadata(listOf("category","budgets","setting"))
        val now=java.time.YearMonth.now(s.homeZone());val month=effective?:now;require(month in now..now.plusMonths(1))
        if(account!=null)require(s.accounts.any { it.id==account&&it.type in listOf("ASSET","LIABILITY")&&!it.archived })
        if(category!=null)require(s.categoryRows().any { it.id==category&&it.archivedAt==null })
        val prior=repo.dao.document(id)
        val old=prior?.let { JSONObject(it.payload) }
        if(old!=null)require(old.getString("currency")==target.currency.name&&old.optional("account")==account&&old.optional("category")==category) { "Create a separate budget to change its currency or scope" }
        val rules=if(prior!=null)BudgetPlans.rules(prior).toMutableList()else mutableListOf()
        rules.removeAll { it.effective==month };rules+=BudgetRule(month,target.minor,rollover)
        val started=prior?.let { BudgetPlans.start(it) }?:month
        val j=JSONObject().put("name",name.trim()).put("target",target.minor).put("currency",target.currency.name).put("account",account).put("category",category).put("archived",old?.optBoolean("archived",false)?:false).put("startedMonth",started.toString()).put("rules",org.json.JSONArray(rules.sortedBy { it.effective }.map { JSONObject().put("effective",it.effective.toString()).put("target",it.target).put("rollover",it.rollover.name) }))
        if(prior!=null)repo.dao.document(DocumentRow("budgetRevision:$id:${java.util.UUID.randomUUID()}","budgetRevision",prior.payload))
        repo.dao.document(DocumentRow(id,"budgets",j.toString()))
    }
    suspend fun archive(id:String,archived:Boolean)=repo.db.withTransaction {
        val row=requireNotNull(repo.dao.document(id));require(row.kind in setOf("budgets","goals"))
        val j=JSONObject(row.payload)
        if(!archived&&row.kind=="goals") {
            val s=repo.snapshot();val account=j.getString("account")
            val other=s.docs("goals").filter { it.id!=id }.map { JSONObject(it.payload) }.filter { it.optional("account")==account&&!it.optBoolean("archived",false) }.map { it.optLong("allocated",0) }
            require(j.optLong("allocated",0)<=FinancialReports.goalCapacity(s.balance(account),other)) { "Review savings allocations before restoring this goal" }
        }
        repo.dao.document(DocumentRow("planRevision:$id:${java.util.UUID.randomUUID()}","planRevision",row.payload))
        repo.dao.document(row.copy(payload=j.put("archived",archived).toString(),updatedAt=System.currentTimeMillis()))
    }
    suspend fun goal(id:String,name:String,target:Money,allocated:Long,account:String)=repo.db.withTransaction {
        require(name.isNotBlank()&&name.length<=80) { "Use a name from 1 to 80 characters." }
        require(target.minor>0) { "Enter an amount greater than zero." }
        require(allocated in 0..target.minor) { "Allocate between zero and the target amount." }
        val s=repo.snapshot();require(s.accounts.any { it.id==account&&it.type=="ASSET"&&!it.archived&&it.currency==target.currency.name })
        val other=s.docs("goals").filter { it.id!=id }.map { JSONObject(it.payload) }.filter { it.optional("account")==account&&!it.optBoolean("archived",false) }.map { it.optLong("allocated",0) }
        require(allocated<=FinancialReports.goalCapacity(s.balance(account),other)){"This account does not have enough unallocated savings"}
        repo.dao.document(DocumentRow(id,"goals",JSONObject().put("archived",repo.dao.document(id)?.let { JSONObject(it.payload).optBoolean("archived",false) }?:false).put("name",name.trim()).put("target",target.minor).put("allocated",allocated).put("currency",target.currency.name).put("account",account).toString()))
    }
}
