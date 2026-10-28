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
import java.io.File
import java.math.BigDecimal
import java.security.SecureRandom
import java.time.*
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RecurringFxPrerequisiteTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="fx02-${UUID.randomUUID()}.db"
    private val key=ByteArray(32).also(SecureRandom()::nextBytes)
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    private lateinit var walletBefore:String
    private val actualRepo get()=(context.applicationContext as VaultApp).repository
    private val at=Instant.ofEpochMilli(System.currentTimeMillis()-60000)

    @Before fun setup():Unit=runBlocking {
        walletBefore=actualRepo.fingerprint()
        assertEquals("Requires the dedicated unchanged synthetic wallet","6ec307854a40d4320d594e6fb772d2dd2690054ea7f0ac548f4492400cd027d2",walletBefore)
        System.loadLibrary("sqlcipher");open();repo.seed()
        repo.createAccount("Synthetic EGP bank",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.DEBIT,null,"bank")
        repo.createAccount("Synthetic USD bank",Currency.USD,AccountType.ASSET,0,PaymentMethod.DEBIT,null,"usd")
        repo.createAccount("Synthetic USD mortgage",Currency.USD,AccountType.LIABILITY,-1000,PaymentMethod.CREDIT,null,"loan")
    }
    private fun open() {
        db=Room.databaseBuilder(context,VaultDatabase::class.java,name)
            .openHelperFactory(SupportOpenHelperFactory(key.copyOf())).build()
        repo=VaultRepository(db)
    }
    @After fun cleanup():Unit=runBlocking {
        if(::db.isInitialized)db.close()
        context.deleteDatabase(name);key.fill(0)
        val removed=listOf(name,"$name-wal","$name-shm","$name-journal").all { !context.getDatabasePath(it).exists() }
        val after=actualRepo.fingerprint()
        File(context.filesDir,"qa-fx02-cleanup.json").writeText(JSONObject()
            .put("privateDatabase",name).put("privateDatabaseRemoved",removed)
            .put("memoryKeyCleared",key.all { it==0.toByte() }).put("keyNeverPersisted",true)
            .put("actualWalletBefore",walletBefore).put("actualWalletAfter",after)
            .put("actualWalletUnchanged",walletBefore==after).toString())
        assertTrue(removed);assertTrue(key.all { it==0.toByte() });assertEquals(walletBefore,after)
    }
    private suspend fun balances(bank:Long,usd:Long,loan:Long,egpFees:Long,usdFees:Long):VaultState {
        val s=repo.snapshot()
        assertEquals(bank,s.balance("bank"));assertEquals(usd,s.balance("usd"));assertEquals(loan,s.balance("loan"))
        assertEquals(egpFees,s.balance("interest:EGP"));assertEquals(usdFees,s.balance("interest:USD"))
        for(currency in Currency.entries) {
            val expense=s.accounts.filter { it.type=="EXPENSE"&&it.currency==currency.name }.sumOf { s.balance(it.id) }
            assertEquals(if(currency==Currency.EGP)egpFees else if(currency==Currency.USD)usdFees else 0L,expense)
            assertEquals(0L,s.balance("income:$currency"))
        }
        val accounts=s.accounts.associate { it.id to it.domain() }
        s.entries.forEach { entry->
            entry.validate(accounts)
            entry.postings.groupBy { it.currency }.forEach { (_,postings)->assertEquals(0L,postings.sumOf { it.signedMinor }) }
        }
        assertEquals(0L,FinancialReports.total(accounts.values.toList(),s.entries,s.fxSnapshots(),AccountType.INCOME,Currency.EGP).amount.minor)
        return s
    }
    private suspend fun transfer(id:String,total:Long,fee:Long,received:Long,quote:String):JournalEntry {
        val s=repo.snapshot();fun account(id:String)=s.accounts.single { it.id==id }.domain()
        val amounts=TransferAmounts.fromTotal(Money(total,Currency.EGP),Money(fee,Currency.EGP),Currency.USD,Money(received,Currency.USD))
        assertEquals(total-fee,amounts.principal.minor);assertEquals(received,amounts.received.minor)
        val entry=Ledger.transfer(id,id,account("bank"),account("usd"),amounts.principal,amounts.received,at,
            "Synthetic actual bank debit and credit",amounts.fee,account("interest:EGP"),quote)
        repo.post(entry)
        return repo.snapshot().entries.single { it.id==id }
    }

    @Test fun actualFxFundingMortgageCorrectionAndImmutableQuoteSurviveEncryptedReopen():Unit=runBlocking {
        val quote=FxSnapshot("fx02-original","synthetic-reference",at,at,null,mapOf(Currency.USD to BigDecimal.ONE,
            Currency.EUR to BigDecimal("1.99999999999999999999"),Currency.EGP to BigDecimal("50")))
        repo.saveFx(quote)
        val quoteDocument=repo.dao.document(quote.id)!!
        assertEquals(Currency.entries.toSet(),quote.perUsd.keys)
        assertEquals(1L,quote.convert(Money(1,Currency.EUR),Currency.USD).minor)
        assertEquals(55L,quote.convert(Money(2750,Currency.EGP),Currency.USD).minor)
        val original=transfer("fx02-actual",2770,20,50,quote.id)
        balances(97230,50,-1000,20,0)
        assertEquals(quote.id,original.fxSnapshotId)
        assertEquals(-2750L,original.postings.single { it.accountId=="bank"&&it.signedMinor==-2750L }.signedMinor)
        assertEquals(50L,original.postings.single { it.accountId=="usd" }.signedMinor)

        val planning=PlanningService(repo)
        val entries=repo.snapshot().entries
        planning.create("Synthetic funded mortgage","usd","housing",50,
            Recurrence("fx02-mortgage",LocalDate.now(ZoneOffset.UTC).minusDays(1),LocalTime.NOON,ZoneOffset.UTC,maxCount=1),loanAccount="loan")
        val occurrence=repo.snapshot().docs("occurrence").single()
        assertFalse(JSONObject(repo.dao.document("fx02-mortgage")!!.payload).getBoolean("auto"))
        planning.sync(Instant.now())
        assertEquals(entries,repo.snapshot().entries)
        assertEquals(0L,PlanCodec.funding(repo.snapshot(),Instant.now()).single().shortfallMinor)
        assertFalse(JSONObject(repo.dao.document(occurrence.id)!!.payload).has("preparedAt"))
        planning.settle(occurrence.id,"actual-payment",30,2,1,Instant.now())
        val paid=balances(97230,17,-970,20,3).entries.single { it.kind==EntryKind.INSTALLMENT }
        assertEquals(quote.id,paid.fxSnapshotId)
        planning.voidPayment(occurrence.id,"actual-payment","Synthetic allocation correction")
        var s=balances(97230,50,-1000,20,0)
        assertEquals(original,s.entries.single { it.id==original.id });assertEquals(paid,s.entries.single { it.id==paid.id })
        assertEquals(quote.id,s.entries.single { it.reversesId==paid.id }.fxSnapshotId)
        val correctedOccurrence=s.docs("occurrence").single()
        assertEquals(occurrence.id,correctedOccurrence.id)
        assertEquals(JSONObject(occurrence.payload).getLong("dueAt"),JSONObject(correctedOccurrence.payload).getLong("dueAt"))
        assertTrue(JSONObject(correctedOccurrence.payload).getJSONArray("allocations").getJSONObject(0).getBoolean("voided"))

        repo.reverse(original.id,"Synthetic wrong actual transfer")
        s=balances(100000,0,-1000,0,0)
        val reversal=s.entries.single { it.reversesId==original.id };assertEquals(quote.id,reversal.fxSnapshotId)
        val beforeDuplicate=repo.fingerprint()
        assertTrue(runCatching { repo.reverse(original.id,"Duplicate correction") }.isFailure)
        assertEquals(beforeDuplicate,repo.fingerprint())
        val corrected=transfer("fx02-corrected",2820,19,51,quote.id)
        s=balances(97180,51,-1000,19,0)
        assertEquals(quote.id,corrected.fxSnapshotId)
        assertEquals(-2801L,corrected.postings.single { it.accountId=="bank"&&it.signedMinor==-2801L }.signedMinor)
        val journals=s.entries
        val native=s.accounts.associate { it.id to s.balance(it.id) }
        repo.saveFx(quote.copy(id="fx02-newer",effectiveAt=at.plusSeconds(1),fetchedAt=at.plusSeconds(1),perUsd=quote.perUsd+(Currency.EGP to BigDecimal("60"))))
        s=balances(97180,51,-1000,19,0)
        assertEquals(quoteDocument,repo.dao.document(quote.id));assertEquals(journals,s.entries)
        assertEquals(native,s.accounts.associate { it.id to s.balance(it.id) })
        assertEquals(quote, s.fxSnapshots().single { it.id==quote.id })
        val fingerprint=repo.fingerprint();db.close();open()
        assertEquals(fingerprint,repo.fingerprint());balances(97180,51,-1000,19,0)
        assertEquals(quoteDocument,repo.dao.document(quote.id));assertEquals(journals,repo.snapshot().entries)
    }
}
