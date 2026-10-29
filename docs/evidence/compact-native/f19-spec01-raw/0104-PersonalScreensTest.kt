package com.saldovault.app

import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class PersonalScreensTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private val repo get()=(InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as VaultApp).repository
    @Before fun prepare()=runBlocking {
        repo.seed();repo.setting("language","en");repo.setting("theme","dark");repo.setting("currency","EGP");repo.setting("appLock","false");repo.setting("privacyScreen","false")
        repo.createAccount("UI personal bank",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.DEBIT,null,"ui-personal-bank")
    }
    @Test fun transactionCorrectionAndTagsAreReachableAndPersistTogether() {
        val text="UI correction "+java.util.UUID.randomUUID().toString().take(6)
        runBlocking { repo.postPayment("ui-personal-bank","food",2500,EntryKind.EXPENSE,text,Instant.now()) }
        ui.waitUntil(120000){ui.onAllNodesWithText("Search entries").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("Search entries").performScrollTo().performTextInput(text)
        ui.waitUntil(30000){ui.onAllNodes(hasText(text) and hasClickAction() and !hasSetTextAction()).fetchSemanticsNodes().size==1}
        ui.onNode(hasText(text) and hasClickAction() and !hasSetTextAction()).performScrollTo().performClick()
        ui.onNodeWithText("Correct transaction").performScrollTo().performClick()
        ui.onNodeWithText("Amount · EGP").performScrollTo().performTextReplacement("30")
        ui.onNodeWithText("Tags · optional · comma separated").performScrollTo().performTextInput("رحلة, VIP")
        ui.onNodeWithText("Correction reason").performScrollTo().performTextInput("Bank receipt correction")
        ui.onNodeWithText("Save",substring=false).performClick()
        ui.waitUntil(30000){runBlocking { repo.snapshot().entries.any { it.note==text&&it.kind==EntryKind.EXPENSE&&it.idempotencyKey.startsWith("correction:") } }}
        runBlocking { val s=repo.snapshot();val e=s.entries.first { it.note==text&&it.kind==EntryKind.EXPENSE&&it.idempotencyKey.startsWith("correction:") };assertEquals(listOf("رحلة","VIP"),s.tags(e.id));assertEquals(-3000L,e.postings.first { it.accountId=="ui-personal-bank" }.signedMinor) }
    }
    @Test fun balanceHistoryHasNativeCurrencyChoiceAndDailyValues() {
        ui.waitUntil(120000){ui.onAllNodesWithText("Statistics").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("Statistics").performClick();ui.onNodeWithText("Report",substring=false).performClick();ui.onNodeWithText("Balance history").performClick()
        ui.onNodeWithText("Account",substring=false).performClick();ui.onNodeWithText("UI personal bank · EGP").performScrollTo().assertIsDisplayed().performClick()
        ui.waitUntil(30000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()}
        ui.onNodeWithText("UI personal bank · EGP").assertIsDisplayed()
        ui.onNodeWithText("Daily closing balances").performScrollTo().assertIsDisplayed()
    }
    @Test fun correctionDialogKeepsNativeSaveAboveTheKeyboardInFourModes() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val automation=instrumentation.uiAutomation
        automation.serviceInfo=automation.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        fun find(node:android.view.accessibility.AccessibilityNodeInfo?,label:String):android.view.accessibility.AccessibilityNodeInfo? {
            if(node==null)return null
            if(node.text?.toString()==label)return node
            for(i in 0 until node.childCount)find(node.getChild(i),label)?.let { return it }
            return null
        }
        val report=org.json.JSONArray()
        ui.waitUntil(120000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
        for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
            val ar=language=="ar";val suffix=java.util.UUID.randomUUID().toString().take(8);val note="Keyboard QA $suffix"
            runBlocking { repo.setting("language",language);repo.setting("theme",theme);repo.postPayment("ui-personal-bank","food",2500,EntryKind.EXPENSE,note,Instant.now()) }
            val original=runBlocking { repo.snapshot().entries.single { it.note==note }.id }
            ui.onNodeWithTag("nav-home").performClick()
            val search=if(ar)"البحث في المعاملات"else"Search entries"
            ui.waitUntil(30000){ui.onAllNodesWithText(search).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText(search).performScrollTo().performTextReplacement(note)
            ui.onNode(hasText(note) and hasClickAction() and !hasSetTextAction()).performScrollTo().performClick()
            ui.onNodeWithText(if(ar)"تصحيح المعاملة"else"Correct transaction").performScrollTo().performClick()
            val reasonLabel=if(ar)"سبب التصحيح"else"Correction reason"
            ui.onNodeWithText(reasonLabel).performScrollTo()
            ui.waitForIdle()
            val frame=ui.stableNativeScreenshot(automation)
            val screenHeight=frame.height;frame.recycle()
            val nativeReason=find(automation.rootInActiveWindow,reasonLabel)
            assertNotNull("Native correction reason missing",nativeReason)
            val reasonBounds=android.graphics.Rect();nativeReason!!.getBoundsInScreen(reasonBounds)
            android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input tap ${reasonBounds.centerX()} ${reasonBounds.centerY()}")).use { it.readBytes() }
            var ime=android.graphics.Rect();var previous=-1;var unchangedAt=android.os.SystemClock.uptimeMillis()
            try { ui.waitUntil(30000){
                val window=automation.windows.firstOrNull { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                window?.getBoundsInScreen(ime)
                val now=android.os.SystemClock.uptimeMillis()
                if(ime.top!=previous){previous=ime.top;unchangedAt=now}
                window!=null&&ime.height()>0&&ime.top>=0&&ime.bottom<=screenHeight&&now-unchangedAt>=300
            } }catch(error:ComposeTimeoutException) {
                runCatching {
                    val windows=org.json.JSONArray()
                    automation.windows.forEach { window->val rect=android.graphics.Rect();window.getBoundsInScreen(rect);windows.put(org.json.JSONObject().put("type",window.type).put("bounds",rect.toShortString()).put("package",window.root?.packageName).put("active",window.isActive).put("focused",window.isFocused).put("inputFocus",window.root?.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT)?.toString())) }
                    java.io.File(instrumentation.targetContext.filesDir,"qa-editor-keyboard-windows-$language-$theme.json").writeText(org.json.JSONObject().put("language",language).put("theme",theme).put("serviceFlags",automation.serviceInfo.flags).put("windows",windows).toString(2))
                    automation.takeScreenshot()?.let { image->java.io.File(instrumentation.targetContext.filesDir,"qa-editor-keyboard-failure-$language-$theme.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) };image.recycle() }
                }
                throw error
            }
            val focusBeforeType=automation.rootInActiveWindow?.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT)?.toString()
            android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input text Synthetic%skeyboard%scorrection")).use { it.readBytes() }
            try { ui.onNodeWithText("Synthetic keyboard correction").assertExists() }
            catch(failure:AssertionError) {
                val root=automation.rootInActiveWindow
                java.io.File(instrumentation.targetContext.filesDir,"qa-c7-keyboard-input-$language-$theme.json").writeText(org.json.JSONObject()
                    .put("language",language).put("theme",theme).put("reasonBeforeTap",nativeReason.toString()).put("tapBounds",reasonBounds.toShortString())
                    .put("focusBeforeType",focusBeforeType).put("focusAfterType",root?.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT)?.toString())
                    .put("reasonAfterType",find(root,reasonLabel)?.toString()).toString(2))
                automation.takeScreenshot()?.let { image->java.io.File(instrumentation.targetContext.filesDir,"qa-c7-keyboard-input-$language-$theme.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) };image.recycle() }
                throw failure
            }
            val label=if(ar)"حفظ"else"Save"
            var save=find(automation.rootInActiveWindow,label)
            while(save!=null&&!save.isClickable)save=save.parent
            assertNotNull("Native Save action missing",save)
            val bounds=android.graphics.Rect();save!!.getBoundsInScreen(bounds)
            val usable=save.isEnabled&&save.isVisibleToUser&&bounds.height()>0&&bounds.bottom<=ime.top
            if(!usable)automation.takeScreenshot()?.let { image->
                java.io.File(instrumentation.targetContext.filesDir,"qa-editor-keyboard-failure-$language-$theme.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) };image.recycle()
            }
            assertTrue("Native Save is covered in $language/$theme: $bounds, keyboard=$ime",usable)
            android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input tap ${bounds.centerX()} ${bounds.centerY()}")).use { it.readBytes() }
            ui.waitUntil(30000){runBlocking { repo.snapshot().entries.any { it.reversesId==original } }}
            ui.waitUntil(30000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()}
            report.put(org.json.JSONObject().put("language",language).put("theme",theme).put("saveBounds",bounds.toShortString()).put("keyboardBounds",ime.toShortString()).put("physicalTapCommitted",true))
            java.io.File(instrumentation.targetContext.filesDir,"qa-dev16-editor-keyboard-${instrumentation.targetContext.resources.configuration.fontScale}.json").writeText(report.toString(2))
        }
    }
    @Test fun splitCorrectionEditorRetainsAllThreeCategoryParts() {
        val suffix=java.util.UUID.randomUUID().toString();val text="UI split "+suffix.take(6)
        runBlocking { repo.split("ui-personal-bank",listOf("food" to 1000L,"transport" to 2000L,"groceries" to 3000L),text,Instant.now(),suffix) }
        ui.waitUntil(120000){ui.onAllNodesWithText("Search entries").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("Search entries").performScrollTo().performTextInput(text);ui.waitUntil(30000){ui.onAllNodes(hasText(text) and hasClickAction() and !hasSetTextAction()).fetchSemanticsNodes().size==1}
        ui.onNode(hasText(text) and hasClickAction() and !hasSetTextAction()).performScrollTo().performClick();ui.onNodeWithText("Correct transaction").performScrollTo().performClick()
        ui.onNodeWithText("Correct split purchase").assertIsDisplayed()
        ui.onAllNodesWithText("Amount · EGP")[0].performScrollTo().performTextReplacement("15")
        ui.onNodeWithText("Correction reason").performScrollTo().performTextInput("Three-part receipt")
        ui.onNodeWithText("Save",substring=false).performClick()
        ui.waitUntil(30000){runBlocking { repo.snapshot().entries.any { it.note==text&&it.idempotencyKey.startsWith("correction:") } }}
        runBlocking { val e=repo.snapshot().entries.first { it.note==text&&it.idempotencyKey.startsWith("correction:") };assertEquals(4,e.postings.size);assertEquals(-6500L,e.postings.first { it.accountId=="ui-personal-bank" }.signedMinor) }
    }

    @Test fun budgetGraphUsesScopedHistoricalEuroSpendingAndShowsOverspend() {
        val suffix=java.util.UUID.randomUUID().toString().take(8);val account="budget-euro:$suffix";val title="Budget $suffix"
        runBlocking {
            repo.createAccount("Budget Euro $suffix",Currency.EUR,AccountType.ASSET,100000,PaymentMethod.DEBIT,null,account)
            val now=Instant.now();repo.saveFx(FxSnapshot("budget-rate:$suffix","synthetic",now,now,null,mapOf(Currency.USD to java.math.BigDecimal.ONE,Currency.EUR to java.math.BigDecimal.ONE,Currency.EGP to java.math.BigDecimal("50"))))
            repo.postPayment(account,"food",2500,EntryKind.EXPENSE,"Budget dinner",now,"budget-dinner:$suffix")
            com.saldovault.app.integration.SavingsPlans(repo).budget("budget:$suffix",title,Money(100000,Currency.EGP),account,"food",BudgetRollover.UNUSED)
        }
        ui.waitUntil(120000){ui.onAllNodesWithText("More").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("More").performClick();ui.onNodeWithText("Budgets",substring=false).performScrollTo().performClick()
        ui.waitUntil(30000){ui.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText(title).performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("budget-details:budget:$suffix").performScrollTo().performClick()
        val graphStarted=android.os.SystemClock.elapsedRealtime()
        try {
            ui.waitUntil(30000){ui.onAllNodes(hasVisibleText("Net spending: 1250 EGP")).fetchSemanticsNodes().isNotEmpty()}
        }catch(failure:ComposeTimeoutException) {
            val texts=ui.onAllNodes(hasAnyAncestor(isDialog()),useUnmergedTree=true).fetchSemanticsNodes()
                .mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString(""){part->part.text} }.distinct()
            val clockBefore=ui.mainClock.currentTime
            ui.mainClock.advanceTimeBy(1000)
            ui.waitForIdle()
            val afterClock=ui.onAllNodes(hasAnyAncestor(isDialog()),useUnmergedTree=true).fetchSemanticsNodes()
                .mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString(""){part->part.text} }.distinct()
            val snapshot=runBlocking { repo.snapshot() }
            val month=java.time.YearMonth.now(java.time.ZoneId.of("Africa/Cairo"))
            val entry=snapshot.entries.firstOrNull { it.idempotencyKey=="budget-dinner:$suffix" }
            val calculationStarted=android.os.SystemClock.elapsedRealtime()
            val total=FinancialReports.total(snapshot.accounts.map { it.domain() },snapshot.entries,snapshot.fxSnapshots(),AccountType.EXPENSE,Currency.EGP,ReportScope(month.atDay(1),java.time.LocalDate.now(java.time.ZoneId.of("Africa/Cairo")),account,"food"))
            throw AssertionError("Budget graph did not show1250EGP. Dialog text=$texts; clockBefore=$clockBefore; afterClock=$afterClock; journals=${snapshot.entries.size}; scopedTotal=$total; queryMs=${android.os.SystemClock.elapsedRealtime()-calculationStarted}; fixture=$entry",failure)
        }
        println("Budget graph loaded in ${android.os.SystemClock.elapsedRealtime()-graphStarted}ms on this test target")
        ui.onNode(hasVisibleText("Over budget by 250 EGP") and hasAnyAncestor(isDialog())).performScrollTo().assertIsDisplayed();ui.onNodeWithText("Cumulative spending").performScrollTo().assertIsDisplayed()
        runBlocking {
            val snapshot=repo.snapshot();val original=snapshot.entries.single { it.idempotencyKey=="budget-dinner:$suffix" }
            assertEquals(-2500L,original.postings.single { it.accountId==account }.signedMinor)
            val saved=snapshot.fxSnapshots().single { it.id==original.fxSnapshotId }
            assertEquals(java.math.BigDecimal.ONE,saved.perUsd.getValue(Currency.EUR))
            assertEquals(java.math.BigDecimal("50"),saved.perUsd.getValue(Currency.EGP))
        }
    }

}
