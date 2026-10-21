package com.saldovault.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.security.SecureRandom
import java.time.*
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PaymentEvidenceTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="evidence-test-${UUID.randomUUID()}.db"
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    private lateinit var capture:CaptureService
    private val at=Instant.now()
    private val text="Paid EGP 125 with debit card ending 4821 at Merchant"
    @Before fun setup()=runBlocking {
        System.loadLibrary("sqlcipher")
        db=Room.databaseBuilder(context,VaultDatabase::class.java,name).openHelperFactory(SupportOpenHelperFactory(ByteArray(32).also(SecureRandom()::nextBytes))).build()
        repo=VaultRepository(db);repo.seed();repo.createAccount("Bank",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.DEBIT,"4821","bank")
        repo.createAccount("Loan",Currency.EGP,AccountType.LIABILITY,-500000,PaymentMethod.CREDIT,null,"loan")
        repo.dao.document(DocumentRow("sender:test","sender",JSONObject().put("sender","MYBANK").put("enabled",true).toString()))
        capture=CaptureService(repo);capture.approveTemplate("MYBANK",text,"bank",Currency.EGP,EntryKind.EXPENSE,"housing")
    }
    @After fun cleanup(){db.close();context.deleteDatabase(name)}
    private suspend fun candidate()=repo.snapshot().docs("candidate").single().id
    @Test fun voiceAlwaysRequiresReviewEvenWhenWordsMatchApprovedBankTemplate()=runBlocking {
        val before=repo.snapshot().entries.size
        capture.ingest(text,"voice:experimental",replaceDraft=true,provisional=true,occurredAt=at)
        val provisional=candidate()
        assertTrue(runCatching { capture.confirm(provisional,"bank","housing",Money(12500,Currency.EGP),EntryKind.EXPENSE,at) }.isFailure)
        assertEquals(before,repo.snapshot().entries.size)
        capture.ingest(text,"voice:experimental",replaceDraft=true,provisional=false,occurredAt=at)
        val review=candidate();assertEquals(before,repo.snapshot().entries.size)
        assertEquals(100000L,repo.snapshot().balance("bank"))
        capture.confirm(review,"bank","housing",Money(12500,Currency.EGP),EntryKind.EXPENSE,at)
        assertEquals(87500L,repo.snapshot().balance("bank"));assertNull(repo.dao.document(review))
    }
    private suspend fun occurrence():String {
        PlanningService(repo).create("Mortgage","bank","housing",20000,Recurrence("test-mortgage",LocalDate.now(ZoneId.of("Africa/Cairo"))),loanAccount="loan")
        return repo.snapshot().docs("occurrence").minBy { JSONObject(it.payload).getLong("dueAt") }.id
    }
    @Test fun voiceCanLinkBankEvidenceWithoutPostingAgain()=runBlocking {
        capture.ingest(text,"sms:one","MYBANK",occurredAt=at)
        val original=repo.snapshot().entries.single { it.kind==EntryKind.EXPENSE }
        capture.ingest("I paid EGP 125 with debit card ending 4821 for coffee","voice:one",occurredAt=at)
        val id=candidate();assertTrue(JSONObject(repo.dao.document(id)!!.payload).getJSONArray("issues").toString().contains("possible_duplicate"))
        assertTrue(runCatching { capture.confirm(id,"bank","food",Money(12500,Currency.EGP),EntryKind.EXPENSE,at) }.isFailure)
        assertEquals(87500L,repo.snapshot().balance("bank"));assertNotNull(repo.dao.document(id))
        repeat(2){capture.confirm(id,"bank","food",Money(12500,Currency.EGP),EntryKind.EXPENSE,at,original.id)}
        val s=repo.snapshot();assertEquals(87500L,s.balance("bank"));assertEquals(1,s.entries.count { it.kind==EntryKind.EXPENSE });assertEquals(1,s.docs("captureLink").size);assertEquals(2,s.docs("source").size)
    }
    @Test fun approvedSmsAfterManualEntryStillRequiresDuplicateDecision()=runBlocking {
        repo.postPayment("bank","food",12500,EntryKind.EXPENSE,"Manual coffee",at,"manual")
        capture.ingest(text,"sms:later","MYBANK",occurredAt=at.plusSeconds(10));val id=candidate()
        assertEquals(87500L,repo.snapshot().balance("bank"))
        repeat(2){capture.confirm(id,"bank","food",Money(12500,Currency.EGP),EntryKind.EXPENSE,at,separatePayment=true)}
        assertEquals(75000L,repo.snapshot().balance("bank"));assertEquals(2,repo.snapshot().entries.count { it.kind==EntryKind.EXPENSE })
    }
    @Test fun bankPaymentCanBeAllocatedToMortgageWithoutSecondDebitAndUndone()=runBlocking {
        val id=occurrence();capture.ingest(text,"sms:bill","MYBANK",occurredAt=at)
        val original=repo.snapshot().entries.single { it.kind==EntryKind.EXPENSE };val planning=PlanningService(repo)
        assertTrue(runCatching { planning.settle(id,"one",10000,2000,500,at) }.isFailure)
        repeat(2){planning.settle(id,"one",10000,2000,500,at,original.id)}
        var s=repo.snapshot();assertEquals(87500L,s.balance("bank"));assertEquals(-490000L,s.balance("loan"));assertEquals(0L,s.balance("housing:EGP"));assertEquals(2500L,s.balance("interest:EGP"))
        repeat(2){planning.voidPayment(id,"one","Wrong installment match")}
        s=repo.snapshot();assertEquals(87500L,s.balance("bank"));assertEquals(-500000L,s.balance("loan"));assertEquals(12500L,s.balance("housing:EGP"));assertEquals(0L,s.balance("interest:EGP"))
        assertEquals(20000L,PlanCodec.installment(id,JSONObject(repo.dao.document(id)!!.payload)).remaining())
        assertEquals(1,repo.possiblePayments("bank",Money(12500,Currency.EGP),EntryKind.EXPENSE,at).size)
    }
    @Test fun bankMessageAfterSettlementLinksWholePaymentIncludingCharges()=runBlocking {
        val id=occurrence();PlanningService(repo).settle(id,"one",10000,2000,500,at)
        capture.ingest(text,"sms:after-bill","MYBANK",occurredAt=at);val candidate=candidate()
        val s=repo.snapshot();assertEquals(87500L,s.balance("bank"));val settlement=s.entries.single { it.kind==EntryKind.INSTALLMENT }
        capture.confirm(candidate,"bank","housing",Money(12500,Currency.EGP),EntryKind.EXPENSE,at,settlement.id)
        assertEquals(87500L,repo.snapshot().balance("bank"));assertEquals(-490000L,repo.snapshot().balance("loan"));assertTrue(repo.snapshot().docs("candidate").isEmpty())
    }
    @Test fun invalidLinkRollsBackAndPreservesReviewEvidence()=runBlocking {
        repo.postPayment("bank","food",10000,EntryKind.EXPENSE,"Different payment",at,"other")
        capture.ingest("I paid EGP 125 debit card ending 4821 coffee","voice:test",occurredAt=at);val id=candidate();val other=repo.snapshot().entries.single { it.kind==EntryKind.EXPENSE }.id
        assertTrue(runCatching { capture.confirm(id,"bank","food",Money(12500,Currency.EGP),EntryKind.EXPENSE,at,other) }.isFailure)
        assertNotNull(repo.dao.document(id));assertEquals(90000L,repo.snapshot().balance("bank"))
    }
    @Test fun goalAllocationsShareRealAccountCapacityAndCanBeEdited()=runBlocking {
        val plans=SavingsPlans(repo)
        plans.goal("goal-one","Travel",Money(100000,Currency.EGP),50000,"bank")
        assertTrue(runCatching { plans.goal("goal-two","Home",Money(100000,Currency.EGP),60000,"bank") }.isFailure)
        assertNull(repo.dao.document("goal-two"))
        plans.goal("goal-two","Home",Money(100000,Currency.EGP),40000,"bank");plans.goal("goal-one","Travel edited",Money(100000,Currency.EGP),60000,"bank")
        assertEquals(100000L,repo.snapshot().balance("bank"));assertEquals(60000L,JSONObject(repo.dao.document("goal-one")!!.payload).getLong("allocated"))
        assertTrue(runCatching { plans.goal("invalid","Loan",Money(100000,Currency.EGP),1,"loan") }.isFailure)
    }
    @Test fun monthlyBudgetRetainsAccountAndCategoryScopesWhenEdited()=runBlocking {
        val plans=SavingsPlans(repo);plans.budget("budget","Food",Money(20000,Currency.EGP),"bank","food")
        plans.budget("budget","Food revised",Money(25000,Currency.EGP),"bank","food")
        val j=JSONObject(repo.dao.document("budget")!!.payload);assertEquals(25000L,j.getLong("target"));assertEquals("bank",j.getString("account"));assertEquals("food",j.getString("category"));assertEquals(1,repo.snapshot().docs("budgets").size)
        assertTrue(runCatching { plans.budget("invalid","No category",Money(100,Currency.EGP),"bank","missing") }.isFailure)
    }
    @Test fun diaryRelativeDateUsesCairoAndFutureDateStaysInReview()=runBlocking {
        capture.ingest("امبارح I paid EGP 125 debit card ending 4821 coffee","voice:yesterday",occurredAt=at)
        val j=JSONObject(repo.dao.document(candidate())!!.payload)
        assertEquals(at.atZone(ZoneId.of("Africa/Cairo")).toLocalDate().minusDays(1),Instant.ofEpochMilli(j.getLong("occurredAt")).atZone(ZoneId.of("Africa/Cairo")).toLocalDate())
        capture.ingest(text+" tomorrow","sms:future","MYBANK",occurredAt=at)
        assertEquals(100000L,repo.snapshot().balance("bank"));assertEquals(2,repo.snapshot().docs("candidate").size)
    }
}
