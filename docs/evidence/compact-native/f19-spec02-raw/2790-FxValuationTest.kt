package com.saldovault.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.*
import org.junit.Assert.*
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/** Isolated encrypted databases: never changes the app wallet or its FX history. */
class FxValuationTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="fx-qa-${UUID.randomUUID()}.db"
    private val key=ByteArray(32).also(java.security.SecureRandom()::nextBytes)
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    private val at=Instant.parse("2026-10-20T12:00:00Z")
    private fun open() {
        System.loadLibrary("sqlcipher")
        db=Room.databaseBuilder(context,VaultDatabase::class.java,name).openHelperFactory(SupportOpenHelperFactory(key.copyOf())).build()
        repo=VaultRepository(db)
    }
    private fun quote(id:String,egp:String,time:Instant=at)=FxSnapshot(id,"Synthetic reference",time,time,time.plusSeconds(86400),mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal.ONE,Currency.EGP to BigDecimal(egp)))
    @Before fun setup()=runBlocking { open();repo.seed() }
    @After fun cleanup() { db.close();context.deleteDatabase(name);key.fill(0) }
    private fun income(s:VaultState,c:Currency)=FinancialReports.total(s.accounts.map { it.domain() },s.entries,s.fxSnapshots(),AccountType.INCOME,c)

    @Test fun fx01SalaryRevaluesWithoutRepostingOrRewritingHistory()=runBlocking {
        repo.createAccount("EUR salary",Currency.EUR,AccountType.ASSET,0,PaymentMethod.DEBIT,null,"eur")
        repo.saveFx(quote("salary-50","50"))
        repo.postPayment("eur","food",100000,EntryKind.INCOME,"EUR1000 salary",at,"salary")
        val posted=repo.snapshot();val entries=posted.entries
        assertEquals(100000L,posted.balance("eur"));assertEquals(5000000L,posted.currentValuation(Currency.EGP).total.minor)
        assertEquals(5000000L,income(posted,Currency.EGP).amount.minor)
        repo.saveFx(quote("wealth-55","55",at.plusSeconds(86400)))
        for(currency in Currency.entries) {
            repo.setting("currency",currency.name)
            val s=repo.snapshot();assertEquals(entries,s.entries);assertEquals(100000L,s.balance("eur"))
            assertEquals(5500000L,s.currentValuation(Currency.EGP).total.minor)
            assertEquals(5000000L,income(s,Currency.EGP).amount.minor)
            assertEquals(100000L,income(s,Currency.EUR).amount.minor)
        }
        db.close();open()
        val reopened=repo.snapshot();assertEquals(entries,reopened.entries);assertEquals(100000L,reopened.balance("eur"))
        assertEquals("salary-50",reopened.entries.single().fxSnapshotId)
        assertEquals(5500000L,reopened.currentValuation(Currency.EGP).total.minor)
        assertEquals(5000000L,income(reopened,Currency.EGP).amount.minor)
    }

    @Test fun fx02ActualSettlementFeesReversalAndCorrectionBalancePerCurrency()=runBlocking {
        repo.createAccount("Euro",Currency.EUR,AccountType.ASSET,20000,PaymentMethod.CASH,null,"eur")
        repo.createAccount("Pound",Currency.EGP,AccountType.ASSET,0,PaymentMethod.CASH,null,"egp")
        repo.saveFx(quote("reference","50"))
        val s=repo.snapshot();val from=s.accounts.single { it.id=="eur" }.domain();val to=s.accounts.single { it.id=="egp" }.domain()
        val fees=s.accounts.single { it.id=="interest:EUR" }.domain()
        val amounts=TransferAmounts.fromTotal(Money(10200,Currency.EUR),Money(200,Currency.EUR),Currency.EGP,Money(547891,Currency.EGP))
        val transfer=Ledger.transfer("settlement","settlement",from,to,amounts.principal,amounts.received,at,"Actual settlement",Money(200,Currency.EUR),fees,"reference")
        repo.post(transfer)
        val first=repo.snapshot();assertEquals(9800L,first.balance("eur"));assertEquals(547891L,first.balance("egp"))
        assertEquals(200L,first.balance(fees.id));assertEquals(0L,income(first,Currency.EGP).amount.minor)
        assertNotEquals(quote("reference","50").convert(amounts.principal,Currency.EGP).minor,first.balance("egp"))
        repo.reverse(transfer.id,"Correct actual credited amount")
        repo.post(transfer.copy(id="corrected",idempotencyKey="corrected",postings=Ledger.transfer("x","x",from,to,amounts.principal,Money(548000,Currency.EGP),at,"Corrected",Money(200,Currency.EUR),fees,"reference").postings))
        val corrected=repo.snapshot();assertEquals(9800L,corrected.balance("eur"));assertEquals(548000L,corrected.balance("egp"))
        assertEquals(200L,corrected.balance(fees.id));assertEquals(0L,income(corrected,Currency.EUR).amount.minor)
        corrected.entries.forEach { it.validate(corrected.accounts.map { row->row.domain() }.associateBy { row->row.id }) }
        assertEquals(transfer,corrected.entries.single { it.id==transfer.id })
        assertEquals(quote("reference","50"),corrected.fxSnapshots().single())
    }

    @Test fun fx04ExpiredQuoteCannotResolveANewBackdatedPayment()=runBlocking {
        repo.createAccount("Euro",Currency.EUR,AccountType.ASSET,0,PaymentMethod.CASH,null,"eur")
        val q=quote("expired","50");repo.saveFx(q)
        repo.postPayment("eur","food",100,EntryKind.INCOME,"Within publication",at.plusSeconds(86399),"within")
        repo.postPayment("eur","food",200,EntryKind.INCOME,"After expiry",at.plusSeconds(2*86400),"expired")
        val s=repo.snapshot()
        assertEquals(q.id,s.entries.single { it.idempotencyKey=="within" }.fxSnapshotId)
        assertNull("An expired quote cannot resolve a later date",s.entries.single { it.idempotencyKey=="expired" }.fxSnapshotId)
        assertFalse(income(s,Currency.EGP).complete);assertEquals(300L,s.balance("eur"))
        repo.split("eur",listOf("food" to 50L),"Expired split",at.plusSeconds(2*86400),"expired-split")
        repo.correctPayment(s.entries.single { it.idempotencyKey=="within" }.id,"eur","food",150,EntryKind.INCOME,"Moved salary",at.plusSeconds(3*86400),"Correct date","moved-date",emptyList())
        val corrected=repo.snapshot()
        assertNull(corrected.entries.single { it.idempotencyKey=="expired-split" }.fxSnapshotId)
        assertNull(corrected.entries.single { it.idempotencyKey=="correction:moved-date" }.fxSnapshotId)
        assertEquals(300L,corrected.balance("eur"));assertFalse(income(corrected,Currency.EGP).complete)
        assertEquals(q.id,corrected.entries.single { it.idempotencyKey=="within" }.fxSnapshotId)
    }
    @Test fun fx04MissingHistoricalRatesStayUnresolvedAndNativeMoneyStaysExact()=runBlocking {
        repo.createAccount("Euro",Currency.EUR,AccountType.ASSET,0,PaymentMethod.CASH,null,"eur")
        repo.createAccount("Pound debt",Currency.EGP,AccountType.LIABILITY,-100,PaymentMethod.CREDIT,null,"egp")
        assertTrue(repo.snapshot().currentValuation(Currency.EGP).complete)
        repo.postPayment("eur","food",3,EntryKind.INCOME,"Backdated",at.minusSeconds(86400),"backdated")
        val missing=repo.snapshot();assertFalse(missing.currentValuation(Currency.EGP).complete)
        assertEquals(setOf(Currency.EUR),missing.currentValuation(Currency.EGP).missingCurrencies)
        assertFalse(income(missing,Currency.EGP).complete);assertTrue(income(missing,Currency.EUR).complete)
        repo.saveFx(quote("today","0.5"))
        val later=repo.snapshot();assertNull(later.entries.single { it.idempotencyKey=="backdated" }.fxSnapshotId)
        assertFalse(income(later,Currency.EGP).complete);assertEquals(0L,income(later,Currency.EGP).amount.minor)
        assertEquals(3L,later.balance("eur"));assertEquals(-98L,later.currentValuation(Currency.EGP).total.minor)
        assertTrue(later.latestFx()!!.staleAt(at.plusSeconds(200000)))
    }
}
