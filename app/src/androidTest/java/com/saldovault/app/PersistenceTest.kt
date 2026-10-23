package com.saldovault.app

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.security.SecureRandom
import java.time.Instant
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PersistenceTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="test-vault-${UUID.randomUUID()}.db"
    private val secret=ByteArray(32).also(SecureRandom()::nextBytes)
    private lateinit var db:VaultDatabase
    private fun open():VaultDatabase { System.loadLibrary("sqlcipher");return Room.databaseBuilder(context,VaultDatabase::class.java,name).openHelperFactory(SupportOpenHelperFactory(secret.copyOf())).build() }
    @Before fun setup() { db=open() }
    @After fun cleanup() { db.close();context.deleteDatabase(name);secret.fill(0) }
    @Test fun productionLedgerRequestsDurableCommits()=runBlocking {
        repeat(2) { attempt->
            val database=if(attempt==0)(context.applicationContext as VaultApp).repository.db else VaultDatabase.open(context)
            try { database.withTransaction {
                // A read can use another pooled connection; durability belongs to the transaction writer.
                val ledger=database.openHelper.writableDatabase
                val journal=ledger.query("PRAGMA journal_mode").use { check(it.moveToFirst());it.getString(0) }
                val sync=ledger.query("PRAGMA synchronous").use { check(it.moveToFirst());it.getInt(0) }
                println("Production SQLCipher open=$attempt writer journal=$journal synchronous=$sync")
                assertTrue("Committed money must request durable sync, journal=$journal synchronous=$sync",sync>=2)
            } }finally { if(attempt>0)database.close() }
        }
    }
    @Test fun nativeEuroSurvivesDatabaseRestart()=runBlocking {
        var repo=VaultRepository(db);repo.seed();repo.createAccount("Euro bank",Currency.EUR,AccountType.ASSET,100000,PaymentMethod.DEBIT,"4821")
        val id=repo.snapshot().userAccountId();repo.postPayment(id,"food",25000,EntryKind.EXPENSE,"Dinner",Instant.now(),"test-dinner")
        assertEquals(75000L,repo.snapshot().balance(id));db.close();db=open();repo=VaultRepository(db);assertEquals(75000L,repo.snapshot().balance(id));assertEquals("EUR",repo.snapshot().accounts.first { it.id==id }.currency)
    }
    @Test fun repeatedPostingKeyDoesNotDuplicateBalance()=runBlocking {
        val repo=VaultRepository(db);repo.seed();repo.createAccount("Cash",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.CASH,null);val id=repo.snapshot().userAccountId()
        repeat(3){repo.postPayment(id,"food",10000,EntryKind.EXPENSE,"Lunch",Instant.now(),"same-event")};assertEquals(90000L,repo.snapshot().balance(id));assertEquals(1,repo.snapshot().entries.count { it.idempotencyKey=="same-event" })
    }
    @Test fun restoreValidatesBeforeReplacingExistingRecords()=runBlocking {
        val repo=VaultRepository(db);repo.seed();repo.createAccount("Cash",Currency.EGP,AccountType.ASSET,12345,PaymentMethod.CASH,null);val before=repo.exportJson()
        runCatching { repo.restoreJson("{\"schema\":999}".toByteArray()) }.onSuccess { fail("Invalid restore accepted") };assertEquals(12345L,repo.snapshot().balance(repo.snapshot().userAccountId()));repo.restoreJson(before);assertEquals(12345L,repo.snapshot().balance(repo.snapshot().userAccountId()))
    }
    @Test fun databaseFileDoesNotExposePlaintext()=runBlocking {
        val repo=VaultRepository(db);repo.seed();repo.createAccount("PRIVATE_FINANCIAL_ACCOUNT",Currency.EGP,AccountType.ASSET,999,PaymentMethod.CASH,null);db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
        val bytes=context.getDatabasePath(name).readBytes();assertFalse(String(bytes,Charsets.ISO_8859_1).contains("PRIVATE_FINANCIAL_ACCOUNT"));assertFalse(String(bytes.take(16).toByteArray()).startsWith("SQLite format"))
    }
    @Test fun encryptedBackupRestoresAcrossDifferentDatabaseKeys()=runBlocking {
        val repo=VaultRepository(db);repo.seed();repo.createAccount("Euro savings",Currency.EUR,AccountType.ASSET,123456,PaymentMethod.DEBIT,"4821")
        val secret="synthetic recovery phrase".toCharArray();val bytes=BackupCrypto.encrypt(repo.exportJson(),secret)
        val secondName="restore-${UUID.randomUUID()}.db";val newKey=ByteArray(32).also(SecureRandom()::nextBytes)
        val second=Room.databaseBuilder(context,VaultDatabase::class.java,secondName).openHelperFactory(SupportOpenHelperFactory(newKey)).build()
        try { val target=VaultRepository(second);target.restoreJson(BackupCrypto.decrypt(bytes,secret));val restored=target.snapshot();assertEquals(123456L,restored.balance(restored.userAccountId()));assertEquals("EUR",restored.accounts.first { it.id==restored.userAccountId() }.currency) }finally{second.close();context.deleteDatabase(secondName);secret.fill('\u0000')}
    }
    @Test fun malformedCategoryBackupRollsBackBeforeDeletingLedger()=runBlocking {
        val repo=VaultRepository(db);repo.seed();repo.createAccount("Cash",Currency.EGP,AccountType.ASSET,98765,PaymentMethod.CASH,null)
        val backup=org.json.JSONObject(String(repo.exportJson()));val docs=backup.getJSONArray("documents");for(i in 0 until docs.length()){val row=docs.getJSONObject(i);if(row.getString("kind")=="category"){val p=org.json.JSONObject(row.getString("payload"));p.put("accent","not-a-color");row.put("payload",p.toString());break}}
        assertTrue(runCatching { repo.restoreJson(backup.toString().toByteArray()) }.isFailure);assertEquals(98765L,repo.snapshot().balance(repo.snapshot().userAccountId()))
    }
    @Test fun splitAndReversalRetainBalancedAuditTrail()=runBlocking {
        val repo=VaultRepository(db);repo.seed();repo.createAccount("Cash",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.CASH,null);val id=repo.snapshot().userAccountId()
        repo.split(id,listOf("food" to 10000L,"transport" to 15000L),"Two categories",Instant.now(),"split-1");assertEquals(75000L,repo.snapshot().balance(id))
        val entry=repo.snapshot().entries.first { it.idempotencyKey=="split-1" };repo.reverse(entry.id,"Entered twice");assertEquals(100000L,repo.snapshot().balance(id));assertTrue(runCatching{repo.reverse(entry.id,"Again")}.isFailure);assertEquals(1,repo.snapshot().entries.count { it.reversesId==entry.id })
    }
    @Test fun trustedSmsTemplatePostsOnceAndFlagsPossibleEconomicDuplicates()=runBlocking {
        val repo=VaultRepository(db);repo.seed();repo.createAccount("Bank",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.DEBIT,"4821");val id=repo.snapshot().userAccountId()
        repo.dao.document(DocumentRow("sender:test","sender",org.json.JSONObject().put("sender","MYBANK").put("enabled",true).toString()))
        val capture=com.saldovault.app.integration.CaptureService(repo);val text="Paid EGP 250 with debit card ending 4821 at Merchant"
        capture.approveTemplate("MYBANK",text,id,Currency.EGP,EntryKind.EXPENSE,"food");val at=Instant.now()
        capture.ingest(text,"sms:one","MYBANK",occurredAt=at);capture.ingest(text,"sms:one","MYBANK",occurredAt=at)
        assertEquals(75000L,repo.snapshot().balance(id));assertTrue(repo.snapshot().docs("candidate").isEmpty())
        capture.ingest(text,"sms:second","MYBANK",occurredAt=at.plusSeconds(20));assertEquals(75000L,repo.snapshot().balance(id));assertEquals(1,repo.snapshot().docs("candidate").size)
        capture.ingest(text,"sms:spoof","OTHERBANK",occurredAt=at.plusSeconds(30));assertEquals(75000L,repo.snapshot().balance(id))
    }
    @Test fun mortgagePrincipalReducesDebtAndCorrectionReopensInstallment()=runBlocking {
        val repo=VaultRepository(db);repo.seed();repo.createAccount("Bank",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.DEBIT,"4821");repo.createAccount("Mortgage",Currency.EGP,AccountType.LIABILITY,-500000,PaymentMethod.CREDIT,null)
        val bank=repo.snapshot().accounts.first { it.name=="Bank" }.id;val loan=repo.snapshot().accounts.first { it.name=="Mortgage" }.id
        val service=com.saldovault.app.integration.PlanningService(repo);val rule=Recurrence("mortgage-test",java.time.LocalDate.now(java.time.ZoneId.of("Africa/Cairo")))
        service.create("Home",bank,"housing",20000,rule,loanAccount=loan);val occurrence=repo.snapshot().docs("occurrence").minBy { org.json.JSONObject(it.payload).getLong("dueAt") }.id
        service.settle(occurrence,"payment-1",10000,2000,500,Instant.now());service.settle(occurrence,"payment-1",10000,2000,500,Instant.now())
        assertEquals(87500L,repo.snapshot().balance(bank));assertEquals(-490000L,repo.snapshot().balance(loan));assertEquals(2500L,repo.snapshot().entries.flatMap { it.postings }.filter { it.accountId=="interest:EGP" }.sumOf { it.signedMinor })
        service.voidPayment(occurrence,"payment-1","Wrong statement entry");service.voidPayment(occurrence,"payment-1","Retry")
        assertEquals(100000L,repo.snapshot().balance(bank));assertEquals(-500000L,repo.snapshot().balance(loan));val row=repo.dao.document(occurrence)!!;assertEquals(20000L,com.saldovault.app.integration.PlanCodec.installment(row.id,org.json.JSONObject(row.payload)).remaining());assertTrue(runCatching { service.settle(occurrence,"payment-1",10000,0,0,Instant.now()) }.isFailure)
    }
    @Test fun providerRevisionDoesNotRewriteHistoricalRate()=runBlocking {
        val repo=VaultRepository(db);repo.seed();repo.createAccount("Euro bank",Currency.EUR,AccountType.ASSET,100000,PaymentMethod.DEBIT,"4821");val id=repo.snapshot().userAccountId();val now=Instant.now()
        val first=FxSnapshot("rate:same-date","fixture",now,now,null,mapOf(Currency.USD to java.math.BigDecimal.ONE,Currency.EUR to java.math.BigDecimal.ONE,Currency.EGP to java.math.BigDecimal("50")))
        repo.saveFx(first);repo.postPayment(id,"food",10000,EntryKind.EXPENSE,"Meal",now,"fx-locked");repo.saveFx(first.copy(fetchedAt=now.plusSeconds(2),perUsd=first.perUsd+(Currency.EGP to java.math.BigDecimal("55"))))
        val s=repo.snapshot();assertEquals(2,s.fxSnapshots().size);val e=s.entries.first { it.idempotencyKey=="fx-locked" };assertEquals(first.id,e.fxSnapshotId);assertEquals(500000L,s.fxSnapshots().first { it.id==e.fxSnapshotId }.convert(Money(10000,Currency.EUR),Currency.EGP).minor);assertEquals(550000L,s.latestFx()!!.convert(Money(10000,Currency.EUR),Currency.EGP).minor)
    }
    @Test fun repeatedAccountSaveKeepsOneOpeningBalance()=runBlocking {
        val repo=VaultRepository(db);repo.seed();repeat(3){repo.createAccount("Cash",Currency.EGP,AccountType.ASSET,1000,PaymentMethod.CASH,null,"stable-account-id")};assertEquals(1,repo.snapshot().accounts.count { it.type=="ASSET" });assertEquals(1000L,repo.snapshot().balance("stable-account-id"))
    }
    @Test fun growingDiaryReplacesProvisionalDraftWithoutPostingMoney()=runBlocking {
        val repo=VaultRepository(db);repo.seed();repo.createAccount("Cash",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.CASH,null);val capture=com.saldovault.app.integration.CaptureService(repo)
        capture.ingest("I paid 50 EGP cash for coffee","voice:test",replaceDraft=true,provisional=true)
        capture.ingest("I paid 150 EGP cash for coffee","voice:test",replaceDraft=true,provisional=false)
        val s=repo.snapshot();assertEquals(1,s.docs("candidate").size);val candidate=org.json.JSONObject(s.docs("candidate").single().payload);assertEquals(15000L,candidate.getLong("minor"));assertFalse(candidate.getBoolean("provisional"));assertEquals(100000L,s.balance(s.userAccountId()))
    }
    private fun VaultState.userAccountId()=accounts.first { it.type=="ASSET" }.id
    @Test fun failedBackupRestoreWipesPasswordAndKeepsLedger()=runBlocking {
        val repo=VaultRepository(db);repo.seed();repo.createAccount("Cash",Currency.EGP,AccountType.ASSET,12345,PaymentMethod.CASH,null)
        val encrypted=BackupCrypto.encrypt(repo.exportJson(),"synthetic correct recovery phrase".toCharArray());val wrong="synthetic wrong recovery phrase".toCharArray()
        assertTrue(runCatching { com.saldovault.app.integration.DriveBackup(repo).restore(encrypted,wrong) }.isFailure)
        assertTrue(wrong.all { it=='\u0000' });assertEquals(12345L,repo.snapshot().balance(repo.snapshot().userAccountId()))
    }
}
