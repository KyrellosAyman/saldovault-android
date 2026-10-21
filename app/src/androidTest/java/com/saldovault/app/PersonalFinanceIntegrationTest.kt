package com.saldovault.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.*
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PersonalFinanceIntegrationTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="personal-${UUID.randomUUID()}.db"
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    @Before fun setup()=runBlocking {
        System.loadLibrary("sqlcipher")
        db=Room.databaseBuilder(context,VaultDatabase::class.java,name).openHelperFactory(SupportOpenHelperFactory(ByteArray(32){35})).build();repo=VaultRepository(db);repo.seed()
        repo.createAccount("Personal bank",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.DEBIT,null,"bank")
        repo.createAccount("Credit card",Currency.EGP,AccountType.LIABILITY,-30000,PaymentMethod.CREDIT,null,"card")
    }
    @After fun cleanup(){db.close();context.deleteDatabase(name)}
    private suspend fun repay(key:String) {
        val s=repo.snapshot();repo.post(Ledger.transfer(UUID.randomUUID().toString(),key,s.accounts.first { it.id=="bank" }.domain(),s.accounts.first { it.id=="card" }.domain(),Money(10000,Currency.EGP),Money(10000,Currency.EGP),Instant.now(),"Repayment"))
    }
    @Test fun correctionIsAtomicIdempotentRetainsOriginalEvidenceAndTags()=runBlocking {
        val at=Instant.now();repo.postPayment("bank","food",2500,EntryKind.EXPENSE,"Coffee",at,"original",evidence="synthetic",tags=listOf("#رحلة","Work"))
        val old=repo.snapshot().entries.first { it.idempotencyKey=="original" }
        repo.correctPayment(old.id,"bank","transport",3000,EntryKind.EXPENSE,"Taxi",at,"Wrong category","fixed",listOf("رحلة"))
        repo.correctPayment(old.id,"bank","transport",3000,EntryKind.EXPENSE,"Taxi",at,"Wrong category","fixed",listOf("رحلة"))
        val s=repo.snapshot();assertEquals(97000L,s.balance("bank"));assertEquals(1,s.entries.count { it.reversesId==old.id });assertEquals(1,s.entries.count { it.idempotencyKey=="correction:fixed" })
        val replacement=s.entries.first { it.idempotencyKey=="correction:fixed" };assertEquals("synthetic",replacement.evidenceId);assertEquals(listOf("رحلة"),s.tags(replacement.id));assertEquals(listOf("رحلة","Work"),s.tags(old.id))
        assertTrue(runCatching { repo.correctPayment(replacement.id,"bank","transport",4000,EntryKind.EXPENSE,"Invalid",at,"Invalid tags","bad",List(21){"t$it"}) }.isFailure)
        assertEquals(97000L,repo.snapshot().balance("bank"));assertFalse(repo.snapshot().entries.any { it.reversesId==replacement.id })
    }
    @Test fun archivedCategoryKeepsHistoryAndRejectsNewMoneyUntilRestored()=runBlocking {
        repo.postPayment("bank","food",1000,EntryKind.EXPENSE,"Before archive",Instant.now())
        repo.archiveCategory("food",true)
        assertTrue(runCatching { repo.postPayment("bank","food",1000,EntryKind.EXPENSE,"Blocked",Instant.now()) }.isFailure)
        assertEquals(99000L,repo.snapshot().balance("bank"));assertNotNull(repo.snapshot().categoryRows().first { it.id=="food" }.archivedAt)
        repo.archiveCategory("food",false);repo.postPayment("bank","food",500,EntryKind.EXPENSE,"After restore",Instant.now());assertEquals(98500L,repo.snapshot().balance("bank"));assertEquals(2,repo.snapshot().docs("categoryRevision").size)
    }
    @Test fun statementAllocationsNeverCreateMoneyAndReversedRepaymentReopensStatement()=runBlocking {
        val service=CardStatements(repo);val day=LocalDate.now(ZoneId.of("Africa/Cairo"))
        service.configure("card",CardCycle(31,15,100000));service.save("statement","card",day,day.plusDays(20),30000,null)
        assertEquals(2,repo.snapshot().entries.size)
        repay("repay")
        val payment=repo.snapshot().entries.first { it.idempotencyKey=="repay" };val bank=repo.snapshot().balance("bank")
        service.link("statement",payment.id);service.link("statement",payment.id)
        var s=repo.snapshot();var j=JSONObject(repo.dao.document("statement")!!.payload);assertEquals(10000L,CardStatements.paid(s,j));assertEquals(bank,s.balance("bank"));assertEquals(20000L,-s.balance("card"))
        val allocation=j.getJSONArray("allocations").getJSONObject(0).getString("id");service.unlink("statement",allocation);assertEquals(0L,CardStatements.paid(repo.snapshot(),JSONObject(repo.dao.document("statement")!!.payload)));assertEquals(bank,repo.snapshot().balance("bank"))
        service.link("statement",payment.id);repo.reverse(payment.id,"Synthetic correction");s=repo.snapshot();j=JSONObject(repo.dao.document("statement")!!.payload);assertEquals(0L,CardStatements.paid(s,j));CardStatements.validate(s)
    }
    @Test fun oneRepaymentCannotBeAllocatedTwiceAcrossStatements()=runBlocking {
        val service=CardStatements(repo);val day=LocalDate.now(ZoneId.of("Africa/Cairo"));service.save("one","card",day,day.plusDays(10),30000,1000);service.save("two","card",day,day.plusDays(20),30000,1000)
        repay("once");val entry=repo.snapshot().entries.first { it.idempotencyKey=="once" }
        service.link("one",entry.id);assertTrue(runCatching { service.link("two",entry.id) }.isFailure);CardStatements.validate(repo.snapshot())
        assertTrue(runCatching { service.save("one","bank",day,day.plusDays(10),30000,null) }.isFailure)
    }
    @Test fun budgetTargetRevisionPreservesPreviousMonthAndPortableValidation()=runBlocking {
        val now=YearMonth.now(ZoneId.of("Africa/Cairo"));val service=SavingsPlans(repo)
        service.budget("budget","Dining",Money(10000,Currency.EGP),null,"food",BudgetRollover.UNUSED,now)
        service.budget("budget","Dining",Money(15000,Currency.EGP),null,"food",BudgetRollover.UNUSED,now.plusMonths(1))
        val row=repo.dao.document("budget")!!;val p=BudgetPlans.periods(repo.snapshot(),row,now.plusMonths(1));assertEquals(10000L,p[0].target);assertEquals(25000L,p[1].available);BudgetPlans.validate(row)
        assertTrue(runCatching { service.budget("budget","Changed scope",Money(10000,Currency.EUR),null,"food") }.isFailure)
    }
    private suspend fun diary(id:String,text:String):CaptureService {
        repo.dao.document(DocumentRow(id,"voice",JSONObject().put("status","ready").put("transcript",text).put("startedAt",System.currentTimeMillis()).toString()))
        return CaptureService(repo).also { it.ingest(text,"voice:$id",replaceDraft=true) }
    }
    @Test fun unpostedDiaryEditReplacesDraftsButKeepsOriginalAndRevision()=runBlocking {
        val original="Paid EGP 25 for coffee";val service=diary("diary",original)
        val oldCandidates=repo.snapshot().docs("candidate").map { it.id };assertTrue(oldCandidates.isNotEmpty())
        service.editDiary(repo,"diary","Paid EGP 40 for taxi","Corrected transcript","one")
        service.editDiary(repo,"diary","Paid EGP 40 for taxi","Corrected transcript","one")
        val s=repo.snapshot();assertEquals(100000L,s.balance("bank"));assertTrue(s.docs("candidate").none { it.id in oldCandidates });assertEquals(1,s.docs("transcriptRevision").size)
        val voice=JSONObject(repo.dao.document("diary")!!.payload);assertEquals(original,voice.getString("originalTranscript"));assertEquals("Paid EGP 40 for taxi",voice.getString("transcript"));assertEquals(4000L,JSONObject(s.docs("candidate").single().payload).getLong("minor"));assertEquals(2,s.docs("source").size)
    }
    @Test fun postedDiaryEditCannotSilentlyChangeOrRepeatFinancialRecord()=runBlocking {
        val service=diary("posted","Paid EGP 25 for coffee");val draft=repo.snapshot().docs("candidate").single()
        service.confirm(draft.id,"bank","food",Money(2500,Currency.EGP),EntryKind.EXPENSE,Instant.now())
        val evidence=repo.snapshot().entries.first { it.kind==EntryKind.EXPENSE }.evidenceId
        service.editDiary(repo,"posted","Paid EGP 250 for taxi","Corrected wording","two")
        val s=repo.snapshot();assertEquals(97500L,s.balance("bank"));assertEquals(1,s.entries.count { it.kind==EntryKind.EXPENSE });assertTrue(s.docs("candidate").isEmpty());assertTrue(JSONObject(repo.dao.document("posted")!!.payload).getBoolean("postedEvidence"));assertEquals("Paid EGP 25 for coffee",JSONObject(repo.dao.document(evidence!!)!!.payload).getString("text"))
    }

    @Test fun uiProjectionExcludesBulkyEvidenceButCompleteBackupStateRetainsIt()=runBlocking {
        repo.dao.document(DocumentRow("test-source","source",JSONObject().put("text","Synthetic ".repeat(1000)).toString()))
        repo.dao.document(DocumentRow("test-revision","transcriptRevision",JSONObject().put("before","Synthetic old").put("after","Synthetic new").toString()))
        val view=repo.state.first();assertFalse(view.documents.any { it.id in listOf("test-source","test-revision") });assertNotNull(repo.dao.document("test-source"));assertTrue(repo.snapshot().documents.any { it.id=="test-revision" })
    }

    @Test fun splitCorrectionKeepsEveryPartAndRollsBackInvalidReplacement()=runBlocking {
        val at=Instant.now();repo.split("bank",listOf("food" to 1000L,"transport" to 2000L,"groceries" to 3000L),"Three parts",at,"split-old")
        val old=repo.snapshot().entries.first { it.idempotencyKey=="split-old" }
        assertTrue(runCatching { repo.correctPayment(old.id,"bank","food",6000,EntryKind.EXPENSE,"Collapse",at,"Wrong workflow","collapse",emptyList()) }.isFailure)
        assertEquals(94000L,repo.snapshot().balance("bank"));assertFalse(repo.snapshot().entries.any { it.reversesId==old.id })
        repo.correctSplit(old.id,"bank",listOf("food" to 1500L,"transport" to 2000L,"groceries" to 3000L),"Correct split",at,"Receipt","split-fixed",listOf("Work"))
        repo.correctSplit(old.id,"bank",listOf("food" to 1500L,"transport" to 2000L,"groceries" to 3000L),"Correct split",at,"Receipt","split-fixed",listOf("Work"))
        val s=repo.snapshot();assertEquals(93500L,s.balance("bank"));val fixed=s.entries.first { it.idempotencyKey=="correction:split-fixed" };assertEquals(4,fixed.postings.size);assertEquals(listOf("Work"),s.tags(fixed.id))
        assertTrue(runCatching { repo.correctSplit(fixed.id,"bank",listOf("food" to -500L),"Invalid",at,"Invalid amount","invalid-split",emptyList()) }.isFailure);assertEquals(93500L,repo.snapshot().balance("bank"))
    }

    @Test fun newMetadataRestoresIntoDatabaseWithDifferentEncryptionKeyAndInvalidStatementIsAtomic()=runBlocking {
        val at=Instant.now();val day=LocalDate.now(ZoneId.of("Africa/Cairo"));val statements=CardStatements(repo)
        statements.configure("card",CardCycle(31,15,100000));statements.save("roundtrip-statement","card",day,day.plusDays(20),30000,1000);repay("roundtrip-repayment")
        statements.link("roundtrip-statement",repo.snapshot().entries.first { it.idempotencyKey=="roundtrip-repayment" }.id)
        repo.postPayment("bank","food",2500,EntryKind.EXPENSE,"Tagged",at,"roundtrip-tagged",tags=listOf("رحلة"))
        SavingsPlans(repo).budget("roundtrip-budget","Dining",Money(10000,Currency.EGP),null,"food",BudgetRollover.UNUSED)
        diary("roundtrip-voice","Paid EGP 25 for coffee").editDiary(repo,"roundtrip-voice","Paid EGP 40 for taxi","Review","revision")
        repo.archiveCategory("food",true)
        val bytes=repo.exportJson();val destName="restored-${UUID.randomUUID()}.db"
        val dest=Room.databaseBuilder(context,VaultDatabase::class.java,destName).openHelperFactory(SupportOpenHelperFactory(ByteArray(32){83})).build()
        try {
            val restored=VaultRepository(dest);restored.restoreJson(bytes);val s=restored.snapshot()
            assertEquals(repo.snapshot().balance("bank"),s.balance("bank"));assertEquals(10000L,CardStatements.paid(s,JSONObject(restored.dao.document("roundtrip-statement")!!.payload)))
            assertNotNull(s.categoryRows().first { it.id=="food" }.archivedAt);assertEquals(listOf("رحلة"),s.tags(s.entries.first { it.idempotencyKey=="roundtrip-tagged" }.id));assertEquals(1,s.docs("transcriptRevision").size)
            val broken=JSONObject(String(bytes));broken.getJSONArray("documents").objects().first { it.getString("id")=="roundtrip-statement" }.let { doc->val value=JSONObject(doc.getString("payload"));value.getJSONArray("allocations").getJSONObject(0).put("minor",999999);doc.put("payload",value.toString()) }
            assertTrue(runCatching { restored.restoreJson(broken.toString().toByteArray()) }.isFailure);assertEquals(s.balance("bank"),restored.snapshot().balance("bank"));assertEquals(10000L,CardStatements.paid(restored.snapshot(),JSONObject(restored.dao.document("roundtrip-statement")!!.payload)))
        }finally{dest.close();context.deleteDatabase(destName);bytes.fill(0)}
    }

}
