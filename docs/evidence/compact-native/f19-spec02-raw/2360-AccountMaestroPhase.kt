package com.saldovault.app

import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.withTransaction
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Explicit prepare/Maestro/verify order on the fresh synthetic feature emulator only. */
class AccountMaestroPhase {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    @Test fun prepareAllocationJourney():Unit=runBlocking {
        marker();check(File(context.filesDir,"qa-card01-maestro-verified.json").isFile);val file=File(context.filesDir,"qa-card02-maestro.json");check(!file.exists())
        val s=repo.snapshot();assertEquals(19,s.entries.size);assertEquals("en",s.setting("language","en"));assertEquals("dark",s.setting("theme","dark"))
        val card=s.userAccounts().single { it.name=="ACC01 Card" }.id;assertEquals(-2450L,s.balance(card));assertEquals(2,s.docs("statement").size);assertTrue(s.docs("statement").all { JSONObject(it.payload).getJSONArray("allocations").length()==0 })
        val statement=s.docs("statement").single { JSONObject(it.payload).getLong("total")==1999L };val payment=s.entries.single { it.kind==EntryKind.TRANSFER&&it.postings.any { p->p.accountId==card&&p.signedMinor==50L } };assertTrue(s.entries.none { it.reversesId==payment.id })
        val bytes=repo.exportJson();val before=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) }
        before.put("allDocuments",JSONArray(s.documents.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt) })).put("card",card).put("statement",statement.id).put("payment",payment.id);file.writeText(before.toString())
    }
    @Test fun verifyAllocationsBeforeReversal():Unit=runBlocking { verifyAllocationJourney(false) }
    @Test fun verifyInterruptedReversalPreservesMoney():Unit=runBlocking {
        marker();val before=JSONObject(File(context.filesDir,"qa-card02-maestro.json").readText());val linked=JSONObject(File(context.filesDir,"qa-card02-maestro-linked.json").readText());val result=File(context.filesDir,"qa-card02-interrupted-verified.json");check(!result.exists())
        val s=repo.snapshot();assertEquals("ar",s.setting("language","en"));assertEquals("light",s.setting("theme","dark"));val originals=before.getJSONArray("entries").objects().map(JsonCodec::readEntry);assertEquals(19,s.entries.size);assertEquals(originals.sortedBy { it.id },s.entries.sortedBy { it.id })
        for(account in s.accounts)assertEquals(Ledger.balance(account.id,originals),s.balance(account.id))
        val row=s.documents.single { it.id==before.getString("statement") };assertEquals("statement",row.kind);assertEquals(linked.getString("statementPayload"),row.payload);assertEquals(linked.getLong("statementUpdatedAt"),row.updatedAt)
        val excluded=listOf(row.id,"setting:language","setting:theme");val docs=before.getJSONArray("allDocuments").objects()
        assertEquals(docs.filter { it.getString("id") !in excluded }.map { it.toString() }.sorted(),s.documents.filter { it.id !in excluded }.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt).toString() }.sorted())
        val bytes=repo.exportJson();val exported=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) };assertEquals(before.getJSONArray("accounts").objects().map { it.toString() }.sorted(),exported.getJSONArray("accounts").objects().map { it.toString() }.sorted())
        result.writeText(JSONObject().put("verified",true).put("noReversalPosted",true).put("originalEntries",19).put("statementCheckpointUnchanged",true).put("allMoneyAndOtherDocumentsUnchanged",true).toString())
    }
    @Test fun verifyReopenedStatementJourney():Unit=runBlocking { verifyAllocationJourney(true) }
    private suspend fun verifyAllocationJourney(reversed:Boolean) {
        marker();val before=JSONObject(File(context.filesDir,"qa-card02-maestro.json").readText());val result=File(context.filesDir,if(reversed)"qa-card02-maestro-verified.json"else"qa-card02-maestro-linked.json");check(!result.exists())
        val docs=before.getJSONArray("allDocuments").objects();val originals=before.getJSONArray("entries").objects().map(JsonCodec::readEntry);val payment=originals.single { it.id==before.getString("payment") };val statementId=before.getString("statement")
        repo.db.withTransaction {
            val s=repo.snapshot();assertEquals("en",s.setting("language","en"));assertEquals("dark",s.setting("theme","dark"));assertEquals(19+if(reversed)1 else 0,s.entries.size)
            assertEquals(originals.sortedBy { it.id },s.entries.filter { it.reversesId!=payment.id }.sortedBy { it.id })
            val extra=s.entries.filter { e->originals.none { it.id==e.id } }
            if(reversed) {
                check(File(context.filesDir,"qa-card02-maestro-linked.json").isFile);assertEquals(1,extra.size);val r=extra.single();assertEquals(payment.id,r.reversesId);assertEquals(EntryKind.REVERSAL,r.kind);assertEquals("Reversed: CARD02 incorrect repayment",r.note)
                val order=compareBy<Posting> { it.accountId }.thenBy { it.signedMinor };assertEquals(payment.postings.map { it.copy(signedMinor=Math.negateExact(it.signedMinor)) }.sortedWith(order),r.postings.sortedWith(order))
            }else assertTrue(extra.isEmpty())
            for(a in s.accounts) {
                val delta=if(reversed)payment.postings.filter { it.accountId==a.id }.fold(0L){n,p->Math.subtractExact(n,p.signedMinor)}else 0L
                assertEquals(Math.addExact(Ledger.balance(a.id,originals),delta),s.balance(a.id))
            }
            val row=s.documents.single { it.id==statementId };assertEquals("statement",row.kind);val j=JSONObject(row.payload);val allocations=j.getJSONArray("allocations").objects();assertEquals(2,allocations.size);assertEquals(2,allocations.map { it.getString("id") }.distinct().size)
            assertTrue(allocations.all { it.getString("entry")==payment.id&&it.getLong("minor")==50L&&it.getLong("at")>0 });assertTrue(allocations[0].getBoolean("voided"));assertTrue(allocations[0].getLong("voidedAt")>0);assertFalse(allocations[1].getBoolean("voided"));assertEquals(if(reversed)0L else 50L,com.saldovault.app.integration.CardStatements.paid(s,j))
            val old=JSONObject(docs.single { it.getString("id")==statementId }.getString("payload"));old.remove("allocations");val current=JSONObject(row.payload);current.remove("allocations");assertEquals(old.toString(),current.toString());com.saldovault.app.integration.CardStatements.validate(s)
            if(reversed) {
                val linked=JSONObject(File(context.filesDir,"qa-card02-maestro-linked.json").readText());assertEquals(linked.getString("statementPayload"),row.payload);assertEquals(linked.getLong("statementUpdatedAt"),row.updatedAt)
                for(id in listOf("setting:language","setting:theme")) {
                    check(repo.dao.document(id)==s.documents.singleOrNull { it.id==id });val original=docs.singleOrNull { it.getString("id")==id }
                    if(original==null)repo.dao.deleteDocument(id)else repo.dao.document(DocumentRow(id,original.getString("kind"),original.getString("payload"),original.getLong("updatedAt")))
                }
            }
            val bytes=repo.exportJson();val exported=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) };assertEquals(before.getJSONArray("accounts").objects().map { it.toString() }.sorted(),exported.getJSONArray("accounts").objects().map { it.toString() }.sorted())
            assertEquals(docs.filter { it.getString("id")!=statementId }.map { it.toString() }.sorted(),repo.dao.documents().filter { it.id!=statementId }.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt).toString() }.sorted())
            result.writeText(JSONObject().put("verified",true).put("reversed",reversed).put("originalEntries",19).put("newEntries",if(reversed)1 else 0).put("cardMinor",s.balance(before.getString("card"))).put("statementPaidMinor",if(reversed)0 else 50).put("priorAccountsAndOtherDocumentsUnchanged",true).also { if(!reversed)it.put("statementPayload",row.payload).put("statementUpdatedAt",row.updatedAt) }.toString())
        }
    }
    @Test fun prepareStatementJourney():Unit=runBlocking {
        marker();check(File(context.filesDir,"qa-led03-maestro-verified.json").isFile)
        val file=File(context.filesDir,"qa-card01-maestro.json");check(!file.exists())
        val s=repo.snapshot();assertEquals(19,s.entries.size);assertEquals(4,s.userAccounts().size)
        assertEquals("en",s.setting("language","en"));assertEquals("dark",s.setting("theme","dark"));assertEquals("EGP",s.setting("currency","EGP"))
        val card=s.userAccounts().single { it.name=="ACC01 Card" };assertEquals(-2450L,s.balance(card.id));assertTrue(s.docs("statement").isEmpty())
        val bytes=repo.exportJson();val before=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) }
        before.put("allDocuments",JSONArray(s.documents.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt) })).put("card",card.id)
        val today=java.time.LocalDate.now(java.time.ZoneId.of("Africa/Cairo"))
        before.put("statementDate",today.minusDays(5).toString()).put("pastDue",today.minusDays(1).toString()).put("zeroDate",today.minusDays(2).toString()).put("futureDue",today.plusDays(5).toString())
        file.writeText(before.toString())
        File(context.filesDir,"qa-card01-maestro-ready.json").writeText(JSONObject().put("prepared",true).put("entries",19).put("cardMinor",-2450).also { out->for(key in listOf("statementDate","pastDue","zeroDate","futureDue"))out.put(key,before.getString(key)) }.toString())
    }
    @Test fun verifyStatementJourney():Unit=runBlocking {
        marker();val before=JSONObject(File(context.filesDir,"qa-card01-maestro.json").readText());val result=File(context.filesDir,"qa-card01-maestro-verified.json");check(!result.exists())
        val docs=before.getJSONArray("allDocuments").objects();val originalEntries=before.getJSONArray("entries").objects().map(JsonCodec::readEntry)
        repo.db.withTransaction {
            val s=repo.snapshot();assertEquals("en",s.setting("language","en"));assertEquals("dark",s.setting("theme","dark"));assertEquals("EGP",s.setting("currency","EGP"))
            assertEquals(originalEntries.sortedBy { it.id },s.entries.sortedBy { it.id });assertEquals(19,s.entries.size)
            for(account in s.accounts)assertEquals(Ledger.balance(account.id,originalEntries),s.balance(account.id))
            assertEquals(-2450L,s.balance(before.getString("card")))
            val added=s.documents.filter { row->docs.none { it.getString("id")==row.id } };assertEquals(2,added.size);assertTrue(added.all { it.kind=="statement" })
            for(row in added) {
                val j=JSONObject(row.payload);assertEquals(before.getString("card"),j.getString("account"));assertEquals("USD",j.getString("currency"));assertEquals(0,j.getJSONArray("allocations").length());assertEquals(0L,com.saldovault.app.integration.CardStatements.paid(s,j))
                when(j.getLong("total")) {
                    1999L->{assertEquals(before.getString("statementDate"),j.getString("date"));assertEquals(before.getString("pastDue"),j.getString("due"));assertTrue(j.isNull("minimum"))}
                    0L->{assertEquals(before.getString("zeroDate"),j.getString("date"));assertEquals(before.getString("futureDue"),j.getString("due"));assertFalse(j.isNull("minimum"));assertEquals(0L,j.getLong("minimum"))}
                    else->fail("Unexpected bank statement")
                }
            }
            assertEquals(setOf(0L,1999L),added.map { JSONObject(it.payload).getLong("total") }.toSet());com.saldovault.app.integration.CardStatements.validate(s)
            for(id in listOf("setting:language","setting:theme")) {
                check(repo.dao.document(id)==s.documents.singleOrNull { it.id==id });val old=docs.singleOrNull { it.getString("id")==id }
                if(old==null)repo.dao.deleteDocument(id)else repo.dao.document(DocumentRow(id,old.getString("kind"),old.getString("payload"),old.getLong("updatedAt")))
            }
            val bytes=repo.exportJson();val current=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) }
            assertEquals(before.getJSONArray("accounts").objects().map { it.toString() }.sorted(),current.getJSONArray("accounts").objects().map { it.toString() }.sorted())
            assertEquals(docs.map { it.toString() }.sorted(),repo.dao.documents().filter { row->added.none { it.id==row.id } }.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt).toString() }.sorted())
        }
        result.writeText(JSONObject().put("verified",true).put("newStatements",2).put("newEntries",0).put("originalEntries",19).put("cardMinor",-2450).put("priorAccountsEntriesAndDocumentsUnchanged",true).toString())
    }
    private fun marker():File {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(context.packageManager.getPackageInfo(context.packageName,0).longVersionCode==25L)
        return File(context.filesDir,"qa-acc01-maestro.json")
    }
    @Test fun prepareEmptyAccountJourney():Unit=runBlocking {
        val file=marker();check(!file.exists()) { "Account journey already prepared; preserve its evidence" }
        repo.seed();val before=repo.snapshot()
        check(before.userAccounts().isEmpty()&&before.entries.isEmpty()) { "Fresh synthetic wallet required" }
        repo.setting("language","en");repo.setting("theme","dark");repo.setting("privacyScreen","false")
        file.writeText(JSONObject().put("prepared",true).put("initialAccounts",0).put("initialEntries",0).toString())
    }
    @Test fun verifyVisibleAccountJourney():Unit=runBlocking {
        val file=marker();check(file.isFile&&JSONObject(file.readText()).getBoolean("prepared"))
        val result=File(context.filesDir,"qa-acc01-maestro-verified.json");check(!result.exists())
        val state=repo.snapshot()
        val expected=listOf(
            Triple("ACC01 Cash","EGP",12345L),Triple("ACC01 Euro","EUR",10025L),
            Triple("ACC01 Card","USD",-2500L),Triple("ACC01 Arabic cash","EGP",6789L))
        assertEquals(expected.map { it.first }.toSet(),state.userAccounts().map { it.name }.toSet())
        assertEquals(4,state.entries.size)
        for((name,currency,minor) in expected) {
            val account=state.userAccounts().single { it.name==name }
            assertEquals(currency,account.currency);assertEquals(minor,state.balance(account.id))
            assertEquals(if(minor<0)"LIABILITY"else"ASSET",account.type)
            assertEquals(name=="ACC01 Euro",account.archived)
            val instrument=JSONObject(state.documents.single { it.id=="instrument:${account.id}" }.payload)
            assertEquals(when(name){"ACC01 Euro"->"DEBIT";"ACC01 Card"->"CREDIT";else->"CASH"},instrument.getString("method"))
            val opening=state.entries.single { it.idempotencyKey=="opening:${account.id}" }
            assertEquals(EntryKind.OPENING,opening.kind);assertEquals(2,opening.postings.size)
            assertEquals(minor,opening.postings.single { it.accountId==account.id }.signedMinor)
            assertEquals(-minor,opening.postings.single { it.accountId=="equity:$currency" }.signedMinor)
        }
        assertTrue(state.entries.all { it.kind==EntryKind.OPENING })
        assertTrue(state.accounts.filter { it.type in listOf("INCOME","EXPENSE") }.all { state.balance(it.id)==0L })
        assertEquals("en",state.setting("language","en"));assertEquals("dark",state.setting("theme","dark"))
        result.writeText(JSONObject().put("verified",true).put("accounts",4).put("openingEntries",4).put("openingDoesNotCreateCashflow",true).put("archivedEuroPreserved",true).put("restoredCashPreserved",true).toString())
    }
    @Test fun prepareInstrumentJourney():Unit=runBlocking {
        marker();check(File(context.filesDir,"qa-acc01-maestro-verified.json").isFile)
        val file=File(context.filesDir,"qa-acc02-maestro.json");check(!file.exists())
        val state=repo.snapshot();check(state.setting("language","en")=="en"&&state.setting("theme","dark")=="dark")
        val account=state.userAccounts().single { it.name=="ACC01 Cash" };check(!account.archived&&account.type=="ASSET")
        val bytes=repo.exportJson();val before=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) }
        before.put("allDocuments",JSONArray(state.documents.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt) }))
        before.put("account",account.id);file.writeText(before.toString())
    }
    @Test fun verifyInstrumentJourney():Unit=runBlocking {
        marker();val file=File(context.filesDir,"qa-acc02-maestro.json");check(file.isFile)
        val result=File(context.filesDir,"qa-acc02-maestro-verified.json");check(!result.exists())
        val before=JSONObject(file.readText());val initialDocs=before.getJSONArray("allDocuments").objects()
        val initialIds=initialDocs.map { it.getString("id") }.toSet();val account=before.getString("account")
        repo.db.withTransaction {
            val state=repo.snapshot();assertEquals("en",state.setting("language","en"));assertEquals("dark",state.setting("theme","dark"))
            val added=state.documents.filter { it.id !in initialIds };assertEquals(2,added.size)
            assertTrue(added.all { it.kind=="instrument"&&JSONObject(it.payload).getString("account")==account })
            val methods=added.map { JsonCodec.readInstrument(JSONObject(it.payload)) }
            assertEquals(setOf("1010","9286"),methods.map { it.suffix }.toSet());assertTrue(methods.all { it.method==PaymentMethod.DEBIT })
            assertEquals(listOf("Daily card"),methods.single { it.suffix=="1010" }.aliases)
            assertEquals(listOf("Salary card"),methods.single { it.suffix=="9286" }.aliases)
            for(text in listOf("Paid EGP 25 coffee debit ending 1010","دفعت ٢٥ جنيه coffee debit ending 9286")) {
                val draft=FinancialParser.parse(text,state.accounts.map { it.domain() },methods,state.categoryRows()).single()
                assertEquals(account,draft.accountId);assertEquals(2500L,draft.amount!!.minor);assertTrue(draft.issues.isEmpty())
            }
            val currentSettings=state.documents.filter { it.id in listOf("setting:language","setting:theme") }.associateBy { it.id }
            for(id in listOf("setting:language","setting:theme")) {
                check(repo.dao.document(id)==currentSettings[id])
                val old=initialDocs.singleOrNull { it.getString("id")==id }
                if(old==null)repo.dao.deleteDocument(id)else repo.dao.document(DocumentRow(id,old.getString("kind"),old.getString("payload"),old.getLong("updatedAt")))
            }
            val bytes=repo.exportJson();val current=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) }
            for(field in listOf("accounts","entries"))assertEquals(before.getJSONArray(field).objects().map { it.toString() }.sorted(),current.getJSONArray(field).objects().map { it.toString() }.sorted())
            val other=repo.dao.documents().filter { it.id !in added.map { row->row.id } }.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt).toString() }.sorted()
            assertEquals(initialDocs.map { it.toString() }.sorted(),other)
        }
        result.writeText(JSONObject().put("verified",true).put("addedDebitInstruments",2).put("nativeMinorBalance",repo.snapshot().balance(account)).put("sharedAccountRecognized",true).put("ledgerAndOtherRowsUnchanged",true).toString())
    }
    @Test fun prepareLedgerJourney():Unit=runBlocking {
        marker();check(File(context.filesDir,"qa-acc03-maestro-verified.json").isFile)
        val file=File(context.filesDir,"qa-led01-maestro.json");check(!file.exists())
        val state=repo.snapshot();check(state.setting("language","en")=="en"&&state.setting("theme","dark")=="dark"&&state.setting("currency","EGP")=="EGP")
        assertEquals(6,state.entries.size)
        for((name,minor) in listOf("ACC01 Cash" to 12345L,"ACC01 Arabic cash" to 6789L,"ACC01 Card" to -2500L,"ACC01 Euro" to 10025L))assertEquals(minor,state.balance(state.userAccounts().single { it.name==name }.id))
        val bytes=repo.exportJson();val before=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) }
        before.put("allDocuments",JSONArray(state.documents.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt) }))
        for((key,name) in listOf("cashAccount" to "ACC01 Cash","cashDestination" to "ACC01 Arabic cash","cardAccount" to "ACC01 Card"))before.put(key,state.userAccounts().single { it.name==name }.id)
        before.put("fingerprint",repo.fingerprint());file.writeText(before.toString())
    }
    @Test fun verifyLedgerJourney():Unit=runBlocking {
        marker();val before=JSONObject(File(context.filesDir,"qa-led01-maestro.json").readText())
        val result=File(context.filesDir,"qa-led01-maestro-verified.json");check(!result.exists())
        val initialDocs=before.getJSONArray("allDocuments").objects();val initialEntries=before.getJSONArray("entries").objects()
        val cash=before.getString("cashAccount");val destination=before.getString("cashDestination");val card=before.getString("cardAccount")
        repo.db.withTransaction {
            val s=repo.snapshot();assertEquals("en",s.setting("language","en"));assertEquals("dark",s.setting("theme","dark"));assertEquals("EGP",s.setting("currency","EGP"))
            val added=s.entries.filter { it.id !in initialEntries.map { row->row.getString("id") } };assertEquals(4,added.size)
            val expected=listOf(
                Triple("LED01 salary",EntryKind.INCOME,listOf(Posting(cash,2537,Currency.EGP),Posting("income:EGP",-2537,Currency.EGP,"income:EGP"))),
                Triple("LED01 meal",EntryKind.EXPENSE,listOf(Posting(cash,-411,Currency.EGP),Posting("food:EGP",411,Currency.EGP,"food:EGP"))),
                Triple("Transfer · ACC01 Cash → ACC01 Arabic cash",EntryKind.TRANSFER,listOf(Posting(cash,-205,Currency.EGP),Posting(destination,205,Currency.EGP),Posting(cash,-7,Currency.EGP),Posting("interest:EGP",7,Currency.EGP,"interest:EGP"))),
                Triple("Transfer · ACC01 Cash → ACC01 Card",EntryKind.TRANSFER,listOf(Posting(cash,-2750,Currency.EGP),Posting(card,50,Currency.USD),Posting(Ledger.clearingId(Currency.EGP),2750,Currency.EGP),Posting(Ledger.clearingId(Currency.USD),-50,Currency.USD),Posting(cash,-20,Currency.EGP),Posting("interest:EGP",20,Currency.EGP,"interest:EGP"))))
            val order=compareBy<Posting> { it.accountId }.thenBy { it.signedMinor }
            val quotes=initialDocs.filter { it.getString("kind")=="fx" }.map { JsonCodec.readFx(JSONObject(it.getString("payload"))) }
            for((note,kind,postings) in expected) {
                val entry=added.single { it.note==note };assertEquals(kind,entry.kind);assertEquals(postings.sortedWith(order),entry.postings.sortedWith(order))
                assertEquals(quotes.filter { it.effectiveAt<=entry.occurredAt.plusSeconds(300) }.maxWithOrNull(compareBy<FxSnapshot> { it.effectiveAt }.thenBy { it.fetchedAt })?.id,entry.fxSnapshotId)
                entry.validate(s.accounts.map { it.domain() }.associateBy { it.id })
            }
            val previous=initialEntries.map(JsonCodec::readEntry)
            for(row in s.accounts) {
                val change=expected.flatMap { it.third }.filter { it.accountId==row.id }.fold(0L){n,p->Math.addExact(n,p.signedMinor)}
                assertEquals("Unexpected native balance: ${row.id}",Math.addExact(Ledger.balance(row.id,previous),change),s.balance(row.id))
            }
            assertEquals(11489L,s.balance(cash));assertEquals(6994L,s.balance(destination));assertEquals(-2450L,s.balance(card))
            val income=FinancialReports.total(s.accounts.map { it.domain() },s.entries,s.fxSnapshots(),AccountType.INCOME,Currency.EGP)
            val expense=FinancialReports.total(s.accounts.map { it.domain() },s.entries,s.fxSnapshots(),AccountType.EXPENSE,Currency.EGP)
            assertTrue(income.complete&&expense.complete);assertEquals(2537L,income.amount.minor);assertEquals(438L,expense.amount.minor)
            for(id in listOf("setting:language","setting:theme")) {
                check(repo.dao.document(id)==s.documents.singleOrNull { it.id==id });val old=initialDocs.singleOrNull { it.getString("id")==id }
                if(old==null)repo.dao.deleteDocument(id)else repo.dao.document(DocumentRow(id,old.getString("kind"),old.getString("payload"),old.getLong("updatedAt")))
            }
            val bytes=repo.exportJson();val current=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) }
            assertEquals(before.getJSONArray("accounts").toString(),current.getJSONArray("accounts").toString())
            assertEquals(initialEntries.map { it.toString() }.sorted(),current.getJSONArray("entries").objects().filter { it.getString("id") !in added.map { e->e.id } }.map { it.toString() }.sorted())
            assertEquals(initialDocs.map { it.toString() }.sorted(),repo.dao.documents().map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt).toString() }.sorted())
        }
        result.writeText(JSONObject().put("verified",true).put("newEntries",4).put("incomeMinor",2537).put("expenseIncludingFeesMinor",438).put("transferFeesMinor",27).put("cashMinor",11489).put("destinationMinor",6994).put("creditMinor",-2450).put("priorAccountsEntriesAndDocumentsUnchanged",true).toString())
    }
    @Test fun prepareCorrectionJourney():Unit=runBlocking {
        marker();check(File(context.filesDir,"qa-led01-maestro-verified.json").isFile)
        val file=File(context.filesDir,"qa-led02-maestro.json");check(!file.exists())
        val s=repo.snapshot();check(s.setting("language","en")=="en"&&s.setting("theme","dark")=="dark"&&s.setting("currency","EGP")=="EGP")
        assertEquals(10,s.entries.size);val cash=s.userAccounts().single { it.name=="ACC01 Cash" }.id;assertEquals(11489L,s.balance(cash))
        val bytes=repo.exportJson();val before=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) }
        before.put("allDocuments",JSONArray(s.documents.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt) }))
        before.put("cash",cash).put("fingerprint",repo.fingerprint());file.writeText(before.toString())
    }
    @Test fun verifyRejectedCorrectionPreservesWallet():Unit=runBlocking {
        marker();val before=JSONObject(File(context.filesDir,"qa-led02-maestro.json").readText())
        assertEquals(before.getString("fingerprint"),repo.fingerprint())
    }
    @Test fun verifyCorrectionJourney():Unit=runBlocking {
        marker();val before=JSONObject(File(context.filesDir,"qa-led02-maestro.json").readText())
        val result=File(context.filesDir,"qa-led02-maestro-verified.json");check(!result.exists())
        val initialEntries=before.getJSONArray("entries").objects();val initialDocs=before.getJSONArray("allDocuments").objects();val cash=before.getString("cash")
        repo.db.withTransaction {
            val s=repo.snapshot();assertEquals("en",s.setting("language","en"));assertEquals("dark",s.setting("theme","dark"));assertEquals("EGP",s.setting("currency","EGP"))
            val added=s.entries.filter { it.id !in initialEntries.map { row->row.getString("id") } };assertEquals(7,added.size)
            val expected=listOf(
                Triple("LED02 basket",EntryKind.EXPENSE,listOf(Posting(cash,-555,Currency.EGP),Posting("food:EGP",333,Currency.EGP,"food:EGP"),Posting("transport:EGP",222,Currency.EGP,"transport:EGP"))),
                Triple("LED02 partial",EntryKind.REFUND,listOf(Posting(cash,111,Currency.EGP),Posting("food:EGP",-111,Currency.EGP,"food:EGP"))),
                Triple("LED02 revised basket",EntryKind.EXPENSE,listOf(Posting(cash,-444,Currency.EGP),Posting("food:EGP",333,Currency.EGP,"food:EGP"),Posting("transport:EGP",111,Currency.EGP,"transport:EGP"))),
                Triple("LED02 remaining",EntryKind.REFUND,listOf(Posting(cash,222,Currency.EGP),Posting("food:EGP",-222,Currency.EGP,"food:EGP"))),
                Triple("LED02 corrected meal",EntryKind.EXPENSE,listOf(Posting(cash,-412,Currency.EGP),Posting("food:EGP",412,Currency.EGP,"food:EGP"))))
            val order=compareBy<Posting> { it.accountId }.thenBy { it.signedMinor }
            for((note,kind,postings) in expected) {
                val e=added.single { it.note==note };assertEquals(kind,e.kind);assertEquals(postings.sortedWith(order),e.postings.sortedWith(order));e.validate(s.accounts.map { it.domain() }.associateBy { it.id })
                assertEquals(listOf(when(note){"LED02 basket"->"Split";"LED02 partial","LED02 remaining"->"Returns";else->"Reviewed"}),s.tags(e.id))
            }
            for((oldNote,newNote,reason) in listOf(Triple("LED02 basket","LED02 revised basket","Receipt totals"),Triple("LED01 meal","LED02 corrected meal","Receipt amount"))) {
                val old=s.entries.single { it.note==oldNote };val replacement=added.single { it.note==newNote };val reversal=added.single { it.reversesId==old.id }
                assertEquals(EntryKind.REVERSAL,reversal.kind);assertEquals(old.postings.map { it.copy(signedMinor=-it.signedMinor) }.sortedWith(order),reversal.postings.sortedWith(order))
                assertEquals(old.evidenceId,replacement.evidenceId);assertEquals(old.fxSnapshotId,replacement.fxSnapshotId)
                val audit=s.docs("correction").map { JSONObject(it.payload) }.single { it.getString("original")==old.id }
                assertEquals(replacement.id,audit.getString("corrected"));assertEquals(reason,audit.getString("reason"))
            }
            val changes=expected.flatMap { it.third }+added.filter { it.kind==EntryKind.REVERSAL }.flatMap { it.postings }
            val previous=initialEntries.map(JsonCodec::readEntry)
            for(a in s.accounts)assertEquals("Unexpected balance: ${a.id}",Math.addExact(Ledger.balance(a.id,previous),changes.filter { it.accountId==a.id }.fold(0L){n,p->Math.addExact(n,p.signedMinor)}),s.balance(a.id))
            assertEquals(11377L,s.balance(cash))
            assertEquals(2537L,FinancialReports.total(s.accounts.map { it.domain() },s.entries,s.fxSnapshots(),AccountType.INCOME,Currency.EGP).amount.minor)
            assertEquals(550L,FinancialReports.total(s.accounts.map { it.domain() },s.entries,s.fxSnapshots(),AccountType.EXPENSE,Currency.EGP).amount.minor)
            val addedDocs=s.documents.filter { it.id !in initialDocs.map { row->row.getString("id") } };assertEquals(7,addedDocs.size)
            assertEquals(5,addedDocs.count { it.kind=="entrymeta" });assertEquals(2,addedDocs.count { it.kind=="correction" })
            for(id in listOf("setting:language","setting:theme")) {
                check(repo.dao.document(id)==s.documents.singleOrNull { it.id==id });val old=initialDocs.singleOrNull { it.getString("id")==id }
                if(old==null)repo.dao.deleteDocument(id)else repo.dao.document(DocumentRow(id,old.getString("kind"),old.getString("payload"),old.getLong("updatedAt")))
            }
            val bytes=repo.exportJson();val current=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) }
            assertEquals(before.getJSONArray("accounts").toString(),current.getJSONArray("accounts").toString())
            assertEquals(initialEntries.map { it.toString() }.sorted(),current.getJSONArray("entries").objects().filter { it.getString("id") !in added.map { e->e.id } }.map { it.toString() }.sorted())
            assertEquals(initialDocs.map { it.toString() }.sorted(),repo.dao.documents().filter { it.id !in addedDocs.map { row->row.id } }.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt).toString() }.sorted())
        }
        result.writeText(JSONObject().put("verified",true).put("newEntries",7).put("cashMinor",11377).put("incomeMinor",2537).put("expenseMinor",550).put("priorAccountsEntriesAndDocumentsUnchanged",true).toString())
    }
    @Test fun prepareReconciliationJourney():Unit=runBlocking {
        marker();check(File(context.filesDir,"qa-acc02-maestro-verified.json").isFile)
        val file=File(context.filesDir,"qa-acc03-maestro.json");check(!file.exists())
        val state=repo.snapshot();check(state.setting("language","en")=="en"&&state.setting("theme","dark")=="dark"&&state.setting("currency","EGP")=="EGP")
        val cash=state.userAccounts().single { it.name=="ACC01 Cash" };check(state.balance(cash.id)==12345L&&!cash.archived)
        val bytes=repo.exportJson();val before=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) }
        before.put("allDocuments",JSONArray(state.documents.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt) }))
        before.put("account",cash.id).put("fingerprint",repo.fingerprint());file.writeText(before.toString())
    }
    @Test fun verifyRejectedReconciliationPreservesWallet():Unit=runBlocking {
        marker();val before=JSONObject(File(context.filesDir,"qa-acc03-maestro.json").readText())
        assertEquals(before.getString("fingerprint"),repo.fingerprint())
        val result=File(context.filesDir,"qa-acc03-rejected-verified.json");check(!result.exists())
        result.writeText(JSONObject().put("verified",true).put("fullWalletUnchanged",true).toString())
    }
    @Test fun verifyReconciliationJourney():Unit=runBlocking {
        marker();val before=JSONObject(File(context.filesDir,"qa-acc03-maestro.json").readText())
        val result=File(context.filesDir,"qa-acc03-maestro-verified.json");check(!result.exists())
        val initialDocs=before.getJSONArray("allDocuments").objects();val initialEntries=before.getJSONArray("entries").objects()
        val account=before.getString("account")
        repo.db.withTransaction {
            val state=repo.snapshot();assertEquals("en",state.setting("language","en"));assertEquals("dark",state.setting("theme","dark"));assertEquals("EGP",state.setting("currency","EGP"))
            val added=state.entries.filter { it.id !in initialEntries.map { row->row.getString("id") } };assertEquals(2,added.size)
            val adjustment=added.single { it.kind==EntryKind.ADJUSTMENT };assertEquals("ACC03 statement",adjustment.note)
            val expected=listOf(Posting(account,-345L,Currency.EGP),Posting("equity:EGP",345L,Currency.EGP))
            assertEquals(expected.sortedBy { it.accountId },adjustment.postings.sortedBy { it.accountId })
            val reversal=added.single { it.kind==EntryKind.REVERSAL };assertEquals(adjustment.id,reversal.reversesId);assertEquals("Reversed: ACC03 wrong balance",reversal.note)
            assertEquals(expected.map { it.copy(signedMinor=-it.signedMinor) }.sortedBy { it.accountId },reversal.postings.sortedBy { it.accountId })
            assertEquals(12345L,state.balance(account))
            val previousEntries=initialEntries.map(JsonCodec::readEntry)
            for(row in state.accounts)assertEquals("Native balance changed for ${row.id}",Ledger.balance(row.id,previousEntries),state.balance(row.id))
            for(id in listOf("setting:language","setting:theme","setting:currency")) {
                check(repo.dao.document(id)==state.documents.singleOrNull { it.id==id })
                val old=initialDocs.singleOrNull { it.getString("id")==id }
                if(old==null)repo.dao.deleteDocument(id)else repo.dao.document(DocumentRow(id,old.getString("kind"),old.getString("payload"),old.getLong("updatedAt")))
            }
            val bytes=repo.exportJson();val current=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) }
            assertEquals(before.getJSONArray("accounts").toString(),current.getJSONArray("accounts").toString())
            assertEquals(initialEntries.map { it.toString() }.sorted(),current.getJSONArray("entries").objects().filter { it.getString("id") !in added.map { e->e.id } }.map { it.toString() }.sorted())
            val docs=repo.dao.documents().map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt).toString() }.sorted()
            assertEquals(initialDocs.map { it.toString() }.sorted(),docs)
        }
        result.writeText(JSONObject().put("verified",true).put("auditedAdjustmentMinor",-345).put("reversed",true).put("nativeBalanceMinor",12345).put("priorAccountsEntriesAndDocumentsUnchanged",true).toString())
    }
}
