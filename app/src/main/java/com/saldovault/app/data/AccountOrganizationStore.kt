package com.saldovault.app.data

import androidx.room.withTransaction
import com.saldovault.core.*
import org.json.JSONArray
import org.json.JSONObject

internal object AccountOrganizationStore {
    const val ID = "account-organization"
    const val KIND = "accountOrganization"
    fun read(state: VaultState): AccountOrganization {
        val row = state.docs(KIND).singleOrNull() ?: return AccountOrganization.defaults()
        require(row.id == ID)
        val json = JSONObject(row.payload)
        val groups = json.getJSONArray("groups").objects().map {
            AccountGroup(it.getString("id"), it.getString("name"), it.getBoolean("archived"))
        }
        val assignments = json.getJSONObject("assignments")
        return AccountOrganization(groups, assignments.keys().asSequence().associateWith(assignments::getString))
            .validate(state.accounts.filter { it.type in setOf("ASSET", "LIABILITY") }.map { it.id }.toSet())
    }
    fun validate(state: VaultState) {
        val rows = state.documents.filter { it.kind == KIND || it.id == ID }
        require(rows.size <= 1 && rows.all { it.id == ID && it.kind == KIND })
        read(state)
    }
    suspend fun update(repo: VaultRepository, change: (AccountOrganization) -> AccountOrganization) = repo.db.withTransaction {
        val state = repo.metadata(listOf(KIND))
        val result = change(read(state)).validate(state.accounts.filter { it.type in setOf("ASSET", "LIABILITY") }.map { it.id }.toSet())
        val payload = JSONObject().put("groups", JSONArray(result.groups.map { JSONObject().put("id", it.id).put("name", it.name).put("archived", it.archived) }))
            .put("assignments", JSONObject(result.assignments)).toString()
        repo.dao.document(DocumentRow(ID, KIND, payload))
    }
    fun groupFor(state: VaultState, account: AccountRow, organization: AccountOrganization): String {
        organization.assignments[account.id]?.let { return it }
        val methods = state.docs("instrument").mapNotNull { row -> JSONObject(row.payload).takeIf { it.optString("account") == account.id }?.optString("method") }
        if (ManualAssets.ownsAccount(account.id)) {
            val holder=state.docs("manualAsset").firstOrNull { JSONObject(it.payload).optString("account")==account.id }
            val kind=when(holder?.let { JSONObject(it.payload).optString("kind") }) { "GOLD"->"gold"; "DEPOSIT"->"savings"; "OTHER"->"other"; else->"investments" }
            return kind.takeIf { id->organization.groups.any { it.id==id&&!it.archived } }?:"other"
        }
        val inferred=when {
            account.type == "LIABILITY" && ("CREDIT" in methods || state.docs("statement").any { JSONObject(it.payload).optString("account")==account.id }) -> "credit"
            account.type == "LIABILITY" -> "loan"
            "CASH" in methods -> "cash"
            Ledger.isManagedAccountId(account.id) -> "other"
            else -> "bank"
        }
        return inferred.takeIf { id->organization.groups.any { it.id==id&&!it.archived } }?:"other"
    }
}
