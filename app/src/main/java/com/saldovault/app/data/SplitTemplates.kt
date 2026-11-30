package com.saldovault.app.data

import androidx.room.withTransaction
import com.saldovault.core.Currency
import com.saldovault.core.Ledger
import com.saldovault.core.SplitMode
import com.saldovault.core.SplitTemplate
import com.saldovault.core.SplitTemplatePart
import org.json.JSONArray
import org.json.JSONObject

internal object SplitTemplates {
    private const val kind="splitTemplate"
    fun read(row:DocumentRow):SplitTemplate {
        val j=JSONObject(row.payload)
        val id=j.strictString("id")
        require(row.kind==kind&&row.id=="$kind:$id"&&j.strictLong("version")==1L)
        return SplitTemplate(id,j.strictString("name"),j.strictString("account"),Currency.valueOf(j.strictString("currency")),
            j.strictOptionalString("merchant"),SplitMode.valueOf(j.strictString("mode")),
            j.getJSONArray("parts").objects().map { SplitTemplatePart(it.strictString("category"),it.strictLong("value")) })
    }

    fun validate(state:VaultState,template:SplitTemplate) {
        val account=state.accounts.firstOrNull { it.id==template.accountId }?.domain()
        require(account!=null&&account.type in Ledger.userTypes&&!Ledger.isManagedAccountId(account.id)&&account.currency==template.currency)
        val categories=state.categoryRows().map { it.id }.toSet()
        require(template.parts.all { it.category in categories })
    }

    suspend fun save(repo:VaultRepository,template:SplitTemplate)=repo.db.withTransaction {
        validate(repo.metadata(listOf("category")),template)
        val payload=JSONObject().put("version",1).put("id",template.id).put("name",template.name).put("account",template.accountId)
            .put("currency",template.currency.name).put("merchant",template.merchant).put("mode",template.mode.name)
            .put("parts",JSONArray(template.parts.map { JSONObject().put("category",it.category).put("value",it.value) }))
        repo.dao.document(DocumentRow("$kind:${template.id}",kind,payload.toString()))
    }

    suspend fun remove(repo:VaultRepository,id:String)=repo.db.withTransaction {
        val row=repo.dao.document("$kind:$id")?:return@withTransaction
        require(row.kind==kind)
        repo.dao.deleteDocument(row.id)
    }
}
