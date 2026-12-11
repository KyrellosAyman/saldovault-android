package com.saldovault.app.data

import androidx.room.withTransaction
import com.saldovault.core.*
import org.json.JSONObject

internal data class IncomeCategory(val id:String,val name:String,val archived:Boolean=false)
internal object IncomeCategories {
    private const val PREFIX="income-category-"
    private const val KIND="incomeCategory"
    fun read(s:VaultState):List<IncomeCategory> = s.docs(KIND).map { row ->
        val j=JSONObject(row.payload)
        IncomeCategory(row.id,j.getString("name"),j.getBoolean("archived"))
    }.sortedBy { it.name.lowercase() }
    fun validate(s:VaultState) {
        val categories=read(s)
        require(categories.all { it.id.startsWith(PREFIX)&&it.id.length>PREFIX.length&&it.name.isNotBlank()&&it.name.length<=80 })
        require(categories.map { it.name.lowercase() }.distinct().size==categories.size)
        val ids=categories.map { it.id }.toSet()
        require(s.documents.filter { it.id.startsWith(PREFIX) }.all { it.kind==KIND })
        require(s.accounts.filter { it.type=="INCOME"&&it.id.startsWith(PREFIX) }.all { it.id.removeSuffix(":${it.currency}") in ids })
        categories.forEach { c -> Currency.entries.forEach { currency ->
            require(s.accounts.any { it.id=="${c.id}:$currency"&&it.type=="INCOME"&&it.currency==currency.name&&!it.archived })
        } }
    }
    suspend fun save(repo:VaultRepository,id:String,name:String,archived:Boolean) = repo.db.withTransaction {
        require(id.startsWith(PREFIX)&&id.length>PREFIX.length&&name.trim().length in 1..80)
        val before=repo.metadata(listOf(KIND))
        require(read(before).none { it.id!=id&&it.name.equals(name.trim(),ignoreCase=true) }) { "A category with this name already exists" }
        require(repo.dao.document(id)?.kind in listOf(null,KIND))
        for(currency in Currency.entries) {
            val accountId="$id:$currency"
            val existing=before.accounts.firstOrNull { it.id==accountId }
            require(existing==null||existing.type=="INCOME"&&existing.currency==currency.name)
            if(existing==null)repo.dao.account(AccountRow(accountId,name.trim(),currency.name,"INCOME"))
            else repo.dao.updateAccount(existing.copy(name=name.trim()))
        }
        repo.dao.document(DocumentRow(id,KIND,JSONObject().put("name",name.trim()).put("archived",archived).toString()))
    }
    fun counterpart(s:VaultState,category:String,currency:Currency,original:JournalEntry?=null):String {
        if(!category.startsWith(PREFIX))return "income:$currency" // Existing SMS/voice/import paths use the original income bucket.
        require(read(s).any { it.id==category&&(!it.archived||original?.postings?.any { p->p.accountId=="$category:${p.currency}" }==true) }) { "Choose an active income category" }
        return "$category:$currency"
    }
}
