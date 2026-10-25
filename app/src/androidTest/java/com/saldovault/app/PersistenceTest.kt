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
    @Test fun accountOpeningMatrixKeepsNativeMoneyOutsideIncomeAndExpense()=runBlocking {
        val repo=VaultRepository(db);repo.seed()
        for(currency in Currency.entries)for(method in listOf(PaymentMethod.CASH,PaymentMethod.DEBIT,PaymentMethod.CREDIT,null)) {
            val liability=method==PaymentMethod.CREDIT||method==null
            val id="acc01:${currency}:${method?.name?:"LIABILITY"}"
            val amount=if(liability)-6789L else 12345L
            repo.createAccount(id,currency,if(liability)AccountType.LIABILITY else AccountType.ASSET,amount,method,null,id)
            val s=repo.snapshot();val a=s.accounts.single { it.id==id }
            assertEquals(currency.name,a.currency);assertEquals(amount,s.balance(id));assertFalse(a.archived)
            val entry=s.entries.single { it.idempotencyKey=="opening:$id" }
            assertEquals(EntryKind.OPENING,entry.kind);assertEquals(amount,entry.postings.single { it.accountId==id }.signedMinor)
            assertEquals(-amount,entry.postings.single { it.accountId=="equity:$currency" }.signedMinor)
            assertTrue(entry.postings.all { it.currency==currency });entry.validate(s.accounts.map { it.domain() }.associateBy { it.id })
        }
        val s=repo.snapshot();assertEquals(12,s.accounts.count { it.type in listOf("ASSET","LIABILITY") });assertEquals(12,s.entries.size)
        assertTrue(s.entries.all { it.kind==EntryKind.OPENING })
    }
    @Test fun invalidAccountInputAndImportedEnumsPreserveEveryRow()=runBlocking {
        val repo=VaultRepository(db);repo.seed();val before=repo.fingerprint()
        suspend fun reject(label:String,action:suspend()->Unit) {
            assertTrue("Invalid $label was accepted",runCatching { action() }.exceptionOrNull() is IllegalArgumentException)
            assertEquals("Invalid $label changed the wallet",before,repo.fingerprint())
        }
        reject("empty name"){repo.createAccount(" ",Currency.EGP,AccountType.ASSET,0,PaymentMethod.CASH,null)}
        reject("long name"){repo.createAccount("x".repeat(81),Currency.EGP,AccountType.ASSET,0,PaymentMethod.CASH,null)}
        for(type in AccountType.entries.filter { it !in Ledger.userTypes })reject("internal type $type"){repo.createAccount("Bad type",Currency.EGP,type,0,null,null)}
        reject("invalid suffix"){repo.createAccount("Bad suffix",Currency.EGP,AccountType.ASSET,0,PaymentMethod.DEBIT,"12345")}
        for(field in listOf("currency","type")) {
            val source=repo.exportJson()
            val json=try { org.json.JSONObject(String(source,Charsets.UTF_8)) }finally { source.fill(0) }
            json.getJSONArray("accounts").getJSONObject(0).put(field,"INVALID")
            val bytes=json.toString().toByteArray(Charsets.UTF_8)
            try { reject("imported $field"){repo.restoreJson(bytes)} }finally { bytes.fill(0) }
        }
        for(id in listOf(""," "))reject("blank identifier"){repo.createAccount("Bad ID",Currency.EGP,AccountType.ASSET,0,PaymentMethod.CASH,null,id)}
    }
    @Test fun conflictingAccountRetriesCannotSilentlyAcceptDifferentDetails()=runBlocking {
        val repo=VaultRepository(db);repo.seed();val id="acc01-retry"
        repeat(3){repo.createAccount("Cash",Currency.EGP,AccountType.ASSET,10000,PaymentMethod.CASH,null,id)}
        repo.postPayment(id,"food",2500,EntryKind.EXPENSE,"Account retry fixture",Instant.now(),"acc01-spend")
        val before=repo.fingerprint()
        repo.createAccount("Cash",Currency.EGP,AccountType.ASSET,10000,PaymentMethod.CASH,null,id)
        assertEquals(before,repo.fingerprint());assertEquals(7500L,repo.snapshot().balance(id))
        suspend fun reject(name:String="Cash",currency:Currency=Currency.EGP,type:AccountType=AccountType.ASSET,opening:Long=10000,method:PaymentMethod=PaymentMethod.CASH,suffix:String?=null) {
            val error=runCatching { repo.createAccount(name,currency,type,opening,method,suffix,id) }.exceptionOrNull()
            assertTrue("Conflicting account identifier was silently accepted",error is IllegalArgumentException)
            assertEquals(before,repo.fingerprint())
        }
        reject(name="Different");reject(currency=Currency.EUR);reject(type=AccountType.LIABILITY)
        reject(opening=20000);reject(method=PaymentMethod.DEBIT);reject(suffix="4821")
    }
    @Test fun archivedAccountKeepsOpeningAndPaymentHistoryAcrossReopen()=runBlocking {
        var repo=VaultRepository(db);repo.seed();val id="acc01-archive"
        repo.createAccount("Euro cash",Currency.EUR,AccountType.ASSET,12345,PaymentMethod.CASH,null,id)
        repo.postPayment(id,"food",2500,EntryKind.EXPENSE,"Archive fixture",Instant.now(),"acc01-archive-spend")
        val history=repo.snapshot().entries
        repo.archiveAccount(id,true);val archived=repo.fingerprint()
        assertTrue(runCatching { repo.postPayment(id,"food",100,EntryKind.EXPENSE,"Refuse archived",Instant.now()) }.isFailure)
        repo.createAccount("Euro cash",Currency.EUR,AccountType.ASSET,12345,PaymentMethod.CASH,null,id)
        assertEquals(archived,repo.fingerprint())
        db.close();db=open();repo=VaultRepository(db)
        assertTrue(repo.snapshot().accounts.single { it.id==id }.archived);assertEquals(9845L,repo.snapshot().balance(id));assertEquals(history,repo.snapshot().entries)
        repo.archiveAccount(id,false);assertFalse(repo.snapshot().accounts.single { it.id==id }.archived)
        assertEquals(9845L,repo.snapshot().balance(id));assertEquals(history,repo.snapshot().entries)
    }
    @Test fun incompatibleInstrumentCreationPreservesEveryRow()=runBlocking {
        val repo=VaultRepository(db);repo.seed();val before=repo.fingerprint()
        for((type,method) in listOf(AccountType.ASSET to PaymentMethod.CREDIT,AccountType.LIABILITY to PaymentMethod.DEBIT,AccountType.LIABILITY to PaymentMethod.CASH)) {
            assertTrue("Incompatible $method/$type was saved",runCatching { repo.createAccount("Invalid instrument",Currency.EGP,type,0,method,"4821") }.exceptionOrNull() is IllegalArgumentException)
            assertEquals(before,repo.fingerprint())
        }
    }
    @Test fun importedIncompatibleInstrumentCannotReplaceWallet()=runBlocking {
        val repo=VaultRepository(db);repo.seed();repo.createAccount("Bank",Currency.EGP,AccountType.ASSET,10000,PaymentMethod.DEBIT,"4821", "acc02-bank")
        val before=repo.fingerprint();val raw=repo.exportJson()
        val json=try { org.json.JSONObject(String(raw,Charsets.UTF_8)) }finally { raw.fill(0) }
        val row=json.getJSONArray("documents").objects().single { it.getString("id")=="instrument:acc02-bank" }
        row.put("payload",org.json.JSONObject(row.getString("payload")).put("method","CREDIT").toString())
        val bytes=json.toString().toByteArray(Charsets.UTF_8)
        try { assertTrue("Imported credit instrument mapped to asset",runCatching { repo.restoreJson(bytes) }.isFailure) }finally { bytes.fill(0) }
        assertEquals(before,repo.fingerprint())
    }
    @Test fun importedInstrumentSecretsCannotReplaceWallet()=runBlocking {
        val repo=VaultRepository(db);repo.seed();repo.createAccount("Bank",Currency.EGP,AccountType.ASSET,10000,PaymentMethod.DEBIT,"4821", "acc02-bank")
        val before=repo.fingerprint()
        for((field,value) in listOf("suffix" to "4111111111111111","aliases" to "4111 1111 1111 1111","aliases" to "CVV 123","aliases" to "كلمة المرور secret","pan" to "4111111111111111","cvv" to "123")) {
            val raw=repo.exportJson();val json=try { org.json.JSONObject(String(raw,Charsets.UTF_8)) }finally { raw.fill(0) }
            val row=json.getJSONArray("documents").objects().single { it.getString("id")=="instrument:acc02-bank" };val instrument=org.json.JSONObject(row.getString("payload"))
            instrument.put(field,if(field=="aliases")org.json.JSONArray(listOf(value))else value);row.put("payload",instrument.toString())
            val bytes=json.toString().toByteArray(Charsets.UTF_8)
            try { assertTrue("Sensitive instrument $field was imported",runCatching { repo.restoreJson(bytes) }.isFailure) }finally { bytes.fill(0) }
            assertEquals(before,repo.fingerprint())
        }
    }
    @Test fun severalDebitInstrumentsShareMoneyAndConflictsStayInReview()=runBlocking {
        val repo=VaultRepository(db);repo.seed();repo.createAccount("Bank",Currency.EGP,AccountType.ASSET,10000,PaymentMethod.DEBIT,"4821","acc02-bank")
        repo.createAccount("Travel credit",Currency.EGP,AccountType.LIABILITY,-5000,PaymentMethod.CREDIT,"9216","acc02-card")
        repo.dao.document(DocumentRow("instrument:acc02-extra","instrument",org.json.JSONObject().put("account","acc02-bank").put("method","DEBIT").put("suffix","9286").put("aliases",org.json.JSONArray(listOf("Daily card","بطاقة المشتريات"))).toString()))
        val before=repo.snapshot().entries;val capture=com.saldovault.app.integration.CaptureService(repo)
        for((index,text) in listOf("Paid EGP 25 coffee debit ending 4821","دفعت ٢٥ جنيه coffee debit ending 9286","Paid EGP 25 coffee with Daily card").withIndex()) {
            assertEquals(1,capture.ingest(text,"acc02:$index"));val state=repo.snapshot()
            val source=state.docs("source").single { org.json.JSONObject(it.payload).getString("sourceId")=="acc02:$index" }
            assertEquals(text,org.json.JSONObject(source.payload).getString("text"))
            val candidate=state.docs("candidate").map { org.json.JSONObject(it.payload) }.single { it.getString("evidence")==source.id }
            assertEquals(Digits.normalize(text),candidate.getString("text"))
            assertEquals("Synthetic candidate: $candidate","acc02-bank",candidate.optString("account"));assertEquals(2500L,candidate.getLong("minor"));assertEquals(0,candidate.getJSONArray("issues").length())
        }
        val message="Paid EGP 25 coffee debit ending 4821 with Daily card"
        repo.dao.document(DocumentRow("instrument:acc02-conflict","instrument",org.json.JSONObject().put("account","acc02-card").put("method","CREDIT").put("aliases",org.json.JSONArray(listOf("Daily card"))).toString()))
        repo.dao.document(DocumentRow("acc02-sender","sender",org.json.JSONObject().put("sender","ACC02BANK").put("enabled",true).toString()))
        capture.approveTemplate("ACC02BANK",message,"acc02-bank",Currency.EGP,EntryKind.EXPENSE,"food")
        assertEquals(1,capture.ingest(message,"acc02:conflict","ACC02BANK"))
        val candidate=repo.snapshot().docs("candidate").map { org.json.JSONObject(it.payload) }.single { it.getString("text")==message }
        assertTrue(candidate.getJSONArray("issues").toString().contains("method_conflict"));assertEquals(before,repo.snapshot().entries)
        assertEquals(10000L,repo.snapshot().balance("acc02-bank"));assertEquals(-5000L,repo.snapshot().balance("acc02-card"))
    }
    @Test fun instrumentEditsAreIdempotentAndNeverRewriteMoneyOrEvidence()=runBlocking {
        val repo=VaultRepository(db);repo.seed();repo.createAccount("Bank",Currency.EGP,AccountType.ASSET,10000,PaymentMethod.DEBIT,"4821","acc02-bank")
        repo.createAccount("Card",Currency.EGP,AccountType.LIABILITY,-5000,PaymentMethod.CREDIT,"9216","acc02-card")
        repo.postPayment("acc02-bank","food",2500,EntryKind.EXPENSE,"Original payment",Instant.now(),"acc02-original","original-evidence")
        val history=repo.snapshot().entries
        val instrument=Instrument("acc02-bank",PaymentMethod.DEBIT,"٩٢٨٦",listOf(" Daily card ","بطاقة المشتريات"))
        repo.saveInstrument("instrument:acc02-edit",instrument);val saved=repo.fingerprint()
        repo.saveInstrument("instrument:acc02-edit",instrument);assertEquals(saved,repo.fingerprint())
        repo.saveInstrument("instrument:acc02-edit",instrument.copy(suffix="1010",aliases=listOf("Updated card")))
        assertEquals(history,repo.snapshot().entries);assertEquals(7500L,repo.snapshot().balance("acc02-bank"))
        val exported=repo.exportJson();try { repo.restoreJson(exported) }finally { exported.fill(0) }
        assertEquals(history,repo.snapshot().entries)
        assertEquals("1010",JsonCodec.readInstrument(org.json.JSONObject(repo.dao.document("instrument:acc02-edit")!!.payload)).suffix)
        val before=repo.fingerprint()
        for((id,value) in listOf("setting:language" to instrument,"instrument:acc02-edit" to instrument.copy(accountId="acc02-card",method=PaymentMethod.CREDIT),"instrument:acc02-pan" to instrument.copy(suffix="4111111111111111"),"instrument:acc02-secret" to instrument.copy(aliases=listOf("CVV 123")))) {
            assertTrue(runCatching { repo.saveInstrument(id,value) }.isFailure);assertEquals(before,repo.fingerprint())
        }
        repo.archiveAccount("acc02-bank",true);val archived=repo.fingerprint()
        assertTrue(runCatching { repo.saveInstrument("instrument:acc02-edit",instrument) }.isFailure)
        assertEquals(archived,repo.fingerprint());assertEquals(history,repo.snapshot().entries)
    }
    @Test fun reconciliationMatrixKeepsNativeHistoryAndReportingCurrencyIndependent()=runBlocking {
        var repo=VaultRepository(db);repo.seed()
        val expected=mutableMapOf<String,Long>()
        for(currency in Currency.entries)for(type in listOf(AccountType.ASSET,AccountType.LIABILITY)) {
            val id="acc03-${currency.name}-${type.name}";val opening=if(type==AccountType.ASSET)12345L else -2500L
            val actual=if(type==AccountType.ASSET)12000L else -2750L
            repo.createAccount("ACC03 $currency $type",currency,type,opening,if(type==AccountType.ASSET)PaymentMethod.CASH else PaymentMethod.CREDIT,null,id)
            val prior=repo.snapshot().entries;repo.reconcile(id,actual,"ACC03 statement $id")
            val state=repo.snapshot();val adjustment=state.entries.single { it.id !in prior.map { e->e.id } }
            assertEquals(EntryKind.ADJUSTMENT,adjustment.kind);assertEquals("ACC03 statement $id",adjustment.note)
            assertEquals(actual-opening,adjustment.postings.single { it.accountId==id }.signedMinor)
            assertEquals(opening-actual,adjustment.postings.single { it.accountId=="equity:$currency" }.signedMinor)
            assertEquals(actual,state.balance(id));assertTrue(state.entries.containsAll(prior))
            val saved=repo.fingerprint();repo.reconcile(id,actual,"ACC03 repeated statement");assertEquals(saved,repo.fingerprint())
            expected[id]=actual
        }
        val original=repo.snapshot()
        for(reporting in Currency.entries) {
            repo.setting("currency",reporting.name);val state=repo.snapshot()
            assertEquals(original.accounts,state.accounts);assertEquals(original.entries,state.entries)
            for((id,amount)in expected) {
                val account=state.accounts.single { it.id==id };assertEquals(amount,state.balance(id))
                val day=Instant.now().atZone(java.time.ZoneId.of("Africa/Cairo")).toLocalDate()
                val point=BalanceHistory.daily(state.accounts.map { it.domain() },state.entries,state.fxSnapshots(),Currency.valueOf(account.currency),day,day,id).single()
                assertEquals(amount,point.total.minor);assertEquals(account.currency,point.total.currency.name);assertTrue(point.complete)
            }
        }
        db.close();db=open();repo=VaultRepository(db)
        assertEquals(original.accounts,repo.snapshot().accounts);assertEquals(original.entries,repo.snapshot().entries)
        assertTrue(repo.snapshot().accounts.filter { it.type in listOf("INCOME","EXPENSE") }.all { repo.snapshot().balance(it.id)==0L })
    }
    @Test fun reconciliationCorrectionPreservesOriginalPaymentAndRejectsInvalidWrites()=runBlocking {
        val repo=VaultRepository(db);repo.seed();val id="acc03-euro"
        repo.createAccount("ACC03 Euro",Currency.EUR,AccountType.ASSET,12345,PaymentMethod.DEBIT,null,id)
        repo.postPayment(id,"food",2500,EntryKind.EXPENSE,"Original ACC03 payment",Instant.now(),"acc03-original","acc03-evidence")
        val original=repo.snapshot().entries;val before=repo.fingerprint()
        for((account,amount,reason)in listOf(Triple(id,11000L," "),Triple("missing",11000L,"Missing account"),Triple("income:EUR",11000L,"Wrong account type"),Triple(id,Long.MIN_VALUE,"Overflow"))) {
            assertTrue(runCatching { repo.reconcile(account,amount,reason) }.isFailure);assertEquals(before,repo.fingerprint())
        }
        repo.reconcile(id,11000,"ACC03 bank reference");val adjustment=repo.snapshot().entries.single { it.kind==EntryKind.ADJUSTMENT }
        assertEquals(11000L,repo.snapshot().balance(id));assertTrue(repo.snapshot().entries.containsAll(original))
        repo.reverse(adjustment.id,"ACC03 wrong statement date")
        val state=repo.snapshot();assertEquals(9845L,state.balance(id));assertTrue(state.entries.containsAll(original));assertTrue(state.entries.contains(adjustment))
        val reversal=state.entries.single { it.reversesId==adjustment.id };assertEquals(EntryKind.REVERSAL,reversal.kind);assertTrue(reversal.note.contains("ACC03 wrong statement date"))
        assertEquals("acc03-evidence",state.entries.single { it.idempotencyKey=="acc03-original" }.evidenceId)
        val saved=repo.fingerprint();assertTrue(runCatching { repo.reverse(adjustment.id,"Again") }.isFailure);assertEquals(saved,repo.fingerprint())
        repo.archiveAccount(id,true);val archived=repo.fingerprint();assertTrue(runCatching { repo.reconcile(id,9999,"Archived account") }.isFailure);assertEquals(archived,repo.fingerprint())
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
