package com.saldovault.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.math.BigDecimal
import java.time.*
import java.util.UUID

/** Each test owns an encrypted database, including its history and immutable quote. */
class BudgetPersistenceTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="budget-${UUID.randomUUID()}.db"
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    private val month=YearMonth.of(2026,8)
    private val zone=ZoneId.of("Africa/Cairo")
    @Before fun setup()=runBlocking {
        System.loadLibrary("sqlcipher")
        db=Room.databaseBuilder(context,VaultDatabase::class.java,name).openHelperFactory(SupportOpenHelperFactory(ByteArray(32){67})).build()
        repo=VaultRepository(db);repo.seed()
        repo.createAccount("Budget euro",Currency.EUR,AccountType.ASSET,100000,PaymentMethod.DEBIT,null,"euro")
        repo.createAccount("Other euro",Currency.EUR,AccountType.ASSET,100000,PaymentMethod.DEBIT,null,"other")
        val at=month.atDay(1).atStartOfDay(zone).toInstant()
        repo.saveFx(FxSnapshot("fx:budget","Synthetic historical",at,at,null,mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal.ONE,Currency.EGP to BigDecimal("50"))))
    }
    @After fun cleanup(){if(::db.isInitialized)db.close();context.deleteDatabase(name)}
    private suspend fun post(key:String,minor:Long,offset:Long=0,account:String="euro",category:String="food",kind:EntryKind=EntryKind.EXPENSE,quote:String?="fx:budget") {
        val s=repo.snapshot();val at=month.plusMonths(offset).atDay(15).atTime(12,0).atZone(zone).toInstant()
        repo.post(Ledger.payment(key,key,s.accounts.single { it.id==account }.domain(),s.accounts.single { it.id=="$category:EUR" }.domain(),Money(minor,Currency.EUR),kind,key,at,quote))
    }
    private suspend fun plan(id:String="budget",rollover:BudgetRollover=BudgetRollover.UNUSED,target:Long=100000):DocumentRow {
        val row=DocumentRow(id,"budgets",JSONObject().put("name","Historical dining").put("target",target).put("currency","EGP").put("account","euro").put("category","food").put("archived",false).put("startedMonth",month.toString()).put("rules",JSONArray().put(JSONObject().put("effective",month.toString()).put("target",target).put("rollover",rollover.name))).toString())
        repo.dao.document(row);BudgetPlans.validate(row);return row
    }
    @Test fun scopedHistoryUsesOriginalQuoteThroughRefundsAndRollover()=runBlocking {
        post("dinner",2500);post("other-account",9999,account="other");post("transport",9999,category="transport");post("next-month",100,1)
        val row=plan();val before=repo.snapshot();val original=before.entries.single { it.id=="dinner" }
        var periods=BudgetPlans.periods(before,row,month.plusMonths(1))
        assertEquals(listOf(125000L,5000L),periods.map { it.spent });assertEquals(listOf(100000L,100000L),periods.map { it.available })
        assertEquals(-25000L,periods[0].remaining)
        post("refund",1000,kind=EntryKind.REFUND)
        periods=BudgetPlans.periods(repo.snapshot(),row,month.plusMonths(1))
        assertEquals(listOf(75000L,5000L),periods.map { it.spent });assertEquals(125000L,periods[1].available)
        val prior=before.fxSnapshots().single();val later=prior.effectiveAt.plusSeconds(86400)
        repo.saveFx(prior.copy(id="fx:new",effectiveAt=later,fetchedAt=later,perUsd=prior.perUsd+(Currency.EGP to BigDecimal("55"))))
        assertEquals(periods,BudgetPlans.periods(repo.snapshot(),row,month.plusMonths(1)))
        assertEquals(original,repo.snapshot().entries.single { it.id=="dinner" });assertEquals(-2500L,original.postings.single { it.accountId=="euro" }.signedMinor)
        assertEquals(BigDecimal("50"),repo.snapshot().fxSnapshots().single { it.id=="fx:budget" }.perUsd[Currency.EGP])
    }
    @Test fun allAccountCategoryAndMonthScopesReconcileExactExpensePostings()=runBlocking {
        post("dinner",2500);post("other-food",100,account="other");post("transport",200,category="transport");post("next-month",300,1)
        val row=plan()
        for((account,category,expected)in listOf(Triple(null,null,140000L),Triple("euro",null,135000L),Triple(null,"food",130000L),Triple("euro","food",125000L))) {
            val j=JSONObject(row.payload).put("account",account?:JSONObject.NULL).put("category",category?:JSONObject.NULL)
            val scoped=row.copy(payload=j.toString());BudgetPlans.validate(scoped)
            val periods=BudgetPlans.periods(repo.snapshot(),scoped,month.plusMonths(1))
            assertEquals(expected,periods[0].spent);assertEquals(15000L,periods[1].spent)
        }
    }
    @Test fun missingRateStopsCarryUntilResetAndNeverBecomesACompleteZero()=runBlocking {
        post("unknown",2500,quote=null);val row=plan()
        val p=BudgetPlans.periods(repo.snapshot(),row,month.plusMonths(1))
        assertFalse(p[0].complete);assertFalse(p[1].complete);assertEquals(0L,p[0].spent);assertEquals(0L,p[1].carried)
        val j=JSONObject(row.payload);j.getJSONArray("rules").put(JSONObject().put("effective",month.plusMonths(1).toString()).put("target",80000).put("rollover","RESET"))
        val reset=row.copy(payload=j.toString());repo.dao.document(reset)
        val changed=BudgetPlans.periods(repo.snapshot(),reset,month.plusMonths(1))
        assertEquals(p[0],changed[0]);assertTrue(changed[1].complete);assertEquals(80000L,changed[1].available)
    }
    @Test fun negativeAndZeroSpendingRetainExactAllowanceAndArchiveHistory()=runBlocking {
        post("refund",100,kind=EntryKind.REFUND);val row=plan()
        val before=repo.snapshot();val periods=BudgetPlans.periods(before,row,month.plusMonths(1))
        assertEquals(-5000L,periods[0].spent);assertEquals(0L,periods[1].spent);assertEquals(205000L,periods[1].available)
        SavingsPlans(repo).archive(row.id,true)
        val archived=repo.dao.document(row.id)!!;assertTrue(JSONObject(archived.payload).getBoolean("archived"))
        assertEquals(periods,BudgetPlans.periods(repo.snapshot(),archived,month.plusMonths(1)))
        SavingsPlans(repo).archive(row.id,false)
        assertEquals(before.entries,repo.snapshot().entries);assertEquals(before.accounts,repo.snapshot().accounts)
        assertEquals(periods,BudgetPlans.periods(repo.snapshot(),repo.dao.document(row.id)!!,month.plusMonths(1)))
    }
    @Test fun nextPeriodTargetSurvivesEncryptedReopenAndCannotChangeScope()=runBlocking {
        val now=YearMonth.now(zone);val service=SavingsPlans(repo)
        service.budget("dated","Dining",Money(100000,Currency.EGP),"euro","food",BudgetRollover.UNUSED,now)
        val original=BudgetPlans.periods(repo.snapshot(),repo.dao.document("dated")!!,now).single()
        service.budget("dated","Dining",Money(150000,Currency.EGP),"euro","food",BudgetRollover.UNUSED,now.plusMonths(1))
        val before=repo.snapshot();val fingerprint=repo.fingerprint()
        assertEquals(original,BudgetPlans.periods(before,repo.dao.document("dated")!!,now.plusMonths(1))[0])
        assertEquals(250000L,BudgetPlans.periods(before,repo.dao.document("dated")!!,now.plusMonths(1))[1].available)
        for((account,category,currency)in listOf(Triple("other","food",Currency.EGP),Triple("euro","transport",Currency.EGP),Triple("euro","food",Currency.EUR))) {
            assertTrue(runCatching { service.budget("dated","Changed",Money(100000,currency),account,category) }.isFailure);assertEquals(fingerprint,repo.fingerprint())
        }
        db.close();db=Room.databaseBuilder(context,VaultDatabase::class.java,name).openHelperFactory(SupportOpenHelperFactory(ByteArray(32){67})).build();repo=VaultRepository(db)
        assertEquals(fingerprint,repo.fingerprint());assertEquals(before.entries,repo.snapshot().entries)
        assertEquals(listOf(100000L,150000L),BudgetPlans.rules(repo.dao.document("dated")!!).map { it.target })
        assertEquals(1,repo.snapshot().docs("budgetRevision").size)
    }
}
