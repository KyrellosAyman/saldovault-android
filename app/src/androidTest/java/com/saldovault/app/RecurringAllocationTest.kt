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
import org.junit.rules.TestName
import org.junit.runner.RunWith
import java.io.File
import java.security.SecureRandom
import java.time.*
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RecurringAllocationTest {
    @get:Rule val testName=TestName()
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="rec04-${UUID.randomUUID()}.db"
    private val key=ByteArray(32).also(SecureRandom()::nextBytes)
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    private lateinit var planning:PlanningService
    private lateinit var walletBefore:String
    private val actualRepo get()=(context.applicationContext as VaultApp).repository
    private val at=Instant.now().minusSeconds(10)

    @Before fun setup():Unit=runBlocking {
        walletBefore=actualRepo.fingerprint()
        System.loadLibrary("sqlcipher")
        open()
        repo.seed()
        repo.createAccount("Bank",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.DEBIT,"4821","bank")
        repo.createAccount("Mortgage",Currency.EGP,AccountType.LIABILITY,-500000,PaymentMethod.CREDIT,null,"loan")
    }
    private fun open() {
        db=Room.databaseBuilder(context,VaultDatabase::class.java,name)
            .openHelperFactory(SupportOpenHelperFactory(key.copyOf())).build()
        repo=VaultRepository(db);planning=PlanningService(repo)
    }
    @After fun cleanup():Unit=runBlocking {
        db.close();context.deleteDatabase(name);key.fill(0)
        val removed=listOf(name,"$name-wal","$name-shm","$name-journal").all { !context.getDatabasePath(it).exists() }
        val walletAfter=actualRepo.fingerprint();val unchanged=walletBefore==walletAfter
        File(context.filesDir,"qa-rec04-${testName.methodName}.json").writeText(JSONObject()
            .put("privateDatabase",name).put("privateDatabaseRemoved",removed)
            .put("memoryKeyCleared",key.all { it==0.toByte() }).put("keyNeverPersisted",true)
            .put("actualWalletBefore",walletBefore).put("actualWalletAfter",walletAfter)
            .put("actualWalletUnchanged",unchanged).toString())
        assertTrue("Private encrypted database survived cleanup",removed)
        assertTrue("Actual application wallet changed",unchanged)
    }
    private suspend fun occurrence(rule:String="mortgage",loan:String="loan",amount:Long=20000):String {
        planning.create("Home","bank","housing",amount,
            Recurrence(rule,LocalDate.now(ZoneOffset.UTC).minusDays(3),zone=ZoneOffset.UTC,unit=RepeatUnit.DAYS,maxCount=1),
            auto=false,loanAccount=loan)
        return repo.snapshot().docs("occurrence").single { JSONObject(it.payload).getString("rule")==rule }.id
    }
    private suspend fun installment(id:String)=PlanCodec.installment(id,JSONObject(repo.dao.document(id)!!.payload))
    private suspend fun allocations(id:String)=JSONObject(repo.dao.document(id)!!.payload).getJSONArray("allocations")
    private suspend fun reject(block:suspend ()->Unit) {
        val before=repo.fingerprint()
        assertTrue("Invalid financial request succeeded",runCatching { block() }.isFailure)
        assertEquals("Refused request changed durable state",before,repo.fingerprint())
    }
    private fun VaultState.totals(bank:Long,loan:Long,charges:Long) {
        assertEquals(bank,balance("bank"));assertEquals(loan,balance("loan"))
        assertEquals(charges,balance("interest:EGP"));assertEquals(0L,balance("housing:EGP"))
        entries.forEach { it.validate(accounts.associate { a->a.id to a.domain() }) }
    }

    @Test fun partialPaymentsKeepOverdueRemainderAndExactPrincipalChargesAndCash():Unit=runBlocking {
        val id=occurrence();val rule=repo.dao.document("mortgage")!!
        val before=repo.snapshot()
        repeat(3){planning.sync(at.plusSeconds(400*86400))}
        assertEquals(before.entries,repo.snapshot().entries)
        assertEquals(InstallmentStatus.OVERDUE,installment(id).status(at));assertEquals(20000L,installment(id).remaining())
        planning.settle(id,"first",6000,1000,200,at)
        planning.settle(id,"second",5000,800,100,at,separatePayment=true)
        repo.snapshot().totals(86900,-489000,2100)
        assertEquals(9000L,installment(id).remaining());assertEquals(InstallmentStatus.PARTIAL,installment(id).status(at))
        assertTrue(installment(id).dueAt<at);assertEquals(2,allocations(id).length())
        val stable=repo.fingerprint()
        repeat(3){planning.settle(id,"first",6000,1000,200,at);planning.sync(at.plusSeconds(400*86400))}
        assertEquals(stable,repo.fingerprint());assertEquals(rule,repo.dao.document("mortgage"))
        planning.settle(id,"final",9000,0,0,at,separatePayment=true)
        repo.snapshot().totals(77900,-480000,2100)
        assertEquals(InstallmentStatus.PAID,installment(id).status(at))
        assertEquals(3,repo.snapshot().entries.count { it.kind==EntryKind.INSTALLMENT })
        db.close();open();repo.snapshot().totals(77900,-480000,2100);assertEquals(3,allocations(id).length())
    }

    @Test fun correctingOneAllocationPreservesPrefixNamedOtherAllocationAndHistory():Unit=runBlocking {
        val id=occurrence()
        planning.settle(id,"one",6000,1000,200,at)
        planning.settle(id,"one:two",5000,800,100,at,separatePayment=true)
        val before=repo.snapshot();val other=allocations(id).getJSONObject(1).toString()
        val first=before.entries.single { it.idempotencyKey=="$id:one:settlement" }
        val second=before.entries.single { it.idempotencyKey=="$id:one:two:settlement" }
        planning.voidPayment(id,"one","Incorrect allocation")
        val after=repo.snapshot()
        after.totals(94100,-495000,900)
        assertEquals(15000L,installment(id).remaining());assertEquals(other,allocations(id).getJSONObject(1).toString())
        assertEquals(listOf(first.id),after.entries.filter { it.kind==EntryKind.REVERSAL }.map { it.reversesId })
        assertFalse(after.entries.any { it.reversesId==second.id })
        before.entries.forEach { old->assertEquals(old,after.entries.single { it.id==old.id }) }
        val stable=repo.fingerprint();repeat(3){planning.voidPayment(id,"one","Retry")};assertEquals(stable,repo.fingerprint())
        reject { planning.settle(id,"one",6000,1000,200,at) }
        planning.settle(id,"corrected",4000,700,50,at,separatePayment=true)
        repo.snapshot().totals(89350,-491000,1650);assertEquals(11000L,installment(id).remaining())
        assertTrue(allocations(id).getJSONObject(0).getBoolean("voided"));assertEquals(3,allocations(id).length())
    }

    @Test fun matchedPaymentCorrectionPreservesOriginalBankEvidenceAndOtherPayments():Unit=runBlocking {
        val id=occurrence();val source=DocumentRow("rec04-source","source","Original synthetic bank evidence")
        repo.dao.document(source)
        repo.postPayment("bank","housing",7200,EntryKind.EXPENSE,"Bank original",at,"bank-original",source.id)
        val original=repo.snapshot().entries.single { it.idempotencyKey=="bank-original" }
        planning.settle(id,"matched",6000,1000,200,at,original.id)
        planning.settle(id,"other",5000,800,100,at,separatePayment=true)
        repo.snapshot().totals(86900,-489000,2100)
        val before=repo.snapshot();val other=allocations(id).getJSONObject(1).toString()
        planning.voidPayment(id,"matched","Wrong bank allocation")
        val after=repo.snapshot()
        assertEquals(86900L,after.balance("bank"));assertEquals(-495000L,after.balance("loan"))
        assertEquals(900L,after.balance("interest:EGP"));assertEquals(7200L,after.balance("housing:EGP"))
        assertEquals(15000L,installment(id).remaining());assertEquals(other,allocations(id).getJSONObject(1).toString())
        assertEquals(source,repo.dao.document(source.id))
        before.entries.forEach { old->assertEquals(old,after.entries.single { it.id==old.id }) }
        val restored=after.entries.single { it.idempotencyKey=="restored-match:$id:matched" }
        assertEquals(original.evidenceId,restored.evidenceId);assertEquals(original.postings,restored.postings)
        val stable=repo.fingerprint();repeat(2){planning.voidPayment(id,"matched","Retry")};assertEquals(stable,repo.fingerprint())
    }

    @Test fun invalidAmountsConflictingRetriesAndFuturePaymentsRollbackExactly():Unit=runBlocking {
        val id=occurrence()
        for(values in listOf(Triple(-1L,0L,0L),Triple(1L,-1L,0L),Triple(1L,0L,-1L),Triple(0L,0L,0L),Triple(20001L,0L,0L),Triple(1L,Long.MAX_VALUE,0L))) {
            reject { planning.settle(id,"invalid",values.first,values.second,values.third,at,separatePayment=true) }
        }
        reject { planning.settle(id,"future",1,0,0,at.plusSeconds(3600)) }
        reject { planning.settle(id," ",1,0,0,at) }
        planning.settle(id,"saved",6000,1000,200,at)
        reject { planning.settle(id,"saved",6001,1000,200,at) }
        reject { planning.settle(id,"too-much",14001,0,0,at) }
        reject { planning.voidPayment(id,"saved"," ") }
        reject { planning.voidPayment(id,"missing","No allocation") }
    }

    @Test fun balanceOverflowRollsBackSettlementAndMatchedReclassification():Unit=runBlocking {
        val id=occurrence()
        planning.settle(id,"correction-overflow",6000,1000,200,at)
        repo.reconcile("bank",Long.MAX_VALUE,"Synthetic upper range")
        reject { planning.voidPayment(id,"correction-overflow","Must not overflow cash") }
        assertFalse(allocations(id).getJSONObject(0).optBoolean("voided",false))
        repo.reconcile("bank",50000,"Return to supported correction range")
        planning.voidPayment(id,"correction-overflow","Correction now fits")
        val state=repo.snapshot();val charges=state.accounts.first { it.id=="interest:EGP" }.domain()
        val equity=state.accounts.first { it.id=="equity:EGP" }.domain()
        repo.post(JournalEntry("rec04-limit","rec04-limit",EntryKind.ADJUSTMENT,at,"Synthetic range boundary",
            listOf(Posting(charges.id,Long.MAX_VALUE,Currency.EGP),Posting(equity.id,-Long.MAX_VALUE,Currency.EGP))))
        reject { planning.settle(id,"overflow",1,1,0,at) }
        repo.postPayment("bank","housing",2,EntryKind.EXPENSE,"Bank original",at,"overflow-bank")
        val original=repo.snapshot().entries.single { it.idempotencyKey=="overflow-bank" }
        reject { planning.settle(id,"matched-overflow",1,1,0,at,original.id) }
        assertFalse(repo.snapshot().entries.any { it.reversesId==original.id });assertTrue(installment(id).allocations.isEmpty())
    }

    @Test fun loanAndMortgageUseTheirOwnLiabilityAndNeverCreatePrincipalExpense():Unit=runBlocking {
        repo.createAccount("Personal loan",Currency.EGP,AccountType.LIABILITY,-100000,PaymentMethod.CREDIT,null,"personal")
        val mortgage=occurrence();val loan=occurrence("personal-rule","personal",10000)
        planning.settle(mortgage,"mortgage-payment",3000,150,25,at)
        planning.settle(loan,"loan-payment",2000,100,10,at,separatePayment=true)
        val s=repo.snapshot();s.totals(94715,-497000,285)
        assertEquals(-98000L,s.balance("personal"));assertEquals(17000L,installment(mortgage).remaining());assertEquals(8000L,installment(loan).remaining())
        assertEquals(285L,s.entries.flatMap { it.postings }.filter { p->s.accounts.first { it.id==p.accountId }.type=="EXPENSE" }.sumOf { it.signedMinor })
    }

    @Test fun ordinaryBillsPostAndReverseExactMinorUnitsInEverySupportedCurrency():Unit=runBlocking {
        for(currency in Currency.entries) {
            val account="bill-$currency";val rule="rule-$currency"
            repo.createAccount("Bill $currency",currency,AccountType.ASSET,1001,PaymentMethod.CASH,null,account)
            planning.create("Ordinary bill",account,"utilities",123,
                Recurrence(rule,LocalDate.now(ZoneOffset.UTC).minusDays(2),zone=ZoneOffset.UTC,maxCount=1),auto=false)
            val id=repo.snapshot().docs("occurrence").single { JSONObject(it.payload).getString("rule")==rule }.id
            val before=repo.snapshot();val schedule=repo.dao.document(rule)
            planning.settle(id,"bill",123,7,3,at,separatePayment=true)
            val paid=repo.snapshot();val journal=paid.entries.single { it.idempotencyKey=="$id:bill:settlement" }
            assertEquals(868L,paid.balance(account))
            assertEquals(before.balance("utilities:$currency")+123,paid.balance("utilities:$currency"))
            assertEquals(before.balance("interest:$currency")+10,paid.balance("interest:$currency"))
            assertEquals(setOf(currency),journal.postings.map { it.currency }.toSet())
            assertEquals(InstallmentStatus.PAID,installment(id).status(at))
            journal.validate(paid.accounts.associate { a->a.id to a.domain() })
            planning.voidPayment(id,"bill","Wrong bill")
            val undone=repo.snapshot()
            for(a in before.accounts)assertEquals("Balance changed for ${a.id}",before.balance(a.id),undone.balance(a.id))
            assertEquals(journal,undone.entries.single { it.id==journal.id })
            assertEquals(1,undone.entries.count { it.reversesId==journal.id })
            assertEquals(123L,installment(id).remaining());assertEquals(InstallmentStatus.OVERDUE,installment(id).status(at))
            assertTrue(allocations(id).getJSONObject(0).getBoolean("voided"));assertEquals(schedule,repo.dao.document(rule))
            val stable=repo.fingerprint();planning.voidPayment(id,"bill","Retry");assertEquals(stable,repo.fingerprint())
        }
    }

    @Test fun distinctOccurrenceAndPaymentPairsCannotSilentlyShareASettlementJournal():Unit=runBlocking {
        val first=occurrence("collision")
        val second=occurrence("$first:x")
        val secondSuffix=second.removePrefix("$first:")
        val firstPayment="$secondSuffix:p"
        assertEquals("$first:$firstPayment:settlement","$second:p:settlement")
        planning.settle(first,firstPayment,5000,100,25,at,separatePayment=true)
        val original=repo.snapshot()
        reject { planning.settle(second,"p",5000,100,25,at,separatePayment=true) }
        assertEquals(20000L,installment(second).remaining());assertEquals(0,allocations(second).length())
        assertEquals(1,original.entries.count { it.kind==EntryKind.INSTALLMENT })
        val stable=repo.fingerprint();repeat(3){planning.settle(first,firstPayment,5000,100,25,at)}
        assertEquals(stable,repo.fingerprint())
        planning.settle(second,"different",4000,100,25,at,separatePayment=true)
        repo.snapshot().totals(90750,-491000,250)
        planning.voidPayment(first,firstPayment,"Wrong first allocation")
        repo.snapshot().totals(95875,-496000,125)
        assertEquals(16000L,installment(second).remaining())
    }

    @Test fun legacyAliasesIncludingVoidedHistoryCannotReverseAnotherAllocation():Unit=runBlocking {
        val first=occurrence("legacy");val second=occurrence("$first:x")
        val payment=second.removePrefix("$first:")+":p"
        planning.settle(first,payment,5000,100,25,at)
        val row=repo.dao.document(second)!!;val j=JSONObject(row.payload)
        j.getJSONArray("allocations").put(JSONObject().put("id","p").put("principal",5000)
            .put("interest",100).put("fees",25).put("paidAt",at.toEpochMilli()))
        repo.dao.document(row.copy(payload=j.toString()))
        reject { planning.voidPayment(first,payment,"Ambiguous first alias") }
        reject { planning.voidPayment(second,"p","Ambiguous second alias") }
        j.getJSONArray("allocations").getJSONObject(0).put("voided",true)
        repo.dao.document(row.copy(payload=j.toString()))
        reject { planning.voidPayment(first,payment,"Voided history still owns this identity") }
    }

    @Test fun unrelatedJournalCannotBeReusedOrCorrectedAsAnInstallment():Unit=runBlocking {
        val id=occurrence()
        repo.postPayment("bank","housing",5000,EntryKind.EXPENSE,"Unrelated expense",at,"$id:fake:settlement")
        reject { planning.settle(id,"fake",5000,0,0,at,separatePayment=true) }
        val row=repo.dao.document(id)!!;val j=JSONObject(row.payload)
        j.getJSONArray("allocations").put(JSONObject().put("id","fake").put("principal",5000)
            .put("interest",0).put("fees",0).put("paidAt",at.toEpochMilli()))
        repo.dao.document(row.copy(payload=j.toString()))
        reject { planning.voidPayment(id,"fake","Wrong journal kind") }
    }

    @Test fun malformedLegacyAllocationCannotReverseDifferentEconomicsAndArchivedDestinationsStillCorrect():Unit=runBlocking {
        val id=occurrence();planning.settle(id,"real",5000,100,25,at)
        val original=repo.dao.document(id)!!
        for(change in listOf("principal","interest","fees","account","loanAccount","currency")) {
            val j=JSONObject(original.payload)
            if(change in listOf("principal","interest","fees")) {
                val allocation=j.getJSONArray("allocations").getJSONObject(0)
                allocation.put(change,allocation.getLong(change)+1)
            } else j.put(change,when(change) { "account"->"loan";"loanAccount"->"bank";else->"USD" })
            repo.dao.document(original.copy(payload=j.toString()))
            reject { planning.voidPayment(id,"real","Malformed $change") }
        }
        repo.dao.document(original)
        val loan=repo.dao.accounts().first { it.id=="loan" };repo.dao.updateAccount(loan.copy(archived=true))
        planning.voidPayment(id,"real","Correct archived destination")
        val corrected=repo.snapshot()
        assertEquals(100000L,corrected.balance("bank"));assertEquals(-500000L,corrected.balance("loan"));assertEquals(0L,corrected.balance("interest:EGP"))
        corrected.entries.single { it.kind==EntryKind.REVERSAL }.validate(corrected.accounts.associate { a->a.id to a.domain() })
        assertTrue(allocations(id).getJSONObject(0).getBoolean("voided"))
        assertTrue(repo.dao.accounts().first { it.id=="loan" }.archived)
    }

    @Test fun reservedReclassificationIdentityRejectsManualAndMatchedSettlement():Unit=runBlocking {
        val id=occurrence("reserved-reclassification")
        repo.postPayment("bank","housing",7200,EntryKind.EXPENSE,"Original bank payment",at,"reserved-bank-original")
        val bank=repo.snapshot().entries.single { it.idempotencyKey=="reserved-bank-original" }
        repo.postPayment("bank","food",1,EntryKind.EXPENSE,"Unrelated reserved identity",at,"reclassify:$id:payment")
        val row=repo.dao.document(id)!!
        for(selected in listOf<String?>(null,bank.id)) {
            reject { planning.settle(id,"payment",6000,1000,200,at,selected,separatePayment=selected==null) }
            assertEquals(row,repo.dao.document(id))
            assertEquals(bank,repo.snapshot().entries.single { it.id==bank.id })
            assertEquals(0,allocations(id).length())
        }
    }

    @Test fun reservedCorrectionIdentityCannotSkipInstallmentReversal():Unit=runBlocking {
        val id=occurrence("reserved-correction")
        planning.settle(id,"payment",5000,100,25,at)
        val original=repo.snapshot().entries.single { it.idempotencyKey=="$id:payment:settlement" }
        repo.postPayment("bank","food",1,EntryKind.EXPENSE,"Unrelated reserved identity",at,"void-allocation:${original.id}")
        val row=repo.dao.document(id)!!
        reject { planning.voidPayment(id,"payment","Reserved reversal identity") }
        assertEquals(row,repo.dao.document(id));assertEquals(15000L,installment(id).remaining())
        assertEquals(original,repo.snapshot().entries.single { it.id==original.id })
    }

    @Test fun reservedMatchedRestorationIdentityCannotSkipBankDebit():Unit=runBlocking {
        val id=occurrence("reserved-match-restoration")
        repo.postPayment("bank","housing",7200,EntryKind.EXPENSE,"Original bank payment",at,"restoration-bank-original")
        val bank=repo.snapshot().entries.single { it.idempotencyKey=="restoration-bank-original" }
        planning.settle(id,"payment",6000,1000,200,at,bank.id)
        repo.postPayment("bank","food",1,EntryKind.EXPENSE,"Unrelated reserved identity",at,"restored-match:$id:payment")
        val row=repo.dao.document(id)!!;val entries=repo.snapshot().entries
        reject { planning.voidPayment(id,"payment","Reserved bank restoration identity") }
        assertEquals(row,repo.dao.document(id));assertEquals(14000L,installment(id).remaining())
        assertEquals(entries,repo.snapshot().entries)
    }

    @Test fun matchedCorrectionRejectsUnrelatedMissingAndSharedEvidencePointers():Unit=runBlocking {
        val id=occurrence("matched-evidence-ownership")
        val source=DocumentRow("matched-ownership-source","source","Immutable synthetic bank evidence")
        repo.dao.document(source)
        repo.postPayment("bank","housing",7200,EntryKind.EXPENSE,"Original bank payment",at,"ownership-bank-original",source.id)
        val bank=repo.snapshot().entries.single { it.idempotencyKey=="ownership-bank-original" }
        assertNull(bank.fxSnapshotId)
        val quote=FxSnapshot("ownership-quote","fixture",at.minusSeconds(1),at,null,mapOf(
            Currency.USD to java.math.BigDecimal.ONE,Currency.EUR to java.math.BigDecimal.ONE,Currency.EGP to java.math.BigDecimal("50")))
        repo.saveFx(quote)
        planning.settle(id,"payment",6000,1000,200,at,bank.id)
        val original=repo.snapshot().entries.single { it.idempotencyKey=="$id:payment:settlement" }
        assertEquals("A bank record without FX may use the current settlement quote",quote.id,original.fxSnapshotId)
        repo.postPayment("bank","income",7200,EntryKind.INCOME,"Unrelated income",at,"ownership-unrelated-income")
        repo.postPayment("bank","food",7200,EntryKind.EXPENSE,"Unrelated equal bank expense",at,"ownership-unrelated-expense")
        val row=repo.dao.document(id)!!
        val unrelated=repo.snapshot().entries.filter { it.idempotencyKey in setOf("ownership-unrelated-income","ownership-unrelated-expense") }
        assertEquals(2,unrelated.size)
        for(selected in unrelated.map { it.id }+listOf<String?>(null)) {
            val payload=JSONObject(row.payload);val allocation=payload.getJSONArray("allocations").getJSONObject(0)
            if(selected==null)allocation.remove("matchedEntry")else allocation.put("matchedEntry",selected)
            repo.dao.document(row.copy(payload=payload.toString()))
            reject { planning.voidPayment(id,"payment","Unrelated or missing bank evidence") }
            assertEquals(original,repo.snapshot().entries.single { it.id==original.id })
            assertEquals(bank,repo.snapshot().entries.single { it.id==bank.id })
            repo.dao.document(row)
        }
        val other=occurrence("shared-matched-evidence");val otherRow=repo.dao.document(other)!!
        val shared=JSONObject(otherRow.payload)
        val alias=JSONObject(JSONObject(row.payload).getJSONArray("allocations").getJSONObject(0).toString()).put("id","shared-payment")
        shared.getJSONArray("allocations").put(alias)
        repo.dao.document(otherRow.copy(payload=shared.toString()))
        reject { planning.voidPayment(id,"payment","Bank evidence shared by active allocations") }
        alias.put("voided",true)
        repo.dao.document(otherRow.copy(payload=shared.toString()))
        val before=repo.snapshot()
        planning.voidPayment(id,"payment","Correct uniquely owned bank allocation")
        val after=repo.snapshot()
        before.entries.forEach { entry->assertEquals(entry,after.entries.single { it.id==entry.id }) }
        val restored=after.entries.single { it.idempotencyKey=="restored-match:$id:payment" }
        assertEquals(bank.postings,restored.postings);assertEquals(bank.evidenceId,restored.evidenceId);assertEquals(bank.fxSnapshotId,restored.fxSnapshotId)
        assertEquals(source,repo.dao.document(source.id));assertTrue(allocations(id).getJSONObject(0).getBoolean("voided"))
        val fingerprint=repo.fingerprint();repeat(2){planning.voidPayment(id,"payment","Retry")};assertEquals(fingerprint,repo.fingerprint())
    }

    @Test fun matchedCorrectionRejectsTamperedReclassificationEconomics():Unit=runBlocking {
        val id=occurrence("reclassification-economics")
        repo.postPayment("bank","housing",7200,EntryKind.EXPENSE,"Original bank payment",at,"economics-bank-original")
        val bank=repo.snapshot().entries.single { it.idempotencyKey=="economics-bank-original" }
        planning.settle(id,"payment",6000,1000,200,at,bank.id)
        val original=repo.snapshot().entries.single { it.idempotencyKey=="$id:payment:settlement" }
        val reversal=repo.snapshot().entries.single { it.idempotencyKey=="reclassify:$id:payment" }
        // A restored balanced journal can retain its identity while carrying different cash economics.
        repo.db.openHelper.writableDatabase.execSQL("UPDATE postings SET signedMinor = signedMinor / 2 WHERE entryId = ?",arrayOf(reversal.id))
        val tampered=repo.snapshot()
        tampered.entries.single { it.id==reversal.id }.validate(tampered.accounts.associate { it.id to it.domain() })
        assertNotEquals(reversal.postings,tampered.entries.single { it.id==reversal.id }.postings)
        reject { planning.voidPayment(id,"payment","Reclassification economics changed") }
        val after=repo.snapshot()
        assertEquals(original,after.entries.single { it.id==original.id });assertEquals(bank,after.entries.single { it.id==bank.id })
        assertFalse(allocations(id).getJSONObject(0).optBoolean("voided",false))
    }

    @Test fun correctionRejectsAnInstallmentAlreadyReversedUnderAnotherIdentity():Unit=runBlocking {
        val id=occurrence("already-reversed-installment")
        planning.settle(id,"payment",5000,100,25,at)
        val original=repo.snapshot().entries.single { it.idempotencyKey=="$id:payment:settlement" }
        repo.post(original.reversal("restored-installment-reversal",original.occurredAt))
        val before=repo.snapshot();val row=repo.dao.document(id)!!
        assertEquals(1,before.entries.count { it.reversesId==original.id })
        assertEquals(0,repo.dao.countKey("void-allocation:${original.id}"))
        reject { planning.voidPayment(id,"payment","Installment already has a reversal") }
        assertEquals(row,repo.dao.document(id));assertEquals(before.entries,repo.snapshot().entries)
        assertFalse(allocations(id).getJSONObject(0).optBoolean("voided",false))
    }

    @Test fun matchedCorrectionRejectsAdditionalBankReversalOwnership():Unit=runBlocking {
        for((index,reverseReclassification)in listOf(false,true).withIndex()) {
            val id=occurrence("additional-bank-reversal-$index")
            val bankKey="additional-reversal-bank-original:$index"
            repo.postPayment("bank","housing",7200,EntryKind.EXPENSE,"Original bank payment",at,bankKey)
            val bank=repo.snapshot().entries.single { it.idempotencyKey==bankKey }
            planning.settle(id,"payment",6000,1000,200,at,bank.id)
            val reclassification=repo.snapshot().entries.single { it.idempotencyKey=="reclassify:$id:payment" }
            val target=if(reverseReclassification)reclassification else bank
            repo.post(target.reversal("restored-additional-bank-reversal:$index",target.occurredAt))
            val before=repo.snapshot();val row=repo.dao.document(id)!!
            assertEquals(if(reverseReclassification)1 else 2,before.entries.count { it.reversesId==bank.id })
            assertEquals(if(reverseReclassification)1 else 0,before.entries.count { it.reversesId==reclassification.id })
            reject { planning.voidPayment(id,"payment","Bank evidence has ambiguous reversal ownership") }
            assertEquals(row,repo.dao.document(id));assertEquals(before.entries,repo.snapshot().entries)
            assertFalse(allocations(id).getJSONObject(0).optBoolean("voided",false))
        }
    }
}
