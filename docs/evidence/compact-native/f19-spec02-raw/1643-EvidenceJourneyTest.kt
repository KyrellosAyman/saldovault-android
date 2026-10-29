package com.saldovault.app

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.CaptureService
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.Instant

/** Dedicated, synthetic Evidence AVD; every financial mutation gets independent readback. */
class EvidenceJourneyTest {
    @get:Rule val ui=createEmptyComposeRule()
    @get:Rule val method=org.junit.rules.TestName()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<MainActivity>
    private lateinit var model:VaultModel
    private lateinit var folder:File
    private var ar=false
    private val at=Instant.now().minusSeconds(3600)
    private val originalText="Manual lunch غداء · 12.50 EGP"
    private val bankText="MYBANK: Paid EGP 12.50 with debit 4821 at Lunch غداء"
    private fun text(en:String,arabic:String)=if(ar)arabic else en
    private fun source(id:String,body:String)=DocumentRow(id,"source",JSONObject().put("text",body).put("sourceId","sms:f08-$id").put("sender","MYBANK").put("seenAt",at.toEpochMilli()).toString())
    private fun candidate(id:String,evidence:String)=DocumentRow(id,"candidate",JSONObject().put("text",bankText).put("evidence",evidence).put("account","f08-bank").put("category","food").put("kind","EXPENSE").put("minor",1250).put("currency","EGP").put("occurredAt",at.toEpochMilli()).put("issues",JSONArray().put("possible_duplicate")).toString())
    @Before fun setup()=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
        require(Regex("[a-z0-9-]{1,24}").matches(label))
        folder=File(context.filesDir,"qa-evidence/$label/${method.methodName}");check(!folder.exists());check(folder.mkdirs())
        repo.seed();check(repo.snapshot().userAccounts().all { it.id.startsWith("f08-") })
        repo.setting("appLock","false");repo.setting("privacyScreen","false")
        repo.setting("language","en");repo.setting("theme","dark")
        repo.createAccount("Evidence bank بنك",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.DEBIT,"4821","f08-bank")
        repo.dao.document(source("source:f08-original",originalText))
        repo.postPayment("f08-bank","food",1250,EntryKind.EXPENSE,originalText,at,"f08-lunch","source:f08-original")
        if(repo.dao.document("capture-link:f08-linked")==null) {
            repo.dao.document(source("source:f08-linked",bankText))
            repo.dao.document(candidate("f08-linked","source:f08-linked"))
            CaptureService(repo).confirm("f08-linked","f08-bank","food",Money(1250,Currency.EGP),EntryKind.EXPENSE,at,repo.snapshot().entries.single { it.idempotencyKey=="f08-lunch" }.id)
        }
        repo.dao.document(source("source:f08-review",bankText))
        if(repo.dao.document("f08-review")==null)repo.dao.document(candidate("f08-review","source:f08-review"))
        instrumentation.uiAutomation.serviceInfo=instrumentation.uiAutomation.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        scenario=ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
        ui.waitUntil(120000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
    }
    @After fun close() {
        if(::scenario.isInitialized) {
            runCatching { capture("final") }.onFailure { File(folder,"capture-error.txt").writeText(it.toString()) }
            scenario.close()
        }
    }
    private fun mode(language:Boolean,theme:String) {
        ar=language
        runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme) }
        ui.waitUntil(30000){model.state.value?.let { it.setting("language","en")==if(ar)"ar"else"en" }==true&&model.state.value?.setting("theme","dark")==theme}
        ui.onNodeWithTag("nav-home").performClick()
    }
    private fun capture(name:String) {
        val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        try { File(folder,"$name.png").outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
        File(folder,"$name.txt").writeText(ui.onAllNodes(isRoot(),useUnmergedTree=true).printToString(maxDepth=60))
    }
    private fun review() {
        ui.onNodeWithText(text("Review inbox","مراجعة المعاملات"),substring=true).performScrollTo().performClick()
        ui.onNodeWithText(bankText).performScrollTo().assertIsDisplayed()
    }
    private fun openDetails() {
        ui.onNodeWithTag("nav-home").performClick()
        ui.onNodeWithText(text("Search entries","البحث في المعاملات")).performScrollTo().performTextReplacement("Manual lunch")
        ui.onNodeWithText(text("Search entries","البحث في المعاملات")).performImeAction()
        ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
        val id=runBlocking { repo.snapshot().entries.single { it.idempotencyKey=="f08-lunch" }.id }
        ui.onNodeWithTag("entry-$id").performScrollTo().performClick()
        try { ui.waitUntil(10000){ui.onAllNodesWithText(bankText).fetchSemanticsNodes().isNotEmpty()} }
        catch(failure:Throwable) {
            val stored=runBlocking { repo.snapshot() };val observed=requireNotNull(model.state.value)
            val diagnostic=JSONObject()
            for((name,state) in listOf("stored" to stored,"observed" to observed)) {
                val entry=state.entries.single { it.id==id }
                val links=state.docs("captureLink").filter { JSONObject(it.payload).getString("entry")==id }
                val ids=(listOfNotNull(entry.evidenceId)+links.map { JSONObject(it.payload).getString("evidence") }).distinct()
                diagnostic.put(name,JSONObject().put("entry",entry.id).put("evidence",entry.evidenceId).put("links",links.size).put("sources",JSONArray(ids.map { sourceId->JSONObject().put("id",sourceId).put("exists",stored.docs("source").any { it.id==sourceId }) })))
            }
            File(folder,"source-state.json").writeText(diagnostic.toString(2));throw failure
        }
    }
    private fun chooseRecord() {
        ui.onNode(hasText(text("Link an existing record","ربط بمعاملة موجودة")) and hasClickAction()).performScrollTo().performClick()
        ui.onNode(hasText(originalText,substring=true) and hasClickAction()).performScrollTo().performClick()
    }
    private fun primary()=ui.onNode(hasText(text("Link without adding money","ربط دون تكرار المبلغ")) and hasClickAction())
    private fun actionGeometry(action:SemanticsNodeInteraction,label:String):JSONObject {
        val node=action.assertIsDisplayed().fetchSemanticsNode();val touch=node.touchBoundsInRoot
        val minimum=48*context.resources.displayMetrics.density-1
        assertTrue("Small Compose touch target: $label",minOf(touch.width,touch.height)>=minimum)
        fun find(root:android.view.accessibility.AccessibilityNodeInfo?):android.view.accessibility.AccessibilityNodeInfo? {
            if(root==null)return null
            if(root.text?.toString()==label)return root
            for(i in 0 until root.childCount)find(root.getChild(i))?.let { return it }
            return null
        }
        instrumentation.uiAutomation.clearCache()
        var native=find(instrumentation.uiAutomation.rootInActiveWindow)
        while(native!=null&&!native.isClickable)native=native.parent
        assertNotNull("Missing native action: $label",native)
        val bounds=android.graphics.Rect();native!!.getBoundsInScreen(bounds)
        assertTrue("Small native touch target: $label / $bounds",minOf(bounds.width(),bounds.height())>=minimum)
        return JSONObject().put("label",label).put("touch",touch.toString()).put("native",bounds.toShortString()).put("minimumPixels",minimum)
    }

    @Test fun captureBaselineReviewAndUnlinkInFourModes() {
        for(language in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(language,theme)
            val before=runBlocking { repo.fingerprint() }
            review();capture("source-${if(ar)"ar"else"en"}-$theme")
            chooseRecord();primary().performScrollTo();capture("match-${if(ar)"ar"else"en"}-$theme")
            openDetails()
            ui.onAllNodesWithText(bankText)[0].performScrollTo();capture("linked-${if(ar)"ar"else"en"}-$theme")
            ui.onAllNodesWithText(text("Undo link","إلغاء الربط"))[0].performScrollTo().performClick()
            capture("unlink-${if(ar)"ar"else"en"}-$theme")
            ui.onNodeWithTag("confirm-unlink").assertIsDisplayed()
            instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            ui.waitForIdle()
            ui.onNodeWithText(text("Done","تم")).performClick()
            assertEquals(before,runBlocking { repo.fingerprint() })
        }
    }

    @Test fun suggestionsExplainTheirLimitsBeforeAnyDecision() {
        for(language in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(language,theme);val before=runBlocking { repo.fingerprint() }
            review()
            ui.onNodeWithText(text("Original source","المصدر الأصلي")).performScrollTo().assertIsDisplayed()
            ui.onNodeWithText(text("SMS · MYBANK","رسالة نصية · MYBANK")).assertIsDisplayed()
            ui.onNodeWithText(text("Same account, currency and amount, within 24 hours. This is a suggestion, not proof.","نفس الحساب والعملة والمبلغ خلال ٢٤ ساعة. هذا اقتراح وليس دليلاً مؤكداً.")).performScrollTo().assertIsDisplayed()
            ui.onNodeWithText(text("Confirm actual entry","تأكيد المعاملة الفعلية")).performScrollTo().assertIsNotEnabled()
            chooseRecord()
            ui.onNodeWithText(text("Existing record","المعاملة الموجودة")).performScrollTo().assertIsDisplayed()
            ui.onNodeWithText(originalText).assertIsDisplayed()
            primary().performScrollTo().assertIsEnabled()
            val configuration=context.resources.configuration
            if(configuration.fontScale<=1.1f&&configuration.orientation==android.content.res.Configuration.ORIENTATION_PORTRAIT)ui.onNodeWithText(bankText).assertIsDisplayed()
            val touch=primary().fetchSemanticsNode().touchBoundsInRoot
            assertTrue(minOf(touch.width,touch.height)>=48*context.resources.displayMetrics.density-1)
            capture("decision-${if(ar)"ar"else"en"}-$theme")
            assertEquals(before,runBlocking { repo.fingerprint() })
        }
    }

    @Test fun editedAmountClearsTheMatchAndSeparatePaymentNeedsConsent() {
        for(language in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(language,theme);val before=runBlocking { repo.fingerprint() }
            review();chooseRecord()
            ui.onNodeWithText(text("Review details","مراجعة التفاصيل")).performScrollTo().performClick()
            ui.onNodeWithText(text("Actual amount · account currency","المبلغ الفعلي · بعملة الحساب")).performScrollTo().performTextReplacement("0")
            ui.onNodeWithText(text("Actual amount · account currency","المبلغ الفعلي · بعملة الحساب")).performImeAction()
            ui.onNodeWithText(text("Confirm actual entry","تأكيد المعاملة الفعلية")).performScrollTo().assertIsNotEnabled()
            ui.onNodeWithText(text("Actual amount · account currency","المبلغ الفعلي · بعملة الحساب")).performScrollTo().performTextReplacement("12.50")
            ui.onNodeWithText(text("Actual amount · account currency","المبلغ الفعلي · بعملة الحساب")).performImeAction()
            ui.onNodeWithText(text("Confirm actual entry","تأكيد المعاملة الفعلية")).performScrollTo().assertIsNotEnabled()
            ui.onNode(hasText(text("This was a separate payment","هذه معاملة أخرى مستقلة")) and isToggleable()).performScrollTo().performClick()
            ui.onNodeWithText(text("Confirm actual entry","تأكيد المعاملة الفعلية")).performScrollTo().assertIsEnabled()
            capture("separate-${if(ar)"ar"else"en"}-$theme")
            assertEquals(before,runBlocking { repo.fingerprint() })
        }
    }

    @Test fun multiEventOriginalKeepsTheSpecificReviewedExcerpt() {
        val original=runBlocking { repo.dao.document("source:f08-review")!! }
        val full=bankText+"\nAnother payment at a different merchant · دفعة أخرى"
        val changed=original.copy(payload=JSONObject(original.payload).put("text",full).toString())
        try {
            runBlocking { repo.dao.document(changed) }
            for(language in listOf(false,true))for(theme in listOf("dark","light")) {
                mode(language,theme);val before=runBlocking { repo.fingerprint() }
                ui.onNodeWithText(text("Review inbox","مراجعة المعاملات"),substring=true).performScrollTo().performClick()
                ui.onNodeWithText(full).performScrollTo().assertIsDisplayed()
                ui.onNodeWithText(text("Reviewing this part","مراجعة هذا الجزء")).performScrollTo().assertIsDisplayed()
                ui.onNodeWithText(bankText).performScrollTo().assertIsDisplayed()
                capture("excerpt-${if(ar)"ar"else"en"}-$theme")
                assertEquals(before,runBlocking { repo.fingerprint() })
            }
        }finally { runBlocking { repo.dao.document(original) } }
    }

    @Test fun missingOriginalCanBeRetriedWithoutPostingAndInvalidDateStaysInReview() {
        for(language in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(language,theme);val before=runBlocking { repo.fingerprint() }
            val original=runBlocking { repo.dao.document("source:f08-review")!! }
            runBlocking { repo.dao.deleteDocument(original.id) }
            ui.onNodeWithText(text("Review inbox","مراجعة المعاملات"),substring=true).performScrollTo().performClick()
            val unavailable=text("Original unavailable. Retry before confirming.","الأصل غير متاح. أعد المحاولة قبل التأكيد.")
            ui.waitUntil(10000){ui.onAllNodesWithText(unavailable).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText(text("Confirm actual entry","تأكيد المعاملة الفعلية")).performScrollTo().assertIsNotEnabled()
            capture("missing-${if(ar)"ar"else"en"}-$theme")
            runBlocking { repo.dao.document(original) }
            ui.onNodeWithText(text("Retry","إعادة المحاولة")).performScrollTo().performClick()
            ui.waitUntil(10000){ui.onAllNodesWithText(bankText).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText(text("Review details","مراجعة التفاصيل")).performScrollTo().performClick()
            val date=ui.onNodeWithText(text("Payment date · YYYY-MM-DD","تاريخ المعاملة · سنة-شهر-يوم"))
            date.performScrollTo().performTextReplacement(java.time.LocalDate.now(repoState().homeZone()).plusDays(1).toString());date.performImeAction()
            chooseRecord();primary().performScrollTo().performClick()
            val error=text("Check the details and try again.","تحقق من البيانات وحاول مجدداً.")
            ui.waitUntil(10000){!model.busy.value&&ui.onAllNodesWithText(error).fetchSemanticsNodes().isNotEmpty()}
            capture("error-${if(ar)"ar"else"en"}-$theme")
            ui.onNodeWithText(error).assertIsDisplayed();primary().assertIsDisplayed();assertNull(model.message.value)
            actionGeometry(primary(),text("Link without adding money","ربط دون تكرار المبلغ"))
            date.performScrollTo().performTextReplacement(java.time.LocalDate.now(repoState().homeZone()).toString());date.performImeAction()
            ui.onNodeWithText(error).assertDoesNotExist()
            chooseRecord();primary().performScrollTo().assertIsEnabled()
            assertEquals(before,runBlocking { repo.fingerprint() })
        }
    }
    private fun repoState()=runBlocking { repo.snapshot() }

    @Test fun explicitSeparatePaymentAddsExactlyOneBalancedRecord() {
        for(language in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(language,theme)
            val pending=repoState().docs("candidate")
            check(pending.all { it.id.startsWith("f08-")||it.id.startsWith("candidate:source:f08-") })
            pending.forEach { runBlocking { repo.dao.deleteDocument(it.id) } }
            val id="f08-separate-${folder.parentFile!!.name}-${if(ar)"ar"else"en"}-$theme"
            val sourceId="source:$id"
            runBlocking { repo.dao.document(source(sourceId,bankText));repo.dao.document(candidate(id,sourceId)) }
            val before=repoState()
            review()
            ui.onNodeWithText(text("Confirm actual entry","تأكيد المعاملة الفعلية")).performScrollTo().assertIsNotEnabled()
            ui.onNode(hasText(text("This was a separate payment","هذه معاملة أخرى مستقلة")) and isToggleable()).performScrollTo().performClick()
            ui.onNodeWithText(text("Confirm actual entry","تأكيد المعاملة الفعلية")).performScrollTo().performClick()
            ui.waitUntil(30000){!model.busy.value&&runBlocking { repo.dao.document(id)==null }}
            val after=repoState();val entry=after.entries.single { it.idempotencyKey==id }
            assertEquals(before.entries.size+1,after.entries.size)
            assertEquals(before.balance("f08-bank")-1250,after.balance("f08-bank"))
            assertEquals(0L,entry.postings.sumOf { it.signedMinor })
            assertEquals(sourceId,entry.evidenceId)
            assertEquals(before.entries,after.entries.filter { it.id!=entry.id })
            before.docs("source").forEach { assertEquals(it,runBlocking { repo.dao.document(it.id) }) }
            ui.onNodeWithText(text("All caught up. No entries waiting for review.","تمت المراجعة. لا توجد معاملات معلقة.")).assertIsDisplayed()
            capture("empty-${if(ar)"ar"else"en"}-$theme")
            File(folder,"separate-readback-${if(ar)"ar"else"en"}-$theme.json").writeText(JSONObject().put("newEntries",1).put("debitMinor",1250).put("balanced",true).put("sourceRetained",true).toString(2))
        }
    }

    @Test fun linkCancelUnlinkAndRelinkPreserveOriginalsAndMoney() {
        for(language in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(language,theme)
            // Prior modes retain their undone associations and create one restored Review draft.
            val existingCandidates=runBlocking { repo.snapshot().docs("candidate") }
            existingCandidates.forEach { runBlocking { repo.dao.deleteDocument(it.id) } }
            val candidateId="f08-${folder.parentFile!!.name}-${if(ar)"ar"else"en"}-$theme"
            val sourceId="source:$candidateId"
            runBlocking { repo.dao.document(source(sourceId,bankText));repo.dao.document(candidate(candidateId,sourceId)) }
            val before=runBlocking { repo.snapshot() };val originals=before.docs("source")
            review();chooseRecord();primary().performScrollTo().performClick()
            ui.waitUntil(30000){!model.busy.value&&runBlocking { repo.dao.document(candidateId)==null }}
            assertEquals(before.entries,runBlocking { repo.snapshot().entries })
            openDetails()
            // Two sources have the same text; the new link is identified by its stable UI tag.
            ui.onNodeWithTag("unlink-capture-link:$candidateId").performScrollTo().performClick()
            ui.onNodeWithText(text("The evidence returns to Review. Your balances and original records stay unchanged.","يعود الدليل إلى المراجعة. تظل الأرصدة والمعاملات الأصلية دون تغيير.")).performScrollTo().assertIsDisplayed()
            val cancel=ui.onNode(hasText(text("Cancel","إلغاء")) and hasClickAction())
            cancel.assertIsDisplayed().performClick()
            assertFalse(JSONObject(runBlocking { repo.dao.document("capture-link:$candidateId")!! }.payload).optBoolean("voided"))
            ui.onNodeWithTag("unlink-capture-link:$candidateId").performScrollTo().performClick()
            capture("confirmation-${if(ar)"ar"else"en"}-$theme")
            val actions=JSONArray().put(actionGeometry(ui.onNodeWithTag("confirm-unlink"),text("Confirm unlink","تأكيد إلغاء الربط"))).put(actionGeometry(ui.onNode(hasText(text("Cancel","إلغاء")) and hasClickAction()),text("Cancel","إلغاء")))
            val linkedFingerprint=runBlocking { repo.fingerprint() }
            val retainedSource=originals.single { it.id==sourceId }
            try {
                runBlocking { repo.dao.deleteDocument(sourceId) }
                ui.onNodeWithTag("confirm-unlink").performClick()
                val error=text("Could not undo the link. Try again.","تعذر إلغاء الربط. حاول مجدداً.")
                ui.waitUntil(10000){!model.busy.value&&ui.onAllNodesWithText(error).fetchSemanticsNodes().isNotEmpty()}
                capture("unlink-error-${if(ar)"ar"else"en"}-$theme")
                ui.onNodeWithText(error).assertIsDisplayed();ui.onNodeWithTag("confirm-unlink").assertIsDisplayed();assertNull(model.message.value)
                actionGeometry(ui.onNodeWithTag("confirm-unlink"),text("Confirm unlink","تأكيد إلغاء الربط"))
                assertFalse(JSONObject(runBlocking { repo.dao.document("capture-link:$candidateId")!! }.payload).optBoolean("voided"))
                assertEquals(before.entries,runBlocking { repo.snapshot().entries })
            }finally { runBlocking { repo.dao.document(retainedSource) } }
            assertEquals("Failed unlink changed persisted state",linkedFingerprint,runBlocking { repo.fingerprint() })
            ui.onNodeWithTag("confirm-unlink").performScrollTo()
            ui.onNodeWithTag("confirm-unlink").assertIsDisplayed().performClick()
            ui.waitUntil(30000){!model.busy.value&&runBlocking { JSONObject(repo.dao.document("capture-link:$candidateId")!!.payload).optBoolean("voided") }}
            val after=runBlocking { repo.snapshot() }
            assertEquals(before.entries,after.entries)
            assertEquals(before.accounts,after.accounts)
            originals.forEach { assertEquals(it,runBlocking { repo.dao.document(it.id) }) }
            assertEquals(1,after.docs("candidate").size)
            val restored=JSONObject(after.docs("candidate").single().payload)
            assertEquals(sourceId,restored.getString("evidence"));assertEquals(1250L,restored.getLong("minor"))
            ui.onNodeWithText(text("Done","تم")).performClick()
            review();chooseRecord();primary().performScrollTo().performClick()
            ui.waitUntil(30000){!model.busy.value&&runBlocking { repo.snapshot().docs("candidate").isEmpty() }}
            assertEquals(before.entries,runBlocking { repo.snapshot().entries })
            File(folder,"readback-${if(ar)"ar"else"en"}-$theme.json").writeText(JSONObject().put("entriesUnchanged",true).put("originalSources",originals.size).put("amountMinor",1250).put("relinked",true).put("actions",actions).put("fontScale",context.resources.configuration.fontScale).toString(2))
        }
    }
}
