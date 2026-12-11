package com.saldovault.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.*
import org.junit.Assert.*
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** Real encrypted database, no real financial information and no user wallet writes. */
class LedgerOrganizationPersistenceTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="groups-${UUID.randomUUID()}.db"
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    private fun reopen(){db=Room.databaseBuilder(context,VaultDatabase::class.java,name).openHelperFactory(SupportOpenHelperFactory(ByteArray(32){77})).build();repo=VaultRepository(db)}
    @Before fun setup()=runBlocking { System.loadLibrary("sqlcipher");reopen();repo.seed();repo.createAccount("Fixture bank",Currency.EGP,AccountType.ASSET,10000,PaymentMethod.DEBIT,null,"bank") }
    @After fun cleanup(){if(::db.isInitialized)db.close();context.deleteDatabase(name)}
    @Test fun organizationIsPersistentAndCannotAlterLedger()=runBlocking {
        val initial=repo.snapshot()
        AccountOrganizationStore.update(repo){it.copy(groups=it.groups+AccountGroup("fixture","Emergency"))}
        AccountOrganizationStore.update(repo){it.assign("bank","fixture")}
        assertTrue(runCatching { AccountOrganizationStore.update(repo){it.archive("fixture",true)} }.isFailure)
        AccountOrganizationStore.update(repo){it.move("fixture",-1)}
        db.close();reopen()
        val after=repo.snapshot();assertEquals(initial.entries,after.entries);assertEquals(initial.accounts,after.accounts)
        assertEquals("fixture",AccountOrganizationStore.read(after).assignments["bank"])
        AccountOrganizationStore.update(repo){it.assign("bank",null).archive("fixture",true)}
        assertTrue(AccountOrganizationStore.read(repo.snapshot()).groups.first { it.id=="fixture" }.archived)
        AccountOrganizationStore.update(repo){it.archive("fixture",false)}
        assertFalse(AccountOrganizationStore.read(repo.snapshot()).groups.first { it.id=="fixture" }.archived)
    }
    @Test fun incomeCategoryPostingAndCorrectionStayBalanced()=runBlocking {
        val id="income-category-fixture"
        IncomeCategories.save(repo,id,"Salary",false)
        val now=Instant.now();repo.postPayment("bank",id,1200,EntryKind.INCOME,"Salary",now,key="salary")
        var state=repo.snapshot();val entry=state.entries.first { it.idempotencyKey=="salary" }
        assertTrue(entry.postings.any { it.accountId=="$id:EGP"&&it.signedMinor==-1200L })
        assertEquals(11200L,state.balance("bank"))
        IncomeCategories.save(repo,id,"Pay",true)
        assertTrue(runCatching { repo.postPayment("bank",id,50,EntryKind.INCOME,"New",now,key="blocked") }.isFailure)
        repo.correctPayment(entry.id,"bank",id,1000,EntryKind.INCOME,"Pay",now,"Fixture correction","correct",emptyList())
        state=repo.snapshot();assertEquals(11000L,state.balance("bank"));IncomeCategories.validate(state)
        val d=now.atZone(state.homeZone()).toLocalDate();val summary=FinancialReports.spendingSummary(state.accounts.map { it.domain() },state.entries,emptyList(),Currency.EGP,ReportScope(d,d),state.homeZone())
        assertEquals(1000L,summary.byIncomeCategory.getValue(id).amount.minor)
        assertEquals(1000L,summary.totals.income.amount.minor)
    }
    @Test fun ledgerPreferencesRejectUnexpectedValuesAndPersist()=runBlocking {
        repo.setting("weekStart","SUNDAY");repo.setting("monthStart","15");repo.setting("startScreen","calendar")
        assertTrue(runCatching { repo.setting("monthStart","32") }.isFailure)
        assertTrue(runCatching { repo.setting("weekStart","invalid") }.isFailure)
        db.close();reopen();val s=repo.snapshot()
        assertEquals(15,s.monthStart());assertEquals(java.time.DayOfWeek.SUNDAY,s.weekStart());assertEquals("calendar",s.setting("startScreen","home"))
    }
    @Test fun portableWalletRetainsGroupsIncomeAndPreferences()=runBlocking {
        val id="income-category-backup"
        IncomeCategories.save(repo,id,"Consulting",false)
        AccountOrganizationStore.update(repo){it.copy(groups=it.groups+AccountGroup("custom-backup","Backup group")).assign("bank","custom-backup")}
        repo.setting("monthStart","28");repo.postPayment("bank",id,700,EntryKind.INCOME,"Consulting",Instant.now(),key="backup-income")
        val before=repo.snapshot();val bytes=repo.exportJson()
        AccountOrganizationStore.update(repo){it.assign("bank",null)};repo.setting("monthStart","1")
        repo.restoreJson(bytes)
        val restored=repo.snapshot();assertEquals(before.accounts,restored.accounts);assertEquals(before.entries,restored.entries)
        assertEquals(AccountOrganizationStore.read(before),AccountOrganizationStore.read(restored));assertEquals(IncomeCategories.read(before),IncomeCategories.read(restored))
        assertEquals(28,restored.monthStart());assertEquals(10700L,restored.balance("bank"))
    }
}
