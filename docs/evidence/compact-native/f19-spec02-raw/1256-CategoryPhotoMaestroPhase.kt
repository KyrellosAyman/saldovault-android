package com.saldovault.app

import android.os.Build
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Select prepare and verifyAndRestore separately around the declared synthetic Maestro flow. */
class CategoryPhotoMaestroPhase {
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private fun fixture():File {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,24}").matches(label))
        return File(context.filesDir,"qa-category-photo-$label.json")
    }
    private fun rowJson(row:DocumentRow)=JSONObject().put("id",row.id).put("kind",row.kind).put("payload",row.payload).put("updatedAt",row.updatedAt)
    private fun row(j:JSONObject)=DocumentRow(j.getString("id"),j.getString("kind"),j.getString("payload"),j.getLong("updatedAt"))
    private fun asset()=CategoryAssets.prepare(instrumentation.context.assets.open("qa-category-blue.png").use { it.readBytes() })
    @Test fun prepare():Unit=runBlocking {
        val file=fixture();check(!file.exists())
        repo.db.withTransaction {
            val state=repo.snapshot();check(state.userAccounts().map { it.id }.toSet()==setOf("survey-egp","survey-eur"))
            check(state.entries.map { it.idempotencyKey }.toSet()==setOf("opening:survey-egp","opening:survey-eur","survey-lunch-v1"))
            check(state.balance("survey-egp")==96500L&&state.balance("survey-eur")==10000L)
            check(state.setting("appLock","true")=="false"&&state.setting("privacyScreen","true")=="false")
            InstrumentationRegistry.getArguments().getString("categoryName")?.let { name->check(name.startsWith("F14 GUI ")&&name.length<=60&&state.categoryRows().none { it.english==name }) }
            val old=state.documents.single { it.id=="transport"&&it.kind=="category" };val revision=state.categoryRows().single { it.id=="transport" }.revision
            check(state.documents.none { it.id==asset().id||it.id in (revision..revision+1).map { n->"categoryRevision:transport:$n" } })
            val settings=JSONObject();for(key in listOf("language","theme"))settings.put(key,repo.dao.document("setting:$key")?.let(::rowJson)?:JSONObject.NULL)
            file.writeText(JSONObject().put("fingerprint",repo.fingerprint()).put("category",rowJson(old)).put("appearance",settings).toString())
        }
    }
    @Test fun verifyAndRestore():Unit=runBlocking {
        val file=fixture();check(file.isFile);val baseline=JSONObject(file.readText());val old=row(baseline.getJSONObject("category"))
        val previous=VaultState(documents=listOf(old)).categoryRows().single();val image=asset();var saves=0
        repo.db.withTransaction {
            val current=repo.snapshot().categoryRows().single { it.id=="transport" };saves=current.revision-previous.revision
            check(saves in 0..2);assertEquals(if(saves==0)previous else previous.copy(icon=image.id,revision=previous.revision+saves),current)
            for(offset in 0 until saves) {
                val id="categoryRevision:transport:${previous.revision+offset}";val history=requireNotNull(repo.dao.document(id));assertEquals("categoryRevision",history.kind)
                val historical=VaultState(documents=listOf(DocumentRow("transport","category",history.payload))).categoryRows().single()
                assertEquals(if(offset==0)previous else previous.copy(icon=image.id,revision=previous.revision+offset),historical)
                repo.dao.deleteDocument(id)
            }
            val stored=repo.dao.document(image.id);if(saves>0)assertNotNull("Saved category has no image",stored)
            stored?.let { assertEquals(image.copy(updatedAt=it.updatedAt),it);repo.dao.deleteDocument(image.id) }
            repo.dao.document(old)
            val appearance=baseline.getJSONObject("appearance")
            for(key in listOf("language","theme"))if(appearance.isNull(key))repo.dao.deleteDocument("setting:$key")else repo.dao.document(row(appearance.getJSONObject(key)))
        }
        assertEquals("GUI changed unrelated wallet rows",baseline.getString("fingerprint"),repo.fingerprint())
        File(context.filesDir,file.nameWithoutExtension+"-result.json").writeText(JSONObject().put("saves",saves).put("fullWalletRestored",true).put("fingerprint",baseline.getString("fingerprint")).toString())
        check(file.delete());assertEquals("Expected both actual GUI Saves;baseline restored even after an incomplete flow",2,saves)
    }
    @Test fun verifyCreatedCategoryAndRestore():Unit=runBlocking {
        val file=fixture();val baseline=JSONObject(file.readText())
        val name=requireNotNull(InstrumentationRegistry.getArguments().getString("categoryName"));require(name.startsWith("F14 GUI ")&&name.length<=60)
        var created=0
        repo.db.withTransaction {
            val state=repo.snapshot();val saved=state.categoryRows().filter { it.english==name };check(saved.size<=1);created=saved.size
            saved.singleOrNull()?.let { category->
                assertEquals(com.saldovault.core.Category(category.id,name,name,"lucide:wallet","#D9B76A",emptyList()),category)
                for(currency in com.saldovault.core.Currency.entries) {
                    val id="${category.id}:$currency";val account=state.accounts.single { it.id==id }
                    check(account.type=="EXPENSE"&&account.currency==currency.name&&state.entries.none { entry->entry.postings.any { it.accountId==id } })
                    repo.db.openHelper.writableDatabase.execSQL("DELETE FROM accounts WHERE id = ?",arrayOf(id))
                }
                repo.dao.deleteDocument(category.id)
            }
            val appearance=baseline.getJSONObject("appearance")
            for(key in listOf("language","theme"))if(appearance.isNull(key))repo.dao.deleteDocument("setting:$key")else repo.dao.document(row(appearance.getJSONObject(key)))
            assertEquals("New category GUI changed unrelated wallet rows",baseline.getString("fingerprint"),repo.fingerprint())
        }
        File(context.filesDir,file.nameWithoutExtension+"-result.json").writeText(JSONObject().put("created",created).put("fullWalletRestored",true).put("fingerprint",baseline.getString("fingerprint")).toString())
        check(file.delete());assertEquals("Expected one actual GUI category Save; baseline restored",1,created)
    }
    @Test fun restoreOwnedTreeJourneyCheckpoint():Unit=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val args=InstrumentationRegistry.getArguments()
        check(args.getString("f14OwnedAvd")=="SaldoVault_Categories_API36")
        val label=requireNotNull(args.getString("recoveryLabel"));require(Regex("[a-z0-9-]{1,24}").matches(label))
        val prefix=requireNotNull(args.getString("ownerPrefix"));require(Regex("f14-[a-f0-9-]{36}").matches(prefix))
        val source=File(context.filesDir,"qa-f14/$label/searchableTreeKeepsParentContextAndEmptyStateInFourModes/baseline.json")
        val original=JSONObject(source.readText());val output=File(context.filesDir,"qa-f14-recovery-$label.json");check(!output.exists())
        val owned=setOf("$prefix-root","$prefix-child")
        val documents=original.getJSONArray("documents").let { rows->(0 until rows.length()).map { row(rows.getJSONObject(it)) } }
        val appearance=setOf("setting:language","setting:theme","setting:appLock","setting:privacyScreen")
        fun records(rows:org.json.JSONArray)=(0 until rows.length()).map { rows.getJSONObject(it) }.associate { it.getString("id") to it.toString() }
        repo.db.withTransaction {
            val state=repo.snapshot();val exported=JSONObject(String(repo.exportJson()))
            val money=original.getJSONObject("financialPreimage");val accounts=records(money.getJSONArray("accounts"))
            assertEquals(records(money.getJSONArray("entries")),records(exported.getJSONArray("entries")))
            assertEquals(accounts,records(exported.getJSONArray("accounts")).filterKeys { it in accounts })
            assertEquals(documents.filterNot { it.id in appearance }.toSet(),state.documents.filterNot { it.id in appearance||it.id in owned }.toSet())
            assertEquals(owned,state.categoryRows().filter { it.id !in documents.map { row->row.id } }.map { it.id }.toSet())
            val extra=state.accounts.filter { it.id !in accounts }
            assertEquals(owned.flatMap { id->com.saldovault.core.Currency.entries.map { "$id:$it" } }.toSet(),extra.map { it.id }.toSet())
            extra.forEach { account->
                check(account.type=="EXPENSE"&&state.entries.none { entry->entry.postings.any { it.accountId==account.id } })
                repo.db.openHelper.writableDatabase.execSQL("DELETE FROM accounts WHERE id = ?",arrayOf(account.id))
            }
            repo.dao.clearDocuments();documents.forEach { repo.dao.document(it) }
            assertEquals(original.getString("fingerprint"),repo.fingerprint())
        }
        output.writeText(JSONObject().put("baseline",original.getString("fingerprint")).put("after",repo.fingerprint()).put("ownedCategoriesRemoved",2).put("ownedExpenseAccountsRemoved",6).put("exactWalletRestored",true).toString())
    }
    @Test fun verifyAbandonedEditorAndRestore():Unit=runBlocking {
        val file=fixture();val baseline=JSONObject(file.readText())
        repo.db.withTransaction {
            assertEquals(row(baseline.getJSONObject("category")),repo.dao.document("transport"))
            assertNull("Unsaved image reached the vault",repo.dao.document(asset().id))
            val appearance=baseline.getJSONObject("appearance")
            for(key in listOf("language","theme"))if(appearance.isNull(key))repo.dao.deleteDocument("setting:$key")else repo.dao.document(row(appearance.getJSONObject(key)))
        }
        assertEquals("Abandoned editor changed wallet",baseline.getString("fingerprint"),repo.fingerprint())
        File(context.filesDir,file.nameWithoutExtension+"-result.json").writeText(JSONObject().put("unsavedImageAbsent",true).put("fullWalletRestored",true).put("fingerprint",baseline.getString("fingerprint")).toString())
        check(file.delete())
    }
    @Test fun restorationSurvivesUnrelatedRowMismatch():Unit=runBlocking {
        prepare()
        val file=fixture();val baseline=JSONObject(file.readText());val old=row(baseline.getJSONObject("category"))
        val previous=VaultState(documents=listOf(old)).categoryRows().single();val image=asset()
        val extra=DocumentRow("qa:photo:${java.util.UUID.randomUUID()}","qa","synthetic unrelated-row fault")
        try {
            repo.saveCategory(previous.copy(icon=image.id),image);repo.dao.document(extra)
            val failure=runCatching { verifyAndRestore() }.exceptionOrNull()
            assertTrue("Expected unrelated full-wallet mismatch",failure is AssertionError&&failure.message.orEmpty().contains("GUI changed unrelated wallet rows"))
            assertEquals("Owned category restoration was rolled back",old,repo.dao.document("transport"))
            assertNull(repo.dao.document(image.id));assertNull(repo.dao.document("categoryRevision:transport:${previous.revision}"))
            assertEquals(extra,repo.dao.document(extra.id));assertTrue("Failed guard lost recovery baseline",file.isFile)
        }finally {
            repo.dao.document(extra.id)?.let { assertEquals(extra,it);repo.dao.deleteDocument(extra.id) }
            if(file.exists())runCatching { verifyAndRestore() }
            assertEquals("Fault test did not restore its complete baseline",baseline.getString("fingerprint"),repo.fingerprint())
        }
    }
}
