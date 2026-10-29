package com.saldovault.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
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
    @Test fun categoryIdentityCollisionsRollBackEveryRow()=runBlocking {
        val food=repo.snapshot().categoryRows().single { it.id=="food" }
        val payload=repo.dao.document("food")!!.payload
        for((id,kind,data)in listOf(Triple("setting:language","setting","{\"retained\":true}"),Triple("categoryRevision:food:1","categoryRevision",payload),Triple("categoryRevision:food:1","category",JSONObject(payload).put("en","History collision").put("ar","تعارض التاريخ").toString()))) {
            repo.dao.document(DocumentRow(id,kind,data))
            val before=repo.fingerprint()
            val candidate=if(id.startsWith("setting:"))food.copy(id=id,english="Collision",arabic="تعارض")else food.copy(notes="Revision")
            assertTrue("Refuse overwriting $id",runCatching { repo.saveCategory(candidate) }.isFailure)
            assertEquals(before,repo.fingerprint())
            repo.dao.deleteDocument(id)
        }
        val asset=CategoryAssets.prepare(InstrumentationRegistry.getInstrumentation().context.assets.open("qa-category-blue.png").use { it.readBytes() })
        repo.dao.document(DocumentRow(asset.id,"source","retained source"))
        val before=repo.fingerprint()
        assertTrue(runCatching { repo.saveCategory(food.copy(icon=asset.id),asset) }.isFailure)
        assertEquals(before,repo.fingerprint())
        assertTrue(runCatching { repo.saveCategory(food.copy(id="income",english="Reserved",arabic="محجوز")) }.isFailure)
        assertEquals(before,repo.fingerprint())
    }
    @Test fun categoryTreeRevisionsAndHistorySurviveFreshKeyRestore()=runBlocking {
        val parent=Category("parent","Trips","رحلات","lucide:plane","#12AB34",listOf("holiday","عطلة"))
        val child=Category("child","Train trips","رحلات القطار","🚆","#12AB34",listOf("rail","سكة حديد"),parent.id,"Keep the original note")
        repo.saveCategory(parent);repo.saveCategory(child)
        repo.postPayment("bank",child.id,1234,EntryKind.EXPENSE,"Original journey",Instant.now(),"category-history")
        val original=repo.snapshot().entries
        val before=repo.fingerprint()
        for(invalid in listOf(parent.copy(parentId=child.id),child.copy(parentId="absent"),child.copy(english=" "))) {
            assertTrue(runCatching { repo.saveCategory(invalid) }.isFailure);assertEquals(before,repo.fingerprint())
        }
        repo.saveCategory(parent.copy(english="Travel",arabic="سفر"))
        repo.saveCategory(child.copy(english="Rail travel",notes="Changed note"))
        repo.archiveCategory(child.id,true)
        assertEquals(original,repo.snapshot().entries)
        val categoryHistory=repo.snapshot().documents.filter { it.kind in listOf("category","categoryRevision") }
        val archive=repo.exportJson();val secondName="categories-${UUID.randomUUID()}.db"
        val second=Room.databaseBuilder(context,VaultDatabase::class.java,secondName).openHelperFactory(SupportOpenHelperFactory(ByteArray(32){71})).build()
        try {
            val restored=VaultRepository(second);restored.restoreJson(archive);val s=restored.snapshot()
            assertEquals(original,s.entries);assertEquals(98766L,s.balance("bank"))
            assertEquals(categoryHistory.toSet(),s.documents.filter { it.kind in listOf("category","categoryRevision") }.toSet())
            val saved=s.categoryRows().single { it.id==child.id }
            assertEquals(parent.id,saved.parentId);assertEquals(child.aliases,saved.aliases);assertEquals("Changed note",saved.notes);assertNotNull(saved.archivedAt)
            assertEquals(3,saved.revision);assertEquals(3,s.docs("categoryRevision").size)
            val today=original.single { it.idempotencyKey=="category-history" }.occurredAt.atZone(s.homeZone()).toLocalDate()
            assertEquals(1234L,FinancialReports.total(s.accounts.map { it.domain() },s.entries,emptyList(),AccountType.EXPENSE,Currency.EGP,ReportScope(today,today,categoryId=child.id),s.homeZone()).amount.minor)
            val unchanged=restored.fingerprint()
            assertTrue(runCatching { restored.postPayment("bank",child.id,1,EntryKind.EXPENSE,"Refused",Instant.now()) }.isFailure)
            assertEquals(unchanged,restored.fingerprint());restored.archiveCategory(child.id,false)
            assertEquals(original,restored.snapshot().entries);assertNull(restored.snapshot().categoryRows().single { it.id==child.id }.archivedAt)
        }finally { second.close();context.deleteDatabase(secondName) }
    }
    @Test fun wrongCurrencyCategoryBackupLeavesEveryRowUnchanged()=runBlocking {
        val original=repo.snapshot()
        assertTrue(original.entries.none { entry->entry.postings.any { it.accountId=="food:EUR" } })
        val before=repo.fingerprint()
        val backup=JSONObject(String(repo.exportJson(),Charsets.UTF_8))
        val account=backup.getJSONArray("accounts").objects().single { it.getString("id")=="food:EUR" }
        assertEquals("EXPENSE",account.getString("type"));assertEquals("EUR",account.getString("currency"))
        account.put("currency","USD")
        assertTrue("Reject the wrong currency on unused food:EUR",runCatching { repo.restoreJson(backup.toString().toByteArray(Charsets.UTF_8),before) }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(before,repo.fingerprint())
    }
    @Test fun otherMetadataWritersCannotReplaceCategoriesOrTheirHistory()=runBlocking {
        val food=repo.snapshot().categoryRows().single { it.id=="food" }
        repo.saveCategory(food.copy(notes="Retained revision"))
        for(id in listOf("food","categoryRevision:food:1")) {
            val before=repo.fingerprint()
            assertTrue("A goal must not replace $id",runCatching { SavingsPlans(repo).goal(id,"Conflicting goal",Money(100,Currency.EGP),0,"bank") }.isFailure)
            assertEquals(before,repo.fingerprint())
        }
        repo.saveCategory(food.copy(id="setting:language",english="Settings collision",arabic="تعارض الإعدادات"))
        val before=repo.fingerprint()
        assertTrue("A setting must not replace a category",runCatching { repo.setting("language","ar") }.isFailure)
        assertEquals(before,repo.fingerprint())
        val row=DocumentRow("same-kind","setting","first")
        repo.dao.document(row);repo.dao.document(row.copy(payload="second"))
        assertEquals("second",repo.dao.document(row.id)!!.payload)
    }
    @Test fun arabicZoneLabelsResolvePlatformAliases() {
        assertEquals("سيدني",timeZoneLabel(ZoneId.of("Australia/ACT"),true))
        assertEquals("لندن",timeZoneLabel(ZoneId.of("Europe/Belfast"),true))
    }
    @Test fun homeZoneChangesCalendarTotalsWithoutRewritingMoney()=runBlocking {
        repo.postPayment("bank","food",2500,EntryKind.EXPENSE,"Boundary meal",Instant.parse("2025-06-30T22:30:00Z"),"zone-boundary")
        val before=repo.snapshot()
        for((zone,day) in listOf("UTC" to "2025-06-30","Africa/Cairo" to "2025-07-01")) {
            repo.setting("homeTimezone",zone);val s=repo.snapshot();val date=LocalDate.parse(day)
            val total=FinancialReports.total(s.accounts.map { it.domain() },s.entries,emptyList(),AccountType.EXPENSE,Currency.EGP,ReportScope(date,date),s.homeZone())
            assertTrue(total.complete);assertEquals(2500L,total.amount.minor)
            assertEquals(before.accounts,s.accounts);assertEquals(before.entries.sortedBy { it.id },s.entries.sortedBy { it.id });assertEquals(97500L,s.balance("bank"))
        }
        val archive=repo.exportJson();repo.restoreJson(archive,repo.fingerprint())
        assertEquals(ZoneId.of("Africa/Cairo"),repo.snapshot().homeZone())
        assertEquals(before.entries.sortedBy { it.id },repo.snapshot().entries.sortedBy { it.id })
    }
    @Test fun invalidZonesRejectSettingsAndRestoreBeforeChangingWallet()=runBlocking {
        repo.setting("homeTimezone","UTC");val before=repo.fingerprint()
        for(key in listOf("homeTimezone","backupZone")) {
            assertTrue(runCatching { repo.setting(key,"Not/AZone") }.isFailure);assertEquals(before,repo.fingerprint())
            val bytes=repo.exportJson();val archive=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) }
            val documents=archive.getJSONArray("documents")
            val prior=documents.objects().firstOrNull { it.getString("id")=="setting:$key" }
            if(prior==null)documents.put(JSONObject().put("id","setting:$key").put("kind","setting").put("payload","Not/AZone").put("updatedAt",0L))else prior.put("payload","Not/AZone")
            assertTrue(runCatching { repo.restoreJson(archive.toString().toByteArray(Charsets.UTF_8),before) }.exceptionOrNull() is DateTimeException)
            assertEquals(before,repo.fingerprint())
        }
    }
    @Test fun knownZeroStatementKeepsDebtAndOriginalMoneyUnchanged()=runBlocking {
        val before=repo.snapshot();val day=LocalDate.now(ZoneId.of("Africa/Cairo"));val service=CardStatements(repo)
        service.save("known-zero","card",day.minusDays(5),day.plusDays(10),0,null)
        val s=repo.snapshot();val j=JSONObject(repo.dao.document("known-zero")!!.payload)
        assertEquals(0L,j.getLong("total"));assertTrue(j.isNull("minimum"));assertEquals(0L,CardStatements.paid(s,j));CardStatements.validate(s)
        assertEquals(before.accounts,s.accounts);assertEquals(before.entries.sortedBy { it.id },s.entries.sortedBy { it.id });assertEquals(-30000L,s.balance("card"));assertEquals(100000L,s.balance("bank"))
        val archive=repo.exportJson();repo.restoreJson(archive,repo.fingerprint());assertEquals(0L,JSONObject(repo.dao.document("known-zero")!!.payload).getLong("total"));assertEquals(before.entries.sortedBy { it.id },repo.snapshot().entries.sortedBy { it.id })
    }
    @Test fun statementDatesAndWorkerSyncCannotInventDebtOrRepayment()=runBlocking {
        val before=repo.snapshot();val day=LocalDate.now(ZoneId.of("Africa/Cairo"));val service=CardStatements(repo)
        service.configure("card",CardCycle(31,15,100000))
        for(offset in listOf(-1L,0L,1L))service.save("due:$offset","card",day.minusDays(5),day.plusDays(offset),20000,null)
        for(offset in listOf(-2L,0L,2L,40L))PlanningService(repo).sync(day.plusDays(offset).atStartOfDay(ZoneId.of("Africa/Cairo")).toInstant())
        val s=repo.snapshot();assertEquals(3,s.docs("statement").size)
        s.docs("statement").forEach { val j=JSONObject(it.payload);assertEquals(20000L,j.getLong("total"));assertEquals(0L,CardStatements.paid(s,j));assertTrue(j.isNull("minimum")) }
        assertEquals(before.accounts,s.accounts);assertEquals(before.entries.sortedBy { it.id },s.entries.sortedBy { it.id });assertEquals(-30000L,s.balance("card"));assertEquals(100000L,s.balance("bank"));CardStatements.validate(s)
    }
    @Test fun invalidStatementAmountsDatesAndPortableMinimumKeepWalletUnchanged()=runBlocking {
        val service=CardStatements(repo);val day=LocalDate.now(ZoneId.of("Africa/Cairo"));val before=repo.fingerprint()
        for((total,minimum) in listOf(-1L to null,0L to 1L,0L to -1L,100L to 101L)) {
            assertTrue(runCatching { service.save("invalid","card",day.minusDays(5),day.plusDays(5),total,minimum) }.isFailure);assertEquals(before,repo.fingerprint())
        }
        assertTrue(runCatching { service.save("invalid","card",day.plusDays(1),day.plusDays(5),100,null) }.isFailure)
        assertTrue(runCatching { service.save("invalid","card",day,day,100,null) }.isFailure);assertEquals(before,repo.fingerprint())
        service.save("zero","card",day.minusDays(5),day.plusDays(5),0,0);CardStatements.validate(repo.snapshot())
        val valid=repo.fingerprint();val bytes=repo.exportJson();val archive=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) }
        val documents=archive.getJSONArray("documents")
        val row=documents.objects().single { it.getString("id")=="zero" };val payload=JSONObject(row.getString("payload"));payload.put("minimum",1);row.put("payload",payload.toString())
        assertTrue(runCatching { repo.restoreJson(archive.toString().toByteArray(Charsets.UTF_8),valid) }.isFailure);assertEquals(valid,repo.fingerprint())
    }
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
    @Test fun partialAndFullRefundsReduceOnlyTheirNativeSplitCategory()=runBlocking {
        val at=Instant.parse("2026-10-20T12:00:00Z");val day=LocalDate.parse("2026-10-20")
        for(cur in Currency.entries)for(type in listOf(AccountType.ASSET,AccountType.LIABILITY)) {
            val id="refund-$cur-$type";val opening=if(type==AccountType.ASSET)100000L else -100000L
            repo.createAccount(id,cur,type,opening,if(type==AccountType.ASSET)PaymentMethod.DEBIT else PaymentMethod.CREDIT,null,id)
            repo.split(id,listOf("food" to Money.parse("٣٫٣٣",cur).minor,"transport" to Money.parse("2.22",cur).minor),"Receipt",at,"split-$id")
            val original=repo.snapshot().entries.single { it.idempotencyKey=="split-$id" }
            assertEquals(opening-555,repo.snapshot().balance(id))
            repo.postPayment(id,"food",111,EntryKind.REFUND,"Partial refund",at,"partial-$id")
            var s=repo.snapshot();val scope=ReportScope(day,day,id,"food")
            assertEquals(222L,FinancialReports.total(s.accounts.map { it.domain() },s.entries,emptyList(),AccountType.EXPENSE,cur,scope).amount.minor)
            repo.postPayment(id,"food",222,EntryKind.REFUND,"Remaining refund",at,"full-$id")
            s=repo.snapshot();assertEquals(opening-222,s.balance(id));assertEquals(original,s.entries.single { it.id==original.id })
            val refund=s.entries.single { it.idempotencyKey=="full-$id" }
            assertEquals(listOf(Posting(id,222,cur),Posting("food:$cur",-222,cur,"food:$cur")).sortedBy { it.accountId },refund.postings.sortedBy { it.accountId })
            for((category,expected) in listOf("food" to 0L,"transport" to 222L)) {
                val total=FinancialReports.total(s.accounts.map { it.domain() },s.entries,emptyList(),AccountType.EXPENSE,cur,scope.copy(categoryId=category))
                assertTrue(total.complete);assertEquals(expected,total.amount.minor)
            }
            assertEquals(0L,FinancialReports.total(s.accounts.map { it.domain() },s.entries,emptyList(),AccountType.INCOME,cur,scope.copy(categoryId=null)).amount.minor)
        }
    }
    @Test fun correctionsRetainExactSourcesRevisionsTagsAndRollbackInvalidReplacements()=runBlocking {
        val at=Instant.parse("2026-10-20T10:00:00Z")
        repo.createAccount("Euro",Currency.EUR,AccountType.ASSET,100000,PaymentMethod.DEBIT,null,"euro")
        val quote=FxSnapshot("receipt-rate","fixture",at,at,null,mapOf(Currency.USD to java.math.BigDecimal.ONE,Currency.EUR to java.math.BigDecimal("1.25"),Currency.EGP to java.math.BigDecimal("50")))
        repo.saveFx(quote)
        repo.dao.document(DocumentRow("receipt-source","source",JSONObject().put("text","Synthetic original receipt").toString()))
        repo.dao.document(DocumentRow("receipt-revision","transcriptRevision",JSONObject().put("before","Synthetic old").put("after","Synthetic reviewed").toString()))
        repo.postPayment("euro","food",500,EntryKind.EXPENSE,"Original meal",at,"original-meal","receipt-source",listOf("Work","رحلة"))
        val euro=repo.snapshot().accounts.single { it.id=="euro" }.domain()
        val food=repo.snapshot().accounts.single { it.id=="food:EUR" }.domain();val transport=repo.snapshot().accounts.single { it.id=="transport:EUR" }.domain()
        repo.post(Ledger.splitPayment("original-split","original-split",euro,listOf(food to Money(333,Currency.EUR),transport to Money(222,Currency.EUR)),at,"Original split",quote.id).copy(evidenceId="receipt-source"))
        repo.setEntryTags("original-split",listOf("Receipt","إيصال"))
        val before=repo.snapshot();val meal=before.entries.single { it.idempotencyKey=="original-meal" };val split=before.entries.single { it.id=="original-split" }
        val protected=before.documents.filter { it.id in listOf("receipt-source","receipt-revision","entrymeta:${meal.id}","entrymeta:${split.id}") };assertEquals(4,protected.size)
        repo.saveFx(quote.copy(id="newer-receipt-rate",effectiveAt=at.plusSeconds(1800),fetchedAt=at.plusSeconds(1800),perUsd=quote.perUsd+(Currency.EGP to java.math.BigDecimal("55"))))
        repo.correctPayment(meal.id,"euro","transport",600,EntryKind.EXPENSE,"Reviewed meal",at.plusSeconds(3600),"Receipt","meal-fixed",listOf("Reviewed"))
        repo.correctSplit(split.id,"euro",listOf("food" to 333L,"transport" to 111L),"Reviewed split",at.plusSeconds(3600),"Receipt","split-reviewed",listOf("مراجع"))
        var s=repo.snapshot();assertEquals(98956L,s.balance("euro"))
        val fixed=s.entries.single { it.idempotencyKey=="correction:meal-fixed" };val fixedSplit=s.entries.single { it.idempotencyKey=="correction:split-reviewed" }
        val postingOrder=compareBy<Posting> { it.accountId }.thenBy { it.signedMinor }
        assertEquals(listOf(Posting("euro",-600,Currency.EUR),Posting("transport:EUR",600,Currency.EUR,"transport:EUR")).sortedWith(postingOrder),fixed.postings.sortedWith(postingOrder))
        assertEquals(listOf(Posting("euro",-444,Currency.EUR),Posting("food:EUR",333,Currency.EUR,"food:EUR"),Posting("transport:EUR",111,Currency.EUR,"transport:EUR")).sortedWith(postingOrder),fixedSplit.postings.sortedWith(postingOrder))
        assertEquals(quote.id,fixed.fxSnapshotId);assertEquals(quote.id,fixedSplit.fxSnapshotId)
        assertEquals(listOf("Reviewed"),s.tags(fixed.id));assertEquals(listOf("مراجع"),s.tags(fixedSplit.id))
        for((old,replacement,key) in listOf(Triple(meal,fixed,"meal-fixed"),Triple(split,fixedSplit,"split-reviewed"))) {
            assertEquals(old,s.entries.single { it.id==old.id });assertEquals(old.evidenceId,replacement.evidenceId)
            val reversal=s.entries.single { it.reversesId==old.id };assertEquals(EntryKind.REVERSAL,reversal.kind)
            val order=compareBy<Posting> { it.accountId }.thenBy { it.signedMinor }
            assertEquals(old.postings.map { it.copy(signedMinor=-it.signedMinor) }.sortedWith(order),reversal.postings.sortedWith(order))
            val audit=JSONObject(s.documents.single { it.id=="correction:$key" }.payload)
            assertEquals(old.id,audit.getString("original"));assertEquals(replacement.id,audit.getString("corrected"));assertEquals("Receipt",audit.getString("reason"))
        }
        repo.correctPayment(fixed.id,"bank","transport",600,EntryKind.EXPENSE,"Changed native account",at.plusSeconds(86400),"Different currency","moved",listOf("Moved"))
        s=repo.snapshot();val moved=s.entries.single { it.idempotencyKey=="correction:moved" }
        assertEquals(listOf(Posting("bank",-600,Currency.EGP),Posting("transport:EGP",600,Currency.EGP,"transport:EGP")).sortedWith(postingOrder),moved.postings.sortedWith(postingOrder))
        assertEquals("newer-receipt-rate",moved.fxSnapshotId);assertEquals("receipt-source",moved.evidenceId)
        assertEquals(99556L,s.balance("euro"));assertEquals(99400L,s.balance("bank"))
        suspend fun reject(label:String,block:suspend()->Unit) { val fingerprint=repo.fingerprint();assertTrue(label,runCatching { block() }.isFailure);assertEquals(label,fingerprint,repo.fingerprint()) }
        reject("Blank reason") { repo.correctPayment(moved.id,"bank","food",1,EntryKind.EXPENSE,"Invalid",at,"","blank",emptyList()) }
        reject("Zero amount") { repo.correctPayment(moved.id,"bank","food",0,EntryKind.EXPENSE,"Invalid",at,"Invalid","zero",emptyList()) }
        reject("Wrong kind") { repo.correctPayment(moved.id,"bank","food",1,EntryKind.TRANSFER,"Invalid",at,"Invalid","kind",emptyList()) }
        reject("Missing account") { repo.correctPayment(moved.id,"missing","food",1,EntryKind.EXPENSE,"Invalid",at,"Invalid","account",emptyList()) }
        reject("Late invalid tags") { repo.correctPayment(moved.id,"bank","food",1,EntryKind.EXPENSE,"Invalid",at,"Invalid","tags",List(21){"t$it"}) }
        reject("No parts") { repo.correctSplit(fixedSplit.id,"euro",emptyList(),"Invalid",at,"Invalid","empty",emptyList()) }
        reject("Negative part") { repo.correctSplit(fixedSplit.id,"euro",listOf("food" to -1L),"Invalid",at,"Invalid","negative",emptyList()) }
        reject("Missing category") { repo.correctSplit(fixedSplit.id,"euro",listOf("missing" to 1L),"Invalid",at,"Invalid","category",emptyList()) }
        reject("Too many parts") { repo.correctSplit(fixedSplit.id,"euro",List(101){"food" to 1L},"Invalid",at,"Invalid","many",emptyList()) }
        reject("Overflow") { repo.correctSplit(fixedSplit.id,"euro",listOf("food" to Long.MAX_VALUE,"transport" to 1L),"Invalid",at,"Invalid","overflow",emptyList()) }
        reject("Late invalid split tags") { repo.correctSplit(fixedSplit.id,"euro",listOf("food" to 1L),"Invalid",at,"Invalid","split-tags",List(21){"t$it"}) }
        s=repo.snapshot();for(row in protected)assertEquals(row,s.documents.single { it.id==row.id })
        val fingerprint=repo.fingerprint();db.close();db=Room.databaseBuilder(context,VaultDatabase::class.java,name).openHelperFactory(SupportOpenHelperFactory(ByteArray(32){35})).build();repo=VaultRepository(db)
        assertEquals(fingerprint,repo.fingerprint())
    }
    @Test fun correctionReasonBoundsAreActionableAndAtomic()=runBlocking {
        val at=Instant.now();repo.postPayment("bank","food",500,EntryKind.EXPENSE,"Meal",at,"reason-meal")
        repo.split("bank",listOf("food" to 333L,"transport" to 222L),"Split",at,"reason-split")
        val meal=repo.snapshot().entries.single { it.idempotencyKey=="reason-meal" };val split=repo.snapshot().entries.single { it.idempotencyKey=="reason-split" }
        for(reason in listOf("","   ","r".repeat(501)))for(isSplit in listOf(false,true)) {
            val before=repo.fingerprint()
            val failure=runCatching {
                if(isSplit)repo.correctSplit(split.id,"bank",listOf("food" to 333L,"transport" to 111L),"Reviewed",at,reason,"reason-split-invalid",emptyList())
                else repo.correctPayment(meal.id,"bank","food",600,EntryKind.EXPENSE,"Reviewed",at,reason,"reason-meal-invalid",emptyList())
            }.exceptionOrNull()
            assertTrue(failure is IllegalArgumentException);assertEquals("Enter a correction reason, up to 500 characters.",failure?.message);assertEquals(before,repo.fingerprint())
        }
        val reason="r".repeat(500)
        repo.correctPayment(meal.id,"bank","food",600,EntryKind.EXPENSE,"Reviewed",at,reason,"reason-meal-valid",emptyList())
        repo.correctSplit(split.id,"bank",listOf("food" to 333L,"transport" to 111L),"Reviewed",at,reason,"reason-split-valid",emptyList())
        assertEquals(98956L,repo.snapshot().balance("bank"));assertTrue(repo.snapshot().docs("correction").all { JSONObject(it.payload).getString("reason")==reason })
    }
    @Test fun paymentCorrectionCannotUseAnUnrelatedArchivedCategory()=runBlocking {
        val at=Instant.now();val s=repo.snapshot()
        val template=Ledger.payment("archived-meal","archived-meal",s.accounts.single { it.id=="bank" }.domain(),s.accounts.single { it.id=="food:EGP" }.domain(),Money(500,Currency.EGP),EntryKind.EXPENSE,"Meal",at)
        repo.post(template.copy(postings=template.postings.map { it.copy(categoryId=null) }))
        repo.post(template.copy(id="misleading-meal",idempotencyKey="misleading-meal",postings=template.postings.map { it.copy(categoryId=it.categoryId?.let { "health:EGP" }) }))
        val old=repo.snapshot().entries.single { it.idempotencyKey=="archived-meal" };repo.archiveCategory("health",true)
        val before=repo.fingerprint()
        assertTrue("Unrelated archived category must not receive new spending through misleading metadata",runCatching { repo.correctPayment("misleading-meal","bank","health",600,EntryKind.EXPENSE,"Wrong",at,"Wrong category","archived-new",emptyList()) }.isFailure)
        assertEquals(before,repo.fingerprint());repo.archiveCategory("food",true)
        repo.correctPayment(old.id,"bank","food",600,EntryKind.EXPENSE,"Retained history",at,"Receipt","archived-retained",emptyList())
        assertEquals(98900L,repo.snapshot().balance("bank"));assertEquals(old,repo.snapshot().entries.single { it.id==old.id })
    }
    @Test fun splitCorrectionCannotAddAnUnrelatedArchivedCategory()=runBlocking {
        val at=Instant.now();val s=repo.snapshot()
        val template=Ledger.splitPayment("archived-split","archived-split",s.accounts.single { it.id=="bank" }.domain(),listOf(s.accounts.single { it.id=="food:EGP" }.domain() to Money(333,Currency.EGP),s.accounts.single { it.id=="transport:EGP" }.domain() to Money(222,Currency.EGP)),at,"Split")
        repo.post(template.copy(postings=template.postings.map { it.copy(categoryId=null) }))
        repo.post(template.copy(id="misleading-split",idempotencyKey="misleading-split",postings=template.postings.map { it.copy(categoryId=it.categoryId?.let { "health:EGP" }) }))
        val old=repo.snapshot().entries.single { it.idempotencyKey=="archived-split" };repo.archiveCategory("health",true)
        val before=repo.fingerprint()
        assertTrue("Unrelated archived split category must not receive new spending through misleading metadata",runCatching { repo.correctSplit("misleading-split","bank",listOf("food" to 333L,"health" to 111L),"Wrong",at,"Wrong category","split-archived-new",emptyList()) }.isFailure)
        assertEquals(before,repo.fingerprint());repo.archiveCategory("food",true)
        repo.correctSplit(old.id,"bank",listOf("food" to 333L,"transport" to 111L),"Retained history",at,"Receipt","split-archived-retained",emptyList())
        assertEquals(99001L,repo.snapshot().balance("bank"));assertEquals(old,repo.snapshot().entries.single { it.id==old.id })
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
    @Test fun allocationPreviewMatchesCommitAndStaleConfirmationPreservesWallet()=runBlocking {
        val service=CardStatements(repo);val day=LocalDate.now(ZoneId.of("Africa/Cairo"))
        service.save("preview-one","card",day,day.plusDays(10),7000,null)
        service.save("preview-two","card",day,day.plusDays(20),7000,null)
        repay("preview-payment");val entry=repo.snapshot().entries.single { it.idempotencyKey=="preview-payment" }.id
        fun statement(id:String)=runBlocking { JSONObject(repo.dao.document(id)!!.payload) }
        val before=repo.fingerprint();assertEquals(7000L,CardStatements.allocationAmount(repo.snapshot(),statement("preview-one"),entry));assertEquals(before,repo.fingerprint())
        val money=repo.snapshot().entries.sortedBy { it.id }
        service.link("preview-two",entry,7000)
        val changed=repo.fingerprint()
        assertEquals(3000L,CardStatements.allocationAmount(repo.snapshot(),statement("preview-one"),entry))
        assertTrue(runCatching { service.link("preview-one",entry,7000) }.isFailure);assertEquals(changed,repo.fingerprint())
        service.link("preview-one",entry,3000)
        assertEquals(3000L,CardStatements.paid(repo.snapshot(),statement("preview-one")))
        assertEquals(0L,CardStatements.allocationAmount(repo.snapshot(),statement("preview-two"),entry))
        assertEquals(money,repo.snapshot().entries.sortedBy { it.id });CardStatements.validate(repo.snapshot())
        repo.reverse(entry,"Preview reversal control")
        assertEquals(0L,CardStatements.allocationAmount(repo.snapshot(),statement("preview-one"),entry))
        assertEquals(0L,CardStatements.paid(repo.snapshot(),statement("preview-one")))
        val reversed=repo.fingerprint();assertTrue(runCatching { service.link("preview-one",entry,3000) }.isFailure);assertEquals(reversed,repo.fingerprint())
    }
    @Test fun concurrentPartialStatementAllocationsRespectOneCreditInEachCurrency()=runBlocking {
        val service=CardStatements(repo);val day=LocalDate.now(ZoneId.of("Africa/Cairo"))
        for(currency in Currency.entries) {
            val bank="allocation-bank:$currency";val card="allocation-card:$currency"
            repo.createAccount(bank,currency,AccountType.ASSET,100000,PaymentMethod.DEBIT,null,bank);repo.createAccount(card,currency,AccountType.LIABILITY,-30000,PaymentMethod.CREDIT,null,card)
            val s=repo.snapshot();repo.post(Ledger.transfer("payment:$currency","payment:$currency",s.accounts.single { it.id==bank }.domain(),s.accounts.single { it.id==card }.domain(),Money(10000,currency),Money(10000,currency),Instant.now(),"Synthetic repayment"))
            for(i in 1..3)service.save("partial:$currency:$i",card,day,day.plusDays(i.toLong()),7000,null)
            val money=repo.snapshot().entries.sortedBy { it.id }
            coroutineScope { listOf(1,2).map { i->async(Dispatchers.Default) { service.link("partial:$currency:$i","payment:$currency") } }.awaitAll() }
            val paid=(1..2).map { i->CardStatements.paid(repo.snapshot(),JSONObject(repo.dao.document("partial:$currency:$i")!!.payload)) }
            assertEquals(listOf(3000L,7000L),paid.sorted());assertEquals(90000L,repo.snapshot().balance(bank));assertEquals(-20000L,repo.snapshot().balance(card));assertEquals(money,repo.snapshot().entries.sortedBy { it.id })
            val before=repo.fingerprint();for(i in 1..2)service.link("partial:$currency:$i","payment:$currency");assertEquals(before,repo.fingerprint())
            assertTrue(runCatching { service.link("partial:$currency:3","payment:$currency") }.isFailure);assertEquals(before,repo.fingerprint());CardStatements.validate(repo.snapshot())
        }
    }
    @Test fun reviewedRetryRejectsDifferentCommittedAmountAndReversedPayment()=runBlocking {
        val service=CardStatements(repo);val day=LocalDate.now(ZoneId.of("Africa/Cairo"))
        service.save("reviewed-one","card",day,day.plusDays(10),7000,null);service.save("reviewed-two","card",day,day.plusDays(20),7000,null)
        repay("reviewed-payment");val entry=repo.snapshot().entries.single { it.idempotencyKey=="reviewed-payment" }.id
        service.link("reviewed-two",entry,7000);service.link("reviewed-one",entry,3000)
        val before=repo.fingerprint()
        assertTrue("Stale reviewed amount must not be reported as committed",runCatching { service.link("reviewed-one",entry,7000) }.isFailure)
        assertEquals(before,repo.fingerprint())
        service.link("reviewed-one",entry,3000);assertEquals(before,repo.fingerprint())
        repo.reverse(entry,"Reviewed payment was reversed")
        val reversed=repo.fingerprint()
        assertTrue(runCatching { service.link("reviewed-one",entry,3000) }.isFailure);assertEquals(reversed,repo.fingerprint())
        service.link("reviewed-one",entry);assertEquals(reversed,repo.fingerprint());CardStatements.validate(repo.snapshot())
    }
    @Test fun repeatedAllocationUndoPreservesOriginalHistoryAndMoney()=runBlocking {
        val service=CardStatements(repo);val day=LocalDate.now(ZoneId.of("Africa/Cairo"));service.save("undo-history","card",day,day.plusDays(5),30000,null);repay("undo-credit")
        val payment=repo.snapshot().entries.single { it.idempotencyKey=="undo-credit" };service.link("undo-history",payment.id)
        var row=repo.dao.document("undo-history")!!;val allocation=JSONObject(row.payload).getJSONArray("allocations").getJSONObject(0).getString("id");service.unlink(row.id,allocation)
        row=repo.dao.document(row.id)!!;val historical=JSONObject(row.payload);historical.getJSONArray("allocations").getJSONObject(0).put("voidedAt",17L);repo.dao.document(row.copy(payload=historical.toString()))
        val before=repo.fingerprint();service.unlink(row.id,allocation);assertEquals(before,repo.fingerprint());assertEquals(17L,JSONObject(repo.dao.document(row.id)!!.payload).getJSONArray("allocations").getJSONObject(0).getLong("voidedAt"))
    }
    @Test fun portableOverallocatedRepaymentCannotReplaceWallet()=runBlocking {
        val service=CardStatements(repo);val day=LocalDate.now(ZoneId.of("Africa/Cairo"));service.save("first","card",day,day.plusDays(5),4000,null);service.save("second","card",day,day.plusDays(6),10000,null);repay("portable-credit")
        val entry=repo.snapshot().entries.single { it.idempotencyKey=="portable-credit" };service.link("first",entry.id);service.link("second",entry.id);service.save("first","card",day,day.plusDays(5),10000,null);CardStatements.validate(repo.snapshot())
        val before=repo.fingerprint();val bytes=repo.exportJson();val archive=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) };val row=archive.getJSONArray("documents").objects().single { it.getString("id")=="first" };val payload=JSONObject(row.getString("payload"));payload.getJSONArray("allocations").getJSONObject(0).put("minor",4001);row.put("payload",payload.toString())
        assertTrue(runCatching { repo.restoreJson(archive.toString().toByteArray(Charsets.UTF_8),before) }.isFailure);assertEquals(before,repo.fingerprint())
    }
    @Test fun reversedSharedRepaymentReopensBothStatementsAndRetainsAllocations()=runBlocking {
        val service=CardStatements(repo);val day=LocalDate.now(ZoneId.of("Africa/Cairo"));service.save("first","card",day,day.plusDays(5),4000,null);service.save("second","card",day,day.plusDays(6),10000,null);repay("shared-credit")
        val entry=repo.snapshot().entries.single { it.idempotencyKey=="shared-credit" };service.link("first",entry.id);service.link("second",entry.id)
        val before=repo.snapshot();val documents=before.docs("statement");repo.reverse(entry.id,"Synthetic shared repayment reversal")
        val after=repo.snapshot();assertEquals(documents,after.docs("statement"));assertEquals(before.entries.sortedBy { it.id },after.entries.filter { it.reversesId!=entry.id }.sortedBy { it.id });assertEquals(100000L,after.balance("bank"));assertEquals(-30000L,after.balance("card"))
        val reversal=after.entries.single { it.reversesId==entry.id };assertEquals(entry.postings.map { it.copy(signedMinor=Math.negateExact(it.signedMinor)) }.sortedBy { it.accountId },reversal.postings.sortedBy { it.accountId })
        for(row in documents)assertEquals(0L,CardStatements.paid(after,JSONObject(row.payload)));CardStatements.validate(after)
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
