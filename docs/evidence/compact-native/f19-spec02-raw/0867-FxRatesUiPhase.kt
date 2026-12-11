package com.saldovault.app

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.math.BigDecimal
import java.time.Instant

/** Explicit offline, empty synthetic wallet; every owned row is restored before teardown. */
class FxRatesUiPhase {
    @get:Rule val ui=createEmptyComposeRule()
    @get:Rule val testName=org.junit.rules.TestName()
    private val ins get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=ins.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<MainActivity>
    private lateinit var model:VaultModel
    private lateinit var original:String
    private lateinit var saved:List<DocumentRow>
    private lateinit var folder:File
    private val settingKeys=setOf("setting:language","setting:theme","setting:currency","setting:appLock","setting:privacyScreen","setting:fxRetryAfter","setting:fxPrimaryRetryAfter")
    private val ownedEntries=mutableSetOf("fx-ui-opening")
    private var expectedBalance=100000L
    private var fixtureCreated=false
    private val args get()=InstrumentationRegistry.getArguments()
    private fun quote(id:String,old:Boolean):FxSnapshot {
        val at=Instant.ofEpochMilli(System.currentTimeMillis()-if(old)3*86400000 else 60000)
        return FxSnapshot(id,"Synthetic reference",at,at,null,mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal.ONE,Currency.EGP to BigDecimal("55")))
    }
    @Before fun setup()=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        assertNull(context.getSystemService(android.net.ConnectivityManager::class.java).activeNetwork)
        withTimeout(30000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
        val before=repo.snapshot();check(before.userAccounts().isEmpty()&&before.entries.isEmpty())
        original=repo.fingerprint();saved=before.documents.filter { it.kind=="fx"||it.id in settingKeys }
        val label=requireNotNull(args.getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,32}").matches(label))
        folder=File(context.filesDir,"qa-fx-ui/$label/${testName.methodName}");check(!folder.exists());check(folder.mkdirs())
        repo.db.withTransaction {
            before.docs("fx").forEach { repo.dao.deleteDocument(it.id) }
            repo.dao.account(AccountRow("fx-ui-eur","Euro salary · راتب", "EUR","ASSET"))
            val s=repo.snapshot()
            repo.post(Ledger.payment("fx-ui-opening","fx-ui-opening",s.accounts.single { it.id=="fx-ui-eur" }.domain(),s.accounts.single { it.id=="equity:EUR" }.domain(),Money(100000,Currency.EUR),EntryKind.OPENING,"Synthetic opening",Instant.now()))
        }
        fixtureCreated=true
        repo.setting("privacyScreen","false");repo.setting("appLock","false");repo.setting("currency","EGP")
        scenario=ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
        ui.waitUntil(60000){ui.onAllNodesWithTag("nav-accounts").fetchSemanticsNodes().isNotEmpty()}
    }
    @After fun restore()=runBlocking { withContext(NonCancellable) {
        if(::original.isInitialized&&fixtureCreated)repo.db.withTransaction {
            val current=repo.snapshot();assertEquals(expectedBalance,current.balance("fx-ui-eur"))
            assertEquals(ownedEntries,current.entries.map { it.id }.toSet())
            val writer=repo.db.openHelper.writableDatabase
            ownedEntries.forEach { id->writer.execSQL("DELETE FROM postings WHERE entryId=?",arrayOf(id));writer.execSQL("DELETE FROM entries WHERE id=?",arrayOf(id)) }
            writer.execSQL("DELETE FROM accounts WHERE id=?",arrayOf("fx-ui-eur"))
            repo.metadata(listOf("fx","setting")).documents.filter { it.kind=="fx"||it.id in settingKeys }.forEach { repo.dao.deleteDocument(it.id) }
            saved.forEach { repo.dao.document(it) }
            assertEquals("Rates navigation changed financial data",original,repo.fingerprint())
        }
        if(::scenario.isInitialized)scenario.close()
    } }
    private fun capture(name:String) {
        val bitmap=ui.stableNativeScreenshot(ins.uiAutomation)
        try { File(folder,"$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) } }finally { bitmap.recycle() }
        File(folder,"$name.txt").writeText(ui.onAllNodes(isRoot(),useUnmergedTree=true).printToString(maxDepth=40))
    }
    private fun readable(text:String) {
        val node=ui.onNodeWithText(text,substring=true).performScrollTo().assertIsDisplayed()
        val layouts=mutableListOf<TextLayoutResult>();node.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
        assertTrue(layouts.isNotEmpty());layouts.forEach { r->assertTrue("Clipped $text: size=${r.size} height=${r.didOverflowHeight} width=${r.didOverflowWidth}",!r.didOverflowHeight&&(0 until r.lineCount).all { line->r.getLineBottom(line)<=r.size.height+0.5f&&r.getLineRight(line)-r.getLineLeft(line)<=r.size.width+0.5f&&!r.isLineEllipsized(line) }) }
    }
    @Test fun smallPositiveReferenceQuotesNeverDisplayZero() {
        runBlocking { repo.setting("language","en") }
        ui.onNodeWithTag("nav-accounts").performClick()
        ui.onNodeWithText("Rates").performScrollTo().performClick()
        for((rate,text) in listOf("0.0001" to "1 EUR ≈ 0.0001 EGP","0.00000000000000000001" to "1 EUR < 0.00000001 EGP")) {
            runBlocking { val q=quote("fx:ui",false);repo.dao.document(DocumentRow(q.id,"fx",JsonCodec.fx(q.copy(perUsd=q.perUsd+(Currency.EGP to BigDecimal(rate)))).toString())) }
            ui.waitUntil(30000){model.state.value?.latestFx()?.perUsd?.get(Currency.EGP)==BigDecimal(rate)}
            capture("small-${rate.length}")
            ui.onNodeWithText(text).assertIsDisplayed()
        }
    }
    @Test fun historicalReportShowsUnresolvedExpiredRatesInBothLanguages() {
        runBlocking {
            repo.saveFx(quote("fx:ui",true))
            repo.postPayment("fx-ui-eur","food",100,EntryKind.INCOME,"Unresolved salary",Instant.now(),"fx-ui-income")
            val s=repo.snapshot();ownedEntries+=s.entries.single { it.idempotencyKey=="fx-ui-income" }.id
            expectedBalance=100100L
            assertNull(s.entries.single { it.idempotencyKey=="fx-ui-income" }.fxSnapshotId)
        }
        for(language in listOf("en","ar")) {
            runBlocking { repo.setting("language",language) }
            ui.waitUntil(30000){model.state.value?.setting("language","en")==language}
            ui.onNodeWithTag("nav-stats").performClick()
            readable(if(language=="ar")"غير مكتمل · بعض الأسعار التاريخية مفقودة."else"Incomplete · some historical rates are missing.")
            capture("$language-historical-unresolved")
            assertEquals(expectedBalance,runBlocking { repo.snapshot() }.balance("fx-ui-eur"))
        }
    }
    @Test fun refreshOfflineAndCooldownExplainRecoveryInBothLanguages() {
        for(language in listOf("en","ar")) {
            runBlocking { repo.setting("language",language);repo.dao.deleteDocument("setting:fxRetryAfter");repo.dao.deleteDocument("setting:fxPrimaryRetryAfter");repo.dao.document(DocumentRow("fx:ui","fx",JsonCodec.fx(quote("fx:ui",true)).toString())) }
            ui.waitUntil(30000){model.state.value?.setting("language","en")==language}
            ui.onNodeWithTag("nav-accounts").performClick()
            ui.onNodeWithText(if(language=="ar")"أسعار الصرف"else"Rates").performScrollTo().performClick()
            repeat(2) { attempt->
                scenario.onActivity { model.clearMessage() }
                ui.onNodeWithText(if(language=="ar")"تحديث الأسعار"else"Refresh rates").performScrollTo().performClick()
                val phrase=if(attempt==0){if(language=="ar")"تعذر تحديث الأسعار."else"Could not refresh rates."}else{if(language=="ar")"تحديث الأسعار محدود مؤقتاً."else"Rates are temporarily limited."}
                ui.waitUntil(30000){model.message.value?.contains(phrase)==true}
                ui.onNodeWithText(phrase,substring=true).assertIsDisplayed()
                capture("$language-refresh-$attempt")
                assertEquals(100000L,runBlocking { repo.snapshot() }.balance("fx-ui-eur"))
            }
        }
    }
    @Test fun nativeBalanceHistoryShowsUnresolvedDaysInBothLanguages() {
        runBlocking { repo.saveFx(quote("fx:ui",true));repo.setting("language","en") }
        ui.waitUntil(30000){model.state.value?.latestFx()!=null&&model.state.value?.setting("language","en")=="en"}
        ui.onNodeWithTag("nav-stats").performClick()
        ui.onNode(hasText("Report") and hasClickAction()).performScrollTo().performClick()
        ui.onNodeWithText("Balance history").performClick()
        for(language in listOf("en","ar")) {
            runBlocking { repo.setting("language",language) }
            ui.waitUntil(30000){model.state.value?.setting("language","en")==language}
            readable(if(language=="ar")"بعض الأيام ليس لها تحويل تاريخي كامل."else"Some days have no complete historical conversion.")
            capture("$language-balance-history-unresolved")
            assertEquals(100000L,runBlocking { repo.snapshot() }.balance("fx-ui-eur"))
        }
    }
    @Test fun rateStatesAndNativeBalancesInFourModes() {
        val before=args.getString("qaStage")=="before"
        for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
            val ar=language=="ar";fun label(en:String,arabic:String)=if(ar)arabic else en
            runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
            ui.waitUntil(30000){model.state.value?.let { it.setting("language","en")==language&&it.setting("theme","dark")==theme }==true}
            ui.onNodeWithTag("nav-accounts").performClick()
            ui.onNodeWithText(label("Rates","أسعار الصرف")).performScrollTo().performClick()
            ui.onNodeWithText(label("Main currency","العملة الرئيسية")).assertIsDisplayed()
            capture("$language-$theme-missing")
            for(old in listOf(true,false)) {
                val q=quote("fx:ui",old)
                runBlocking { repo.dao.document(DocumentRow("fx:ui","fx",JsonCodec.fx(q).toString())) }
                ui.waitUntil(30000){model.state.value?.latestFx()?.effectiveAt==q.effectiveAt}
                capture("$language-$theme-${if(old)"stale"else"fresh"}")
                if(!before) {
                    readable(label("Checked:","آخر تحقق:"))
                    readable(label("Rate date:","تاريخ السعر:"))
                    readable(label("Offline","غير متصل"))
                }
            }
            ui.onNodeWithContentDescription(label("Back","رجوع")).performClick()
            ui.onNodeWithText(money(100000,Currency.EUR)).performScrollTo().assertIsDisplayed()
            capture("$language-$theme-native")
            runBlocking { repo.dao.deleteDocument("fx:ui") }
            ui.waitUntil(30000){model.state.value?.latestFx()==null}
        }
        assertEquals(100000L,runBlocking { repo.snapshot() }.balance("fx-ui-eur"))
    }
}
