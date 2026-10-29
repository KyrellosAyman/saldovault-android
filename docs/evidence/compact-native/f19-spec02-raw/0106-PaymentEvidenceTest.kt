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
    @Test fun lateIdenticalReceiptRequiresReviewInsteadOfPostingAgain()=runBlocking {
        val receipt="$text ref 6301";capture.approveTemplate("MYBANK",receipt,"bank",Currency.EGP,EntryKind.EXPENSE,"housing")
        assertEquals(1,capture.ingest(receipt,"sms:old-reference","MYBANK",occurredAt=at.minusSeconds(172800)))
        val before=repo.snapshot();assertEquals(1,before.entries.count { it.kind==EntryKind.EXPENSE });assertEquals(87500L,before.balance("bank"));assertTrue(before.docs("candidate").isEmpty())
        assertEquals(1,capture.ingest(receipt,"sms:late-reference","MYBANK",occurredAt=at))
        val after=repo.snapshot();assertEquals(before.entries.sortedBy { it.id },after.entries.sortedBy { it.id });assertEquals(87500L,after.balance("bank"))
        val pending=after.docs("candidate").single();assertTrue(JSONObject(pending.payload).getJSONArray("issues").toString().contains("possible_duplicate"));before.docs("source").forEach { assertEquals(it,repo.dao.document(it.id)) }
        val fingerprint=repo.fingerprint();repeat(3){assertEquals(0,capture.ingest(receipt,"sms:late-reference","MYBANK",occurredAt=at))};assertEquals(fingerprint,repo.fingerprint())
    }
    @Test fun pendingAndFinalReceiptsResolveOnlyAfterExplicitReviewInEitherOrder()=runBlocking {
        for((index,finalFirst) in listOf(false,true).withIndex()) {
            val units=125+index;val settled=text.replace("125",units.toString())+" ref ${6301+index}";val pending=(if(index==0)"Pending "else"قيد الانتظار ")+settled;val minor=units*100L
            capture.approveTemplate("MYBANK",settled,"bank",Currency.EGP,EntryKind.EXPENSE,"housing")
            val balance=repo.snapshot().balance("bank");val count=repo.snapshot().entries.size
            if(finalFirst)capture.ingest(settled,"link03-final-$index","MYBANK",occurredAt=at)
            capture.ingest(pending,"link03-pending-$index","MYBANK",occurredAt=at)
            val draft=repo.snapshot().docs("candidate").single();val j=JSONObject(draft.payload);assertTrue(j.isNull("kind"));assertTrue(j.getJSONArray("issues").toString().contains("not_a_confirmed_payment"))
            assertEquals(balance-if(finalFirst)minor else 0L,repo.snapshot().balance("bank"))
            if(!finalFirst)capture.ingest(settled,"link03-final-$index","MYBANK",occurredAt=at)
            val before=repo.snapshot();assertEquals(count+1,before.entries.size);assertEquals(balance-minor,before.balance("bank"));assertEquals(draft,repo.dao.document(draft.id))
            val payment=before.entries.single { it.note==settled };repeat(2){capture.confirm(draft.id,"bank","housing",Money(minor,Currency.EGP),EntryKind.EXPENSE,at,payment.id)}
            val after=repo.snapshot();assertEquals(before.entries.sortedBy { it.id },after.entries.sortedBy { it.id });assertEquals(balance-minor,after.balance("bank"));assertTrue(after.docs("candidate").isEmpty());before.docs("source").forEach { assertEquals(it,repo.dao.document(it.id)) }
            assertTrue(after.docs("captureLink").any { val link=JSONObject(it.payload);link.getString("entry")==payment.id&&link.getString("evidence")==j.getString("evidence") })
        }
    }
    @Test fun conflictingReceiptDetailsCannotSilentlyChangeExistingMoney()=runBlocking {
        repo.createAccount("Other bank",Currency.EGP,AccountType.ASSET,50000,PaymentMethod.DEBIT,"5522","other")
        val receipt="$text ref 6301";capture.approveTemplate("MYBANK",receipt,"bank",Currency.EGP,EntryKind.EXPENSE,"housing");capture.ingest(receipt,"link03-confirmed","MYBANK",occurredAt=at)
        val original=repo.snapshot();val payment=original.entries.single { it.kind==EntryKind.EXPENSE }
        val conflicts=listOf(receipt.replace("6301","6302"),receipt.replace("Merchant","OtherMerchant"),receipt.replace("EGP","EUR"),receipt.replace("4821","5522"),"Tomorrow $receipt")
        for((index,message) in conflicts.withIndex()) {
            assertEquals(1,capture.ingest(message,"link03-conflict-$index","MYBANK",occurredAt=at));assertEquals(original.entries.sortedBy { it.id },repo.snapshot().entries.sortedBy { it.id });assertEquals(87500L,repo.snapshot().balance("bank"));assertEquals(50000L,repo.snapshot().balance("other"))
        }
        assertEquals(5,repo.snapshot().docs("candidate").size);original.docs("source").forEach { assertEquals(it,repo.dao.document(it.id)) }
        val draft=repo.snapshot().docs("candidate").first();val before=repo.fingerprint()
        for((account,amount,time) in listOf(Triple("other",Money(12500,Currency.EGP),at),Triple("bank",Money(12500,Currency.USD),at),Triple("bank",Money(12501,Currency.EGP),at),Triple("bank",Money(12500,Currency.EGP),at.minusSeconds(86401)))) {
            assertTrue(runCatching { capture.confirm(draft.id,account,"housing",amount,EntryKind.EXPENSE,time,payment.id) }.isFailure);assertEquals(before,repo.fingerprint())
        }
    }
    @Test fun recurringSettlementKeepsLinkedSourcesAndRejectsReusingTheBankPayment()=runBlocking {
        val occurrence=occurrence();capture.ingest(text,"link03-bank","MYBANK",occurredAt=at);val bank=repo.snapshot().entries.single { it.kind==EntryKind.EXPENSE }
        capture.ingest("I paid EGP 125 debit card ending 4821 for coffee","link03-voice",occurredAt=at);val draft=candidate();capture.confirm(draft,"bank","food",Money(12500,Currency.EGP),EntryKind.EXPENSE,at,bank.id)
        val originals=repo.snapshot().docs("source");val planning=PlanningService(repo);repeat(2){planning.settle(occurrence,"link03",10000,2000,500,at,bank.id)}
        val settled=repo.snapshot();assertEquals(87500L,settled.balance("bank"));assertEquals(-490000L,settled.balance("loan"));assertEquals(0L,settled.balance("housing:EGP"));assertEquals(2500L,settled.balance("interest:EGP"));assertEquals(1,settled.entries.count { it.kind==EntryKind.INSTALLMENT });assertEquals(1,settled.entries.count { it.reversesId==bank.id })
        val payment=settled.entries.single { it.kind==EntryKind.INSTALLMENT };assertEquals(bank.evidenceId,payment.evidenceId);originals.forEach { assertEquals(it,repo.dao.document(it.id)) }
        val fingerprint=repo.fingerprint();assertTrue(runCatching { planning.settle(occurrence,"reuse",10000,2000,500,at,bank.id) }.isFailure);assertEquals(fingerprint,repo.fingerprint())
        capture.ingest("Settled $text ref 6301","link03-final-bank","MYBANK",occurredAt=at);val final=candidate();capture.confirm(final,"bank","housing",Money(12500,Currency.EGP),EntryKind.EXPENSE,at,payment.id)
        val after=repo.snapshot();assertEquals(settled.entries.sortedBy { it.id },after.entries.sortedBy { it.id });assertEquals(2,after.docs("captureLink").size);assertEquals(3,after.docs("source").size);assertEquals(87500L,after.balance("bank"));assertTrue(after.docs("candidate").isEmpty());originals.forEach { assertEquals(it,repo.dao.document(it.id)) }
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
    @Test fun scheduledRepaymentCreditEvidenceLinksWithoutSecondIncome()=runBlocking {
        val id=occurrence();val planning=PlanningService(repo);planning.settle(id,"card03",10000,2000,500,at)
        val before=repo.snapshot();val payment=before.entries.single { it.kind==EntryKind.INSTALLMENT }
        assertEquals(1,capture.ingest("Received EGP 100 with credit card Loan","card03-scheduled-credit",occurredAt=at))
        val draft=repo.snapshot().docs("candidate").single();val j=JSONObject(draft.payload);assertEquals("loan",j.getString("account"));assertTrue(j.isNull("kind"));assertTrue(j.getJSONArray("issues").toString().contains("card_credit_requires_refund_or_transfer"))
        assertEquals(listOf(payment),repo.possiblePayments("loan",Money(10000,Currency.EGP),EntryKind.INCOME,at))
        val review=repo.fingerprint();assertTrue(runCatching { capture.confirm(draft.id,"loan","housing",Money(10000,Currency.EGP),EntryKind.INCOME,at) }.isFailure);assertEquals(review,repo.fingerprint())
        repeat(2){capture.confirm(draft.id,"loan","housing",Money(10000,Currency.EGP),EntryKind.INCOME,at,payment.id)}
        val after=repo.snapshot();assertEquals(before.entries.sortedBy { it.id },after.entries.sortedBy { it.id });assertEquals(before.accounts,after.accounts);assertEquals(87500L,after.balance("bank"));assertEquals(-490000L,after.balance("loan"));assertEquals(2500L,after.balance("interest:EGP"));assertEquals(1,after.docs("captureLink").size);assertTrue(after.docs("candidate").isEmpty());assertEquals(before.docs("occurrence"),after.docs("occurrence"))
    }
    @Test fun manualCrossCurrencyRepaymentLinksBothBankMessagesWithoutNewCashflow()=runBlocking {
        repo.createAccount("Dollar credit",Currency.USD,AccountType.LIABILITY,-10000,PaymentMethod.CREDIT,"3917","dollar")
        val s=repo.snapshot();repo.post(Ledger.transfer("card03-transfer","card03-transfer",s.accounts.first { it.id=="bank" }.domain(),s.accounts.first { it.id=="dollar" }.domain(),Money(12500,Currency.EGP),Money(250,Currency.USD),at,"Card repayment",Money(500,Currency.EGP),s.accounts.first { it.id=="interest:EGP" }.domain()))
        val before=repo.snapshot();val payment=before.entries.single { it.id=="card03-transfer" }
        for((message,account,amount) in listOf(Triple("Paid EGP 130 debit card ending 4821 at Merchant","bank",Money(13000,Currency.EGP)),Triple("Received USD 2.50 credit card ending 3917","dollar",Money(250,Currency.USD)))) {
            val kind=if(account=="bank")EntryKind.EXPENSE else EntryKind.INCOME
            capture.ingest(message,"card03-"+account,occurredAt=at);val draft=repo.snapshot().docs("candidate").single();assertEquals(account,JSONObject(draft.payload).getString("account"))
            assertEquals(listOf(payment),repo.possiblePayments(account,amount,kind,at));val fingerprint=repo.fingerprint();assertTrue(runCatching { capture.confirm(draft.id,account,"housing",amount,kind,at) }.isFailure);assertEquals(fingerprint,repo.fingerprint())
            repeat(2){capture.confirm(draft.id,account,"housing",amount,kind,at,payment.id)}
        }
        val after=repo.snapshot();assertEquals(before.entries.sortedBy { it.id },after.entries.sortedBy { it.id });assertEquals(before.accounts,after.accounts);assertEquals(87000L,after.balance("bank"));assertEquals(-9750L,after.balance("dollar"));assertEquals(500L,after.balance("interest:EGP"));assertEquals(0L,after.balance("income:EGP"));assertEquals(0L,after.balance("income:USD"));assertEquals(2,after.docs("captureLink").size);assertEquals(2,after.docs("source").size)
    }
    @Test fun conflictingAndReversedRepaymentEvidenceStaysInReview()=runBlocking {
        val s=repo.snapshot();repo.post(Ledger.transfer("card03-conflict","card03-conflict",s.accounts.first { it.id=="bank" }.domain(),s.accounts.first { it.id=="loan" }.domain(),Money(12500,Currency.EGP),Money(12500,Currency.EGP),at,"Card repayment"))
        capture.ingest(text,"card03-conflict",occurredAt=at);val draft=repo.snapshot().docs("candidate").single()
        suspend fun reject(account:String="bank",amount:Money=Money(12500,Currency.EGP),kind:EntryKind=EntryKind.EXPENSE,time:Instant=at) {
            val before=repo.fingerprint();assertTrue(runCatching { capture.confirm(draft.id,account,"housing",amount,kind,time,"card03-conflict") }.isFailure);assertEquals(before,repo.fingerprint());assertNotNull(repo.dao.document(draft.id))
        }
        reject(amount=Money(12499,Currency.EGP));reject(amount=Money(12500,Currency.USD));reject(account="loan");reject(kind=EntryKind.REFUND);reject(time=at.minusSeconds(86401))
        repo.reverse("card03-conflict","Wrong repayment");reject();assertTrue(repo.possiblePayments("bank",Money(12500,Currency.EGP),EntryKind.EXPENSE,at).isEmpty());assertEquals(100000L,repo.snapshot().balance("bank"));assertEquals(-500000L,repo.snapshot().balance("loan"));assertTrue(repo.snapshot().docs("captureLink").isEmpty())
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
