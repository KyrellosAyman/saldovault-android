package com.saldovault.app

import android.Manifest
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.CaptureService
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Run individual phases with qaLanguage=en|ar and a fresh evaluationLabel for each UI phase.
 * Preparation is one-shot. New labels may remeasure the exact same pending purchase after a
 * budget failure. The edge phase runs before preparation or after the verified reversal.
 * No phase rolls back money, removes evidence, or repairs an interrupted fixture.
 */
class ReviewedCaptureJourneyPhase {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val language get()=requireNotNull(InstrumentationRegistry.getArguments().getString("qaLanguage")).also { require(it in listOf("en","ar")) }
    private val fixtureFolder get()=File(context.filesDir,"qa-reviewed-capture-fixture")
    private val marker get()=File(fixtureFolder,"fixture.json")
    private fun label(en:String,ar:String)=if(language=="ar")ar else en
    private fun phrase(complete:Boolean)=if(language=="ar")"دفعت ٢٣.٥٠ جنيه للغداء"+(if(complete)" من Compact bank"else"") else "Paid EGP 23.50 for lunch"+(if(complete)" with Compact bank"else"")
    private fun sourceId(complete:Boolean)="manual-text:compact-${if(complete)"known"else"missing"}-$language"
    private fun evidenceId(complete:Boolean)="source:"+FinancialParser.fingerprint(sourceId(complete)+":"+phrase(complete))
    private fun folder():File {
        val value=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
        require(Regex("[a-z0-9-]{1,24}").matches(value))
        return File(context.filesDir,"qa-reviewed-capture/$value").also { check(!it.exists()) { "Use a new observation label; never reprepare the pending purchase" };check(it.mkdirs()) }
    }
    private fun guard():VaultState=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE!=0)
        for(permission in listOf(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS))assertNotEquals("Optional permission granted: $permission",PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(permission))
        val state=repo.snapshot();val account=state.userAccounts().single()
        assertEquals("Compact bank",account.name);assertEquals("EGP",account.currency);assertEquals("ASSET",account.type);assertFalse(account.archived)
        assertEquals(language,state.setting("language","en"));assertEquals("EGP",state.setting("currency","EGP"))
        check(state.setting("appLock","false")=="false"&&state.setting("privacyScreen","true")=="false")
        state
    }
    private fun capture(folder:File,name:String) {
        val file=File(folder,"$name.png");check(!file.exists())
        val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        try { file.outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
    }
    private fun export(folder:File,name:String):JSONObject=runBlocking {
        val bytes=repo.exportJson()
        try { File(folder,"$name.json").writeBytes(bytes);JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) }
    }
    private fun baseline(state:VaultState)=JSONObject().put("accounts",JSONArray(state.accounts.map { a->JSONObject().put("id",a.id).put("name",a.name).put("currency",a.currency).put("type",a.type).put("archived",a.archived) }))
        .put("entries",JSONArray(state.entries.map(JsonCodec::entry))).put("documents",JSONArray(state.documents.map(::document)))
    private fun document(row:DocumentRow)=JSONObject().put("id",row.id).put("kind",row.kind).put("payload",row.payload).put("updatedAt",row.updatedAt)
    private fun originals(before:JSONObject,state:VaultState,newEntries:Set<String>,newDocuments:Set<String>) {
        val original=before.getJSONArray("entries").objects().map(JsonCodec::readEntry)
        assertEquals(original.sortedBy { it.id },state.entries.filter { it.id !in newEntries }.sortedBy { it.id })
        assertEquals(newEntries,state.entries.map { it.id }.toSet()-original.map { it.id }.toSet())
        val oldAccounts=before.getJSONArray("accounts").objects().map { AccountRow(it.getString("id"),it.getString("name"),it.getString("currency"),it.getString("type"),it.getBoolean("archived")) }
        assertEquals(oldAccounts.sortedBy { it.id },state.accounts.sortedBy { it.id })
        val old=before.getJSONArray("documents").objects().map { DocumentRow(it.getString("id"),it.getString("kind"),it.getString("payload"),it.getLong("updatedAt")) }
        assertEquals(old.sortedBy { it.id },state.documents.filter { it.id !in newDocuments }.sortedBy { it.id })
        assertEquals(newDocuments,state.documents.map { it.id }.toSet()-old.map { it.id }.toSet())
    }
    private fun initial(state:VaultState) {
        val account=state.userAccounts().single();assertEquals(2,state.entries.size);assertEquals(8750L,state.balance(account.id))
        assertEquals(listOf(Posting(account.id,10000,Currency.EGP),Posting("equity:EGP",-10000,Currency.EGP)).sortedBy { it.accountId },state.entries.single { it.kind==EntryKind.OPENING }.postings.sortedBy { it.accountId })
        assertEquals(listOf(Posting(account.id,-1250,Currency.EGP),Posting("food:EGP",1250,Currency.EGP,"food:EGP")).sortedBy { it.accountId },state.entries.single { it.kind==EntryKind.EXPENSE }.postings.sortedBy { it.accountId })
        val instrument=JSONObject(state.docs("instrument").single().payload)
        assertEquals(account.id,instrument.getString("account"));assertEquals("DEBIT",instrument.getString("method"))
    }
    private fun candidate(state:VaultState,complete:Boolean,legacyLunchDate:Boolean=false):DocumentRow {
        val row=state.docs("candidate").single();val value=JSONObject(row.payload)
        assertEquals("candidate:${evidenceId(complete)}:0",row.id)
        assertEquals(evidenceId(complete),value.getString("evidence"));assertEquals(Digits.normalize(phrase(complete)),value.getString("text"))
        assertEquals(2350L,value.getLong("minor"));assertEquals("EGP",value.getString("currency"));assertEquals("EXPENSE",value.getString("kind"));assertEquals("food",value.getString("category"))
        assertFalse(value.getBoolean("provisional"))
        if(complete){assertEquals(state.userAccounts().single().id,value.getString("account"));assertEquals(if(legacyLunchDate)listOf("future_payment_date")else emptyList<String>(),(0 until value.getJSONArray("issues").length()).map { value.getJSONArray("issues").getString(it) })}
        else { assertTrue(value.isNull("account"));assertEquals(listOf("account_ambiguous"),(0 until value.getJSONArray("issues").length()).map { value.getJSONArray("issues").getString(it) }) }
        return row
    }
    private fun source(state:VaultState,complete:Boolean):DocumentRow=state.docs("source").single { it.id==evidenceId(complete) }.also {
        val value=JSONObject(it.payload);assertEquals(phrase(complete),value.getString("text"));assertEquals(sourceId(complete),value.getString("sourceId"))
    }
    private fun posted(fixture:JSONObject,reversed:Boolean):VaultState {
        val state=guard();val account=state.userAccounts().single();val candidate=fixture.getString("candidateId")
        val expense=state.entries.single { it.idempotencyKey==candidate };val learning="capture-learning:$candidate"
        assertEquals(EntryKind.EXPENSE,expense.kind);assertEquals(Digits.normalize(phrase(true)),expense.note);assertEquals(evidenceId(true),expense.evidenceId)
        assertEquals(listOf(Posting(account.id,-2350,Currency.EGP),Posting("food:EGP",2350,Currency.EGP,"food:EGP")).sortedBy { it.accountId },expense.postings.sortedBy { it.accountId })
        assertEquals(fixture.getJSONObject("source").toString(),document(source(state,true)).toString())
        val event=JSONObject(state.documents.single { it.id==learning }.payload)
        assertEquals(expense.id,event.getString("entry"));assertEquals(evidenceId(true),event.getString("evidence"));assertEquals("food",event.getString("category"))
        assertTrue(state.docs("candidate").isEmpty())
        val added=mutableSetOf(expense.id)
        if(reversed) {
            assertEquals(JsonCodec.readEntry(fixture.getJSONObject("postedExpense")),expense)
            val reversal=state.entries.single { it.reversesId==expense.id };added+=reversal.id
            assertEquals(EntryKind.REVERSAL,reversal.kind);assertEquals("reverse:${expense.id}",reversal.idempotencyKey)
            assertEquals("Reversed: Compact reviewed purchase undo",reversal.note)
            assertEquals(expense.evidenceId,reversal.evidenceId)
            assertEquals(expense.postings.map { it.copy(signedMinor=Math.negateExact(it.signedMinor)) }.sortedBy { it.accountId },reversal.postings.sortedBy { it.accountId })
            assertEquals(8750L,state.balance(account.id));assertEquals(4,state.entries.size)
        }else { assertEquals(6400L,state.balance(account.id));assertEquals(3,state.entries.size) }
        originals(fixture.getJSONObject("before"),state,added,setOf(evidenceId(true),learning))
        return state
    }
    @Test fun prepareKnownPurchase():Unit=runBlocking {
        val state=guard();initial(state);check(state.docs("candidate").isEmpty());check(!fixtureFolder.exists()) { "Known purchase was already prepared; do not ingest again" }
        check(state.docs("source").none { it.id==evidenceId(true) });check(fixtureFolder.mkdirs())
        export(fixtureFolder,"before")
        val fixture=JSONObject().put("language",language).put("before",baseline(state)).put("beforeFingerprint",repo.fingerprint())
        marker.writeText(fixture.toString(2))
        assertEquals(1,CaptureService(repo).ingest(phrase(true),sourceId(true)))
        val prepared=guard();val pending=candidate(prepared,true);val original=source(prepared,true)
        originals(fixture.getJSONObject("before"),prepared,emptySet(),setOf(original.id,pending.id))
        assertEquals(8750L,prepared.balance(prepared.userAccounts().single().id))
        fixture.put("candidateId",pending.id).put("candidate",document(pending)).put("source",document(original)).put("preparedFingerprint",repo.fingerprint())
        marker.writeText(fixture.toString(2));export(fixtureFolder,"prepared")
    }
    @Test fun verifyExistingPreparedPurchase():Unit=runBlocking {
        val state=guard();initial(state)
        val fixture=JSONObject(marker.readText());assertEquals(language,fixture.getString("language"))
        check(!fixture.has("candidateId")) { "Preparation is already verified" }
        export(fixtureFolder,"pending-before-date-fix-verification");assertEquals("ar",language)
        val pending=candidate(state,true,legacyLunchDate=true);val original=source(state,true)
        originals(fixture.getJSONObject("before"),state,emptySet(),setOf(original.id,pending.id))
        fixture.put("candidateId",pending.id).put("candidate",document(pending)).put("source",document(original)).put("preparedFingerprint",repo.fingerprint())
        fixture.put("legacyLunchDateIssue",true);marker.writeText(fixture.toString(2));export(fixtureFolder,"prepared-verified")
    }
    @Test fun measureKnownReview() {
        val state=guard();initial(state);val fixture=JSONObject(marker.readText());assertEquals(language,fixture.getString("language"))
        assertEquals(fixture.getString("preparedFingerprint"),runBlocking { repo.fingerprint() })
        assertEquals(fixture.getJSONObject("candidate").toString(),document(candidate(state,true,fixture.optBoolean("legacyLunchDateIssue"))).toString())
        assertEquals(fixture.getJSONObject("source").toString(),document(source(state,true)).toString())
        val folder=folder();val actions=JSONArray();var taps=0;var swipes=0;var confirmed=false
        val started=SystemClock.elapsedRealtime()
        val report=JSONObject().put("language",language).put("actions",actions).put("targetActions",3)
            .put("scope","Automated formative Review-only walkthrough from Records; capture, typing and fixture preparation excluded. Not a human study or a whole-capture three-tap claim.")
            .put("postBenchmarkReversalExcluded",true)
            .put("fullTypedCaptureSourceObservation","Quick entry, field focus, Save and explicit Confirm require at least four taps before additional swipes or keyboard dismissal; not a measured full-capture result.")
        val scenario=ActivityScenario.launch(MainActivity::class.java)
        fun reveal(node:SemanticsNodeInteraction) {
            while(!runCatching { node.assertIsDisplayed() }.isSuccess) {
                check(swipes<8) { "Refuse more than eight native swipes" }
                val viewport=ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNodes()
                    .filter { it.boundsInRoot.width>0&&it.boundsInRoot.height>0 }.maxBy { it.boundsInRoot.width*it.boundsInRoot.height }
                swipes++;actions.put(JSONObject().put("kind","swipeUp").put("viewport",viewport.boundsInRoot.toString()).put("elapsedMs",SystemClock.elapsedRealtime()-started))
                ui.onNode(SemanticsMatcher("Visible scroll viewport"){it.id==viewport.id}).performTouchInput { swipeUp(startY=height*0.8f,endY=height*0.2f) };ui.waitForIdle()
            }
        }
        fun tap(node:SemanticsNodeInteraction,name:String) {
            node.assertIsDisplayed().assertIsEnabled();taps++;actions.put(JSONObject().put("kind","tap").put("control",name).put("elapsedMs",SystemClock.elapsedRealtime()-started))
            node.performTouchInput { click() };ui.waitForIdle()
        }
        try {
            ui.waitUntil(30000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithTag("nav-home").assertIsSelected();capture(folder,"records-start")
            val review=ui.onNodeWithText(label("Review inbox","مراجعة المعاملات"),substring=true)
            reveal(review);tap(review,"Review inbox")
            ui.waitUntil(30000){ui.onAllNodesWithText(phrase(true),substring=false).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText("Compact bank · EGP",substring=false).assertExists()
            ui.onNodeWithText(label("Food & dining","الطعام والمطاعم"),substring=false).assertExists()
            ui.onNodeWithText(label("Actual amount · account currency","المبلغ الفعلي · بعملة الحساب")).assertTextContains("23.50")
            val confirm=ui.onNodeWithText(label("Confirm actual entry","تأكيد المعاملة الفعلية"),substring=false)
            reveal(confirm)
            ui.waitUntil(30000){ui.onAllNodes(hasText(label("Confirm actual entry","تأكيد المعاملة الفعلية")) and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
            confirm.assertIsEnabled()
            assertEquals(fixture.getString("preparedFingerprint"),runBlocking { repo.fingerprint() })
            report.put("tapsBeforeConfirm",taps).put("swipesBeforeConfirm",swipes).put("prospectiveActions",taps+swipes+1).put("targetMet",taps+swipes+1<=3)
            File(folder,"observation.json").writeText(report.toString(2));capture(folder,"before-confirm")
            assertTrue("Review-only journey would exceed three deliberate actions; no money posted",taps+swipes+1<=3)
            tap(confirm,"Confirm actual entry");confirmed=true
            ui.waitUntil(30000){runBlocking { repo.snapshot().entries.any { it.idempotencyKey==fixture.getString("candidateId") } }}
            val postedState=posted(fixture,false);val expense=postedState.entries.single { it.idempotencyKey==fixture.getString("candidateId") }
            fixture.put("expenseId",expense.id).put("postedExpense",JsonCodec.entry(expense)).put("postedFingerprint",runBlocking { repo.fingerprint() });marker.writeText(fixture.toString(2))
            export(folder,"posted");report.put("postedEntryId",expense.id).put("postedFingerprint",fixture.getString("postedFingerprint"));File(folder,"observation.json").writeText(report.toString(2))
            capture(folder,"posted-review")
            ui.onNodeWithTag("nav-home").assertIsDisplayed().performClick()
            ui.waitUntil(30000){ui.onAllNodesWithTag("entry-${expense.id}").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithTag("entry-${expense.id}").performScrollTo().assertIsDisplayed().performClick()
            ui.onNodeWithText(label("Reverse record","عكس القيد"),substring=false).performScrollTo().assertIsDisplayed().performClick()
            val reason=ui.onNodeWithText(label("Correction reason","سبب التصحيح"),substring=false)
            reason.performScrollTo().assertIsDisplayed().performClick().performTextReplacement("Compact reviewed purchase undo");reason.performImeAction()
            ui.onNodeWithText(label("Confirm reversal","تأكيد عكس القيد"),substring=false).assertIsDisplayed().assertIsEnabled().performClick()
            ui.waitUntil(30000){runBlocking { repo.snapshot().entries.any { it.reversesId==expense.id } }}
            val restored=posted(fixture,true);val reversal=restored.entries.single { it.reversesId==expense.id }
            fixture.put("reversalId",reversal.id).put("finalFingerprint",runBlocking { repo.fingerprint() });marker.writeText(fixture.toString(2))
            export(folder,"reversed");File(folder,"reversal-readback.json").writeText(JSONObject().put("expenseId",expense.id).put("reversalId",reversal.id).put("balanceMinor",8750).put("originalsRetained",true).put("fingerprint",fixture.getString("finalFingerprint")).toString(2))
            ui.onNodeWithText(label("Reversed · original retained in history","معكوس · الأصل محفوظ في التاريخ")).assertExists();capture(folder,"reversed-original")
        }finally {
            try {
                report.put("actualTaps",taps).put("actualSwipes",swipes).put("actualActions",taps+swipes).put("confirmTapped",confirmed)
                File(folder,"observation.json").writeText(report.toString(2))
                if(!confirmed)assertEquals("Stopped benchmark changed pending wallet",fixture.getString("preparedFingerprint"),runBlocking { repo.fingerprint() })
            }finally { scenario.close() }
        }
    }
    @Test fun missingFieldsAndCancel() {
        val before=guard();check(before.docs("candidate").isEmpty()) { "Run before known preparation or after its verified reversal; do not alter its pending candidate" }
        if(before.entries.size==2)initial(before)else posted(JSONObject(marker.readText()),true)
        check(before.docs("source").none { it.id==evidenceId(false) }) { "Missing-field source already exists; refuse replay" }
        val folder=folder();val original=baseline(before);val fingerprint=runBlocking { repo.fingerprint() };export(folder,"before")
        val scenario=ActivityScenario.launch(MainActivity::class.java)
        try {
            ui.waitUntil(30000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithTag("nav-home").assertIsSelected()
            ui.onNodeWithText(label("Quick entry","إدخال سريع"),substring=false).performScrollTo().assertIsDisplayed().performClick()
            ui.onNodeWithText(label("Arabic + English","عربي + English")).assertIsDisplayed().performClick().performTextReplacement(phrase(false))
            ui.onNodeWithText(label("Cancel","إلغاء"),substring=false).assertIsDisplayed().performClick()
            ui.waitUntil(30000){ui.onAllNodesWithText(label("Tell your day","احكِ يومك")).fetchSemanticsNodes().isEmpty()}
            assertEquals(fingerprint,runBlocking { repo.fingerprint() });capture(folder,"capture-cancel")
            runBlocking { assertEquals(1,CaptureService(repo).ingest(phrase(false),sourceId(false))) }
            val prepared=guard();val pending=candidate(prepared,false);val source=source(prepared,false)
            originals(original,prepared,emptySet(),setOf(pending.id,source.id))
            ui.onNodeWithText(label("Review inbox","مراجعة المعاملات"),substring=true).performScrollTo().assertIsDisplayed().performClick()
            ui.waitUntil(30000){ui.onAllNodesWithText(phrase(false),substring=false).fetchSemanticsNodes().isNotEmpty()}
            val confirm=ui.onNodeWithText(label("Confirm actual entry","تأكيد المعاملة الفعلية"),substring=false)
            confirm.performScrollTo().assertIsNotEnabled();capture(folder,"missing-account")
            ui.onNode(hasText(label("Account","الحساب")) and hasClickAction()).performScrollTo().assertIsDisplayed().performClick()
            ui.onNodeWithText("Compact bank · EGP",substring=false).performScrollTo().assertIsDisplayed().performClick()
            ui.onNodeWithText(label("Actual amount · account currency","المبلغ الفعلي · بعملة الحساب")).assertTextContains("23.50")
            ui.onNodeWithText(label("Food & dining","الطعام والمطاعم"),substring=false).assertExists()
            confirm.performScrollTo().assertIsEnabled();capture(folder,"account-corrected")
            assertEquals(pending,runBlocking { repo.dao.document(pending.id) });assertEquals(source,runBlocking { repo.dao.document(source.id) })
            ui.onNodeWithText(label("Ignore","تجاهل"),substring=false).performScrollTo().assertIsDisplayed().performClick()
            ui.waitUntil(30000){runBlocking { repo.snapshot().docs("candidate").isEmpty() }}
            val after=guard();originals(original,after,emptySet(),setOf(source.id));assertEquals(source,runBlocking { repo.dao.document(source.id) })
            assertEquals(8750L,after.balance(after.userAccounts().single().id));export(folder,"after")
            File(folder,"edge-readback.json").writeText(JSONObject().put("cancelFingerprintUnchanged",true).put("onlyAccountCorrected",true).put("confirmEnabled",true).put("ignoredWithoutPosting",true).put("sourceRetained",true).put("fingerprint",runBlocking { repo.fingerprint() }).toString(2))
        }finally { scenario.close() }
    }
}
