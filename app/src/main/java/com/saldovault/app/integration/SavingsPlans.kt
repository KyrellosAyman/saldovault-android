package com.saldovault.app.integration

import androidx.room.withTransaction
import com.saldovault.app.data.*
import com.saldovault.core.*
import org.json.JSONObject

class SavingsPlans(private val repo:VaultRepository) {
    suspend fun budget(id:String,name:String,target:Money,account:String?,category:String?)=repo.db.withTransaction {
        require(name.isNotBlank()&&name.length<=80&&target.minor>0)
        val s=repo.metadata(listOf("category"));if(account!=null)require(s.accounts.any { it.id==account&&it.type in listOf("ASSET","LIABILITY")&&!it.archived })
        if(category!=null)require(s.categoryRows().any { it.id==category })
        repo.dao.document(DocumentRow(id,"budgets",JSONObject().put("name",name.trim()).put("target",target.minor).put("currency",target.currency.name).put("account",account).put("category",category).toString()))
    }
    suspend fun goal(id:String,name:String,target:Money,allocated:Long,account:String)=repo.db.withTransaction {
        require(name.isNotBlank()&&name.length<=80&&target.minor>0&&allocated in 0..target.minor)
        val s=repo.snapshot();require(s.accounts.any { it.id==account&&it.type=="ASSET"&&!it.archived&&it.currency==target.currency.name })
        val other=s.docs("goals").filter { it.id!=id }.map { JSONObject(it.payload) }.filter { it.optional("account")==account }.map { it.optLong("allocated",0) }
        require(allocated<=FinancialReports.goalCapacity(s.balance(account),other)){"This account does not have enough unallocated savings"}
        repo.dao.document(DocumentRow(id,"goals",JSONObject().put("name",name.trim()).put("target",target.minor).put("allocated",allocated).put("currency",target.currency.name).put("account",account).toString()))
    }
}
