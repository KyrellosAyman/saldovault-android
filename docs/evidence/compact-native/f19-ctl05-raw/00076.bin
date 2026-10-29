package com.saldovault.app

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.Instant

class LedgerLifecycleUiTest {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<MainActivity>
    private lateinit var model:VaultModel
    private lateinit var folder:File
    private var arabic=false
    private fun label(en:String,ar:String)=if(arabic)ar else en

    @Before fun setup()=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish"))
        val run=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
        require(Regex("[a-z0-9-]{1,24}").matches(run))
        folder=File(context.filesDir,"qa-ledger-lifecycle/$run")
        check(!folder.exists());check(folder.mkdirs())
        instrumentation.uiAutomation.serviceInfo=instrumentation.uiAutomation.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        repo.seed()
        check(repo.snapshot().userAccounts().all { it.id.startsWith("lifecycle-") })
        repo.setting("appLock","false");repo.setting("privacyScreen","false")
        repo.setting("language","en");repo.setting("theme","dark")
        repo.createAccount("Lifecycle cash نقدي",Currency.EGP,AccountType.ASSET,100000,null,null,"lifecycle-cash")
        repo.postPayment("lifecycle-cash","food",1250,EntryKind.EXPENSE,"Lifecycle lunch غداء",Instant.now(),"lifecycle-lunch",tags=listOf("رحلة","QA"))
        scenario=ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
        ui.waitUntil(120000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
    }
    @After fun close(){
        if(::scenario.isInitialized) {
            runCatching { capture("final") }.onFailure { File(folder,"final-capture-error.txt").writeText(it.toString()) }
            scenario.close()
        }
    }

    private fun mode(ar:Boolean,theme:String) {
        arabic=ar
        runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme) }
        ui.waitUntil(30000){model.state.value?.let { it.setting("language","en")==if(ar)"ar"else"en" }==true&&model.state.value?.setting("theme","dark")==theme}
        ui.onNodeWithTag("nav-home").performClick()
    }
    private fun capture(name:String) {
        val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        try { File(folder,"$name.png").outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
        File(folder,"$name.txt").writeText(ui.onAllNodes(isRoot(),useUnmergedTree=true).printToString(maxDepth=50))
    }
    private fun toggleDetails(expand:Boolean) {
        val more=label("More details","تفاصيل إضافية");val fewer=label("Fewer details","تفاصيل أقل")
        val action=ui.onNode(hasText(if(expand)more else fewer) and hasClickAction()).performScrollTo()
        // The focused field can move the scroll position while the keyboard animates.
        ui.stableNativeScreenshot(instrumentation.uiAutomation).recycle()
        action.performTouchInput { click() }
        ui.waitUntil(10000){ui.onAllNodesWithText(if(expand)fewer else more).fetchSemanticsNodes().isNotEmpty()}
    }

    private fun search(text:String) {
        val search=ui.onNodeWithText(label("Search entries","البحث في المعاملات")).performScrollTo()
        search.performTextReplacement(text);search.performImeAction()
        ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
    }
    private fun openLunch() {
        search("Lifecycle lunch")
        capture("records-${if(arabic)"ar"else"en"}-${model.state.value!!.setting("theme","dark")}")
        ui.onNode(hasText("Lifecycle lunch غداء") and hasClickAction() and !hasSetTextAction()).performScrollTo().assertIsDisplayed().performClick()
        ui.onNodeWithText(label("Transaction details","تفاصيل المعاملة")).assertIsDisplayed()
    }

    @Test fun captureEntryAndDetailsInFourModes() {
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(ar,theme)
            val before=runBlocking { repo.fingerprint() }
            ui.onNodeWithContentDescription(label("Add entry","إضافة معاملة")).performClick()
            capture("entry-${if(ar)"ar"else"en"}-$theme")
            ui.onNodeWithText(label("Cancel","إلغاء"),substring=false).performClick()
            openLunch();capture("detail-${if(ar)"ar"else"en"}-$theme")
            ui.onNodeWithText(label("Done","تم"),substring=false).performClick()
            assertEquals(before,runBlocking { repo.fingerprint() })
        }
    }

    @Test fun amountLeadsAndOptionalDetailsAreDisclosed() {
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(ar,theme)
            val before=runBlocking { repo.fingerprint() }
            ui.onNodeWithContentDescription(label("Add entry","إضافة معاملة")).performClick()
            capture("entry-${if(ar)"ar"else"en"}-$theme")
            val amount=ui.onNodeWithText(label("Amount · EGP","المبلغ · EGP")).fetchSemanticsNode().boundsInRoot
            val account=ui.onNode(hasText(label("Account","الحساب")) and hasClickAction()).fetchSemanticsNode().boundsInRoot
            assertTrue("Amount must precede the account",amount.top<account.top)
            ui.onNodeWithText(label("Merchant or note","التاجر أو ملاحظة")).assertDoesNotExist()
            toggleDetails(true)
            ui.onNodeWithText(label("Merchant or note","التاجر أو ملاحظة")).performScrollTo().performTextInput("Unsaved رحلة")
            toggleDetails(false)
            toggleDetails(true)
            ui.onNodeWithText(label("Merchant or note","التاجر أو ملاحظة")).performScrollTo().assertTextContains("Unsaved رحلة")
            ui.onNodeWithText(label("Cancel","إلغاء"),substring=false).performClick()
            assertEquals(before,runBlocking { repo.fingerprint() })
        }
    }

    @Test fun savedCorrectedAndReversedRecordsRetainExactHistory() {
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(ar,theme)
            val before=runBlocking { repo.snapshot() }
            val note="Lifecycle ${folder.name} ${if(ar)"ar"else"en"} $theme"
            ui.onNodeWithContentDescription(label("Add entry","إضافة معاملة")).performClick()
            val amount=ui.onNodeWithText(label("Amount · EGP","المبلغ · EGP"))
            amount.performTextInput("12.34");amount.performImeAction()
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            toggleDetails(true)
            ui.onNodeWithText(label("Merchant or note","التاجر أو ملاحظة")).performScrollTo().performTextInput(note)
            ui.onNodeWithText(label("Tags · optional · comma separated","وسوم · اختياري · مفصولة بفاصلة")).performScrollTo().performTextInput("رحلة, QA")
            capture("payment-draft-${if(ar)"ar"else"en"}-$theme")
            ui.onNodeWithText(label("Save","حفظ"),substring=false).performTouchInput { click() }
            ui.waitUntil(30000){!model.busy.value&&runBlocking { repo.snapshot().entries.any { it.note==note } }}
            val original=runBlocking { repo.snapshot().entries.single { it.note==note } }
            assertEquals(-1234L,original.postings.single { it.accountId=="lifecycle-cash" }.signedMinor)
            search(note)
            ui.onNodeWithTag("entry-${original.id}").performScrollTo().performTouchInput { click() }
            capture("payment-detail-${if(ar)"ar"else"en"}-$theme")
            ui.onNodeWithText(label("Correct transaction","تصحيح المعاملة")).performScrollTo().performClick()
            ui.onNodeWithText(label("Amount · EGP","المبلغ · EGP")).performScrollTo().performTextReplacement("15")
            val unchanged=runBlocking { repo.fingerprint() }
            ui.onNodeWithText(label("Save","حفظ"),substring=false).performClick()
            ui.onNodeWithText(label("Enter a correction reason, up to 500 characters.","اكتب سبب التصحيح، حتى ٥٠٠ حرف.")).assertIsDisplayed()
            assertEquals(unchanged,runBlocking { repo.fingerprint() })
            ui.onNodeWithText(label("Correction reason","سبب التصحيح")).performScrollTo().performTextInput("Receipt correction إيصال")
            ui.onNodeWithText(label("Save","حفظ"),substring=false).performTouchInput { click() }
            ui.waitUntil(30000){!model.busy.value&&runBlocking { repo.snapshot().entries.any { it.note==note&&it.idempotencyKey.startsWith("correction:") } }}
            val corrected=runBlocking { repo.snapshot().entries.single { it.note==note&&it.idempotencyKey.startsWith("correction:") } }
            ui.onNodeWithTag("entry-${corrected.id}").performScrollTo().performTouchInput { click() }
            ui.onNodeWithText(label("Reverse record","عكس القيد")).performScrollTo().performClick()
            ui.onNodeWithText(label("Confirm reversal","تأكيد عكس القيد"),substring=false).performClick()
            ui.onNodeWithText(label("Enter a correction reason, up to 500 characters.","اكتب سبب التصحيح، حتى ٥٠٠ حرف.")).assertIsDisplayed()
            ui.onNodeWithText(label("Correction reason","سبب التصحيح")).performScrollTo().performTextInput("Duplicate receipt مكرر")
            capture("reversal-confirm-${if(ar)"ar"else"en"}-$theme")
            ui.onNodeWithText(label("Confirm reversal","تأكيد عكس القيد"),substring=false).performTouchInput { click() }
            ui.waitUntil(30000){!model.busy.value&&runBlocking { repo.snapshot().entries.any { it.reversesId==corrected.id } }}
            ui.onNodeWithText(label("Reversed · original retained in history","معكوس · الأصل محفوظ في التاريخ")).assertIsDisplayed()
            ui.onNodeWithText(label("Reverse record","عكس القيد")).assertDoesNotExist()
            ui.onNodeWithText(label("Correct transaction","تصحيح المعاملة")).assertDoesNotExist()
            capture("reversed-detail-${if(ar)"ar"else"en"}-$theme")
            ui.onNodeWithText(label("Done","تم"),substring=false).performClick()
            val after=runBlocking { repo.snapshot() }
            assertEquals(before.balance("lifecycle-cash"),after.balance("lifecycle-cash"))
            assertEquals(before.entries.size+4,after.entries.size)
            assertEquals(before.entries.sortedBy { it.id },after.entries.filter { entry->before.entries.any { it.id==entry.id } }.sortedBy { it.id })
            assertEquals(original,after.entries.single { it.id==original.id })
            assertEquals(listOf("رحلة","QA"),after.tags(original.id));assertEquals(after.tags(original.id),after.tags(corrected.id))
            assertEquals(-1500L,corrected.postings.single { it.accountId=="lifecycle-cash" }.signedMinor)
            for(entry in after.entries)assertEquals(0L,entry.postings.sumOf { it.signedMinor })
            val readback=org.json.JSONObject().put("original",original.id).put("corrected",corrected.id).put("balance",after.balance("lifecycle-cash")).put("entries",after.entries.size).put("originalsPreserved",true)
            File(folder,"readback-${if(ar)"ar"else"en"}-$theme.json").writeText(readback.toString(2))
        }
    }

    @Test fun invalidAmountKeyboardAndRecreatedDraftPreserveMoney() {
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(ar,theme)
            val before=runBlocking { repo.fingerprint() }
            ui.onNodeWithContentDescription(label("Add entry","إضافة معاملة")).performClick()
            ui.onNodeWithText(label("Save","حفظ"),substring=false).performClick()
            val error=label("Use an exact amount with at most two decimal places","استخدم مبلغاً دقيقاً بمنزلتين عشريتين على الأكثر.")
            ui.waitUntil(10000){!model.busy.value&&ui.onAllNodesWithText(error).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText(error).assertIsDisplayed();assertNull(model.message.value)
            val amount=ui.onNodeWithText(label("Amount · EGP","المبلغ · EGP")).performScrollTo()
            amount.performTouchInput { click() };amount.performTextReplacement("12.34")
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            capture("keyboard-${if(ar)"ar"else"en"}-$theme")
            val ime=android.graphics.Rect()
            instrumentation.uiAutomation.windows.single { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }.getBoundsInScreen(ime)
            val actions=org.json.JSONArray()
            for(text in listOf(label("Save","حفظ"),label("Cancel","إلغاء"))) {
                val action=ui.onNode(hasText(text) and hasClickAction()).assertIsDisplayed().fetchSemanticsNode()
                val touch=action.touchBoundsInRoot
                assertTrue("Action must have a 48dp touch target: $text",minOf(touch.width,touch.height)>=48*context.resources.displayMetrics.density-1)
                val bounds=android.graphics.Rect()
                fun find(node:android.view.accessibility.AccessibilityNodeInfo?):android.view.accessibility.AccessibilityNodeInfo? {
                    if(node==null)return null
                    if(node.text?.toString()==text)return node
                    for(i in 0 until node.childCount)find(node.getChild(i))?.let { return it }
                    return null
                }
                var native=find(instrumentation.uiAutomation.rootInActiveWindow)
                while(native!=null&&!native.isClickable)native=native.parent
                assertNotNull("Native action missing: $text",native)
                native!!.getBoundsInScreen(bounds)
                assertTrue("Action must clear the real keyboard: $bounds / $ime",bounds.bottom<=ime.top)
                actions.put(org.json.JSONObject().put("label",text).put("bounds",bounds.toShortString()).put("touch",touch.toString()).put("visual",action.boundsInRoot.toString()).put("ime",ime.toShortString()))
            }
            amount.performImeAction()
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            toggleDetails(true)
            ui.onNodeWithText(label("Merchant or note","التاجر أو ملاحظة")).performScrollTo().performTextInput("Retained رحلة")
            scenario.recreate()
            scenario.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
            ui.waitUntil(30000){ui.onAllNodesWithText(label("Fewer details","تفاصيل أقل")).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText(label("Merchant or note","التاجر أو ملاحظة")).performScrollTo().assertTextContains("Retained رحلة")
            ui.onNodeWithText(label("Amount · EGP","المبلغ · EGP")).performScrollTo().assertTextContains("12.34")
            ui.onNodeWithText(label("Cancel","إلغاء"),substring=false).performClick()
            assertEquals(before,runBlocking { repo.fingerprint() })
            File(folder,"keyboard-${if(ar)"ar"else"en"}-$theme.json").writeText(actions.toString(2))
        }
    }

    @Test fun interruptedValidationJourneyCanBeReversedWithoutLosingHistory() {
        val before=runBlocking { repo.snapshot() }
        val note="Lifecycle inline-20-journey en dark"
        val entry=before.entries.single { it.note==note&&it.idempotencyKey.startsWith("correction:") }
        check(before.entries.none { it.reversesId==entry.id })
        search(note)
        ui.onNodeWithTag("entry-${entry.id}").performScrollTo().performClick()
        ui.onNodeWithText("Reverse record").performScrollTo().performClick()
        ui.onNodeWithText("Correction reason").performScrollTo().performTextInput("Complete interrupted QA reversal")
        ui.onNodeWithText("Confirm reversal").performTouchInput { click() }
        ui.waitUntil(30000){!model.busy.value&&runBlocking { repo.snapshot().entries.any { it.reversesId==entry.id } }}
        val after=runBlocking { repo.snapshot() }
        assertEquals(before.balance("lifecycle-cash")+1500,after.balance("lifecycle-cash"))
        assertEquals(before.entries.size+1,after.entries.size)
        assertEquals(before.entries.sortedBy { it.id },after.entries.filter { e->before.entries.any { it.id==e.id } }.sortedBy { it.id })
        capture("recovered")
        File(folder,"recovery.json").writeText(org.json.JSONObject().put("original",entry.id).put("balance",after.balance("lifecycle-cash")).put("retainedEntries",before.entries.size).put("newReversal",after.entries.single { it.reversesId==entry.id }.id).toString(2))
    }
}
