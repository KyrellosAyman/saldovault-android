package com.saldovault.app

import android.os.Build
import android.view.WindowManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Presentation-only checks on the archived two-entry CompactEntry wallet. */
class AmountPrivacyPhase {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var before:String
    private var settings=emptyMap<String,DocumentRow?>()
    private var scenario:ActivityScenario<MainActivity>?=null
    private var automationFlags:Int?=null
    private fun receipt(name:String):File {
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,24}").matches(label))
        return File(context.filesDir,"qa-amount-privacy/$label-$name.json").also { it.parentFile!!.mkdirs() }
    }
    @Before fun prepare():Unit=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val s=repo.snapshot();check(s.userAccounts().single().name=="Compact bank"&&s.entries.size==2)
        check(s.entries.map { it.kind }.toSet()==setOf(EntryKind.OPENING,EntryKind.EXPENSE))
        check(s.balance(s.userAccounts().single().id)==8750L)
        repo.db.withTransaction { before=repo.fingerprint();settings=listOf("language","theme","hideAmounts","privacyScreen").associateWith { repo.dao.document("setting:$it") } }
        val preimage=receipt("preimage");check(!preimage.exists())
        val original=JSONObject().put("fingerprint",before).put("settings",JSONArray(settings.map { (key,row)->JSONObject().put("key",key).put("absent",row==null).put("payload",row?.payload?:JSONObject.NULL).put("updatedAt",row?.updatedAt?:JSONObject.NULL) })).toString(2)
        java.io.FileOutputStream(preimage).use { it.write(original.toByteArray(Charsets.UTF_8));it.fd.sync() };check(preimage.readText(Charsets.UTF_8)==original)
        val automation=instrumentation.uiAutomation;automationFlags=automation.serviceInfo.flags
        automation.serviceInfo=automation.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
    }
    @After fun restore():Unit=runBlocking {
        try { try { scenario?.close() }finally { if(::before.isInitialized)repo.db.withTransaction {
            settings.forEach { (key,row)->if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row) }
            val after=repo.fingerprint();receipt("guard").writeText(JSONObject().put("before",before).put("after",after).put("walletUnchanged",before==after).toString(2));assertEquals(before,after)
        } } }finally { automationFlags?.let { saved->val automation=instrumentation.uiAutomation;automation.serviceInfo=automation.serviceInfo.apply { flags=saved } } }
    }
    @Test fun hiddenAmountsProtectRecordsAccountsEditorsAndRecents() {
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,24}").matches(label))
        val folder=File(context.filesDir,"qa-amount-privacy/$label");check(!folder.exists());check(folder.mkdirs())
        val observations=JSONArray()
        for(ar in listOf(false,true))for(dark in listOf(true,false)) {
            runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",if(dark)"dark"else"light");repo.setting("privacyScreen","false");repo.setting("hideAmounts","false") }
            scenario=ActivityScenario.launch(MainActivity::class.java)
            val hide=if(ar)"إخفاء المبالغ"else"Hide amounts";val show=if(ar)"إظهار المبالغ"else"Show amounts"
            ui.waitUntil(30000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithContentDescription(hide).assertIsDisplayed().assertIsOff()
            capture(folder,"records-visible-$ar-$dark")
            ui.onNodeWithContentDescription(hide).performClick()
            ui.waitUntil(30000){runBlocking { repo.snapshot().setting("hideAmounts","false")=="true" }}
            ui.onNodeWithContentDescription(show).assertIsDisplayed().assertIsOn()
            assertHidden()
            ui.onNodeWithTag("records-amount-2").performScrollTo().assertIsDisplayed()
            captureProtectedFixture(folder,"records-hidden-$ar-$dark")
            for(period in listOf("daily","calendar","weekly","monthly","total")) {
                ui.onNodeWithTag("records-period-$period").performScrollTo().performClick()
                assertHidden()
                for(index in 0..2)ui.onNodeWithTag("records-amount-$index").assertTextEquals((if(ar)"مخفي"else"Hidden")+" · EGP")
            }
            scenario!!.onActivity { assertTrue(it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE!=0) }
            ui.onNodeWithText(if(ar)"تحدث"else"Speak",substring=false).performScrollTo().performClick()
            ui.onNodeWithText(if(ar)"بدء التسجيل"else"Start recording",substring=false).assertIsDisplayed().assertIsEnabled()
            ui.onNodeWithText(if(ar)"إيقاف التسجيل"else"Stop recording",substring=false).assertIsDisplayed().assertIsNotEnabled()
            ui.onNodeWithTag("nav-home").performClick()
            ui.onNodeWithContentDescription(if(ar)"إضافة معاملة"else"Add entry").performClick()
            ui.onNodeWithText(if(ar)"أظهر المبالغ لفتح التفاصيل أو تعديلها."else"Show amounts to open or edit financial details.").assertIsDisplayed()
            ui.onNodeWithText(if(ar)"رجوع"else"Back",substring=false).performClick()
            ui.onNodeWithTag("nav-accounts").performClick();assertHidden()
            captureProtectedFixture(folder,"accounts-hidden-$ar-$dark")
            ui.onNodeWithTag("nav-stats").performClick()
            ui.onNodeWithText(if(ar)"أظهر المبالغ لفتح التفاصيل أو تعديلها."else"Show amounts to open or edit financial details.").assertIsDisplayed()
            ui.onNodeWithTag("nav-home").performClick();scenario!!.recreate()
            ui.waitUntil(30000){ui.onAllNodesWithContentDescription(show).fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty()};assertHidden()
            scenario!!.onActivity { assertTrue(it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE!=0) }
            captureRecentsAndReturn(folder,"recents-$ar-$dark")
            awaitAppWindow()
            ui.waitUntil(30000){ui.onAllNodesWithContentDescription(show).fetchSemanticsNodes(atLeastOneRootRequired=false).isNotEmpty()}
            awaitAppWindow()
            ui.onNodeWithContentDescription(show).performClick()
            ui.waitUntil(30000){runBlocking { repo.snapshot().setting("hideAmounts","false")=="false" }}
            ui.onNodeWithTag("nav-accounts").performClick()
            ui.onNodeWithTag("accounts-total").assertTextEquals(money(8750,Currency.EGP))
            scenario!!.onActivity { assertEquals(0,it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) }
            capture(folder,"accounts-revealed-$ar-$dark")
            observations.put(JSONObject().put("arabic",ar).put("dark",dark).put("fontScale",context.resources.configuration.fontScale).put("masked",true).put("secureEvenWithScreenshotsAllowed",true).put("testOnlyPixelCaptureFlagOverrideRestored",true).put("recreated",true).put("returnedViaNativeRecentsCardTap",true).put("revealedMinor",8750))
            scenario!!.close();scenario=null
        }
        File(folder,"observations.json").writeText(observations.toString(2))
    }
    private fun captureRecentsAndReturn(folder:File,name:String) {
        val automation=instrumentation.uiAutomation
        // The app-filtered package query can return Settings' fallback home instead of the actual launcher.
        val home=android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME")).use { it.readBytes().toString(Charsets.UTF_8) }
        val launcher=home.lineSequence().map { it.trim() }.single { Regex("""[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+""").matches(it) }.substringBefore('/')
        fun find(root:android.view.accessibility.AccessibilityNodeInfo?,label:String):android.view.accessibility.AccessibilityNodeInfo? {
            if(root==null)return null
            if(root.text?.toString()==label||root.contentDescription?.toString()==label)return root
            for(i in 0 until root.childCount)find(root.getChild(i),label)?.let { return it }
            return null
        }
        var lastWindows=JSONArray()
        fun current():Pair<android.graphics.Rect,JSONObject>? {
            automation.clearCache()
            val windows=automation.windows
            lastWindows=JSONArray(windows.map { w->val r=w.root;JSONObject().put("type",w.type).put("active",w.isActive).put("focused",w.isFocused).put("package",r?.packageName).put("appCard",find(r,"SaldoVault")!=null).put("screenshot",find(r,"Screenshot")!=null).put("select",find(r,"Select")!=null) })
            val window=windows.singleOrNull { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION&&it.isActive&&it.isFocused&&it.root?.packageName?.toString()==launcher }?:return null
            val root=window.root;val app=find(root,"SaldoVault")?:return null
            if(find(root,"Screenshot")==null||find(root,"Select")==null)return null
            val card=android.graphics.Rect().also(app::getBoundsInScreen);val bounds=android.graphics.Rect().also(window::getBoundsInScreen)
            if(card.isEmpty||!bounds.contains(card))return null
            return card to JSONObject().put("package",launcher).put("windowId",window.id).put("active",window.isActive).put("focused",window.isFocused).put("windowBounds",bounds.toShortString()).put("appCard",card.toShortString()).put("screenshotAndSelectPresent",true)
        }
        android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input keyevent 187")).use { check(it.readBytes().isEmpty()) }
        var before:Pair<android.graphics.Rect,JSONObject>?=null
        try { ui.waitUntil(10000){before=current();before!=null} }catch(failure:Throwable) {
            File(folder,"$name-failure-window.json").writeText(JSONObject().put("expectedLauncher",launcher).put("windows",lastWindows).put("activePackage",automation.rootInActiveWindow?.packageName).toString(2))
            automation.takeScreenshot()?.let { image->try { File(folder,"$name-failure.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() } }
            throw failure
        }
        val image=ui.stableNativeScreenshot(automation)
        try { File(folder,"$name.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
        val after=requireNotNull(current()) { "Recents lost native ownership during capture" };assertEquals(before!!.first,after.first)
        val hit=after.first;val minimum=48*context.resources.displayMetrics.density
        check(hit.width()>=minimum&&hit.height()>=minimum)
        File(folder,"$name-window.json").writeText(JSONObject().put("before",before!!.second).put("after",after.second).put("returnAction","OS tap on observed SaldoVault Recents card").toString(2))
        android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input tap ${hit.centerX()} ${hit.centerY()}")).use { check(it.readBytes().isEmpty()) }
    }
    private fun assertHidden() {
        for(minor in listOf(1250L,-1250L,8750L,10000L))ui.onAllNodesWithText(money(minor,Currency.EGP),substring=true).assertCountEquals(0)
        ui.onAllNodesWithText(money(10000,Currency.EGP,signed=true),substring=true).assertCountEquals(0)
        val cards=ui.onAllNodes(SemanticsMatcher("Entry cards"){it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("entry-")==true}).fetchSemanticsNodes().size
        val ar=runBlocking { repo.snapshot().setting("language","en")=="ar" }
        ui.onAllNodesWithText(if(ar)"التفاصيل مخفية"else"Details hidden",substring=false).assertCountEquals(cards)
    }
    private fun capture(folder:File,name:String) {
        val beforeWindow=awaitAppWindow()
        val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        try { File(folder,"$name.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
        File(folder,"$name-window.json").writeText(JSONObject().put("before",beforeWindow).put("after",awaitAppWindow()).toString(2))
    }
    private fun awaitAppWindow():JSONObject {
        var result:JSONObject?=null
        ui.waitUntil(10000) {
            var focused=false;var task=-1;scenario!!.onActivity { focused=it.hasWindowFocus();task=it.taskId }
            val automation=instrumentation.uiAutomation
            val window=automation.windows.filter { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION&&it.isFocused&&it.isActive&&it.root?.packageName?.toString()==context.packageName }.singleOrNull()
            if(focused&&window!=null&&automation.rootInActiveWindow?.packageName?.toString()==context.packageName) {
                val bounds=android.graphics.Rect();window.getBoundsInScreen(bounds)
                result=JSONObject().put("package",context.packageName).put("taskId",task).put("activityFocused",true).put("windowFocused",true).put("windowActive",true).put("bounds",bounds.toShortString());true
            }else false
        }
        return requireNotNull(result)
    }
    private fun captureProtectedFixture(folder:File,name:String) {
        // Only the synthetic fixture permits these pixels; the actual Recents check stays protected.
        scenario!!.onActivity { assertTrue(it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE!=0);it.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        try { capture(folder,name) }finally { scenario!!.onActivity { it.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) } }
        scenario!!.onActivity { assertTrue(it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE!=0) }
    }
    @Test fun invalidAmountPrivacyCannotChangeSettingsOrRestoreWallet():Unit=runBlocking {
        val original=repo.fingerprint()
        assertTrue(runCatching { repo.setting("hideAmounts","yes") }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(original,repo.fingerprint())
        val bytes=repo.exportJson()
        val archive=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) }
        val documents=archive.getJSONArray("documents")
        val old=(0 until documents.length()).map(documents::getJSONObject).firstOrNull { it.getString("id")=="setting:hideAmounts" }
        if(old!=null)old.put("payload","yes")else documents.put(JSONObject().put("id","setting:hideAmounts").put("kind","setting").put("payload","yes").put("updatedAt",1))
        val invalid=archive.toString().toByteArray(Charsets.UTF_8)
        try { assertTrue(runCatching { repo.restoreJson(invalid) }.exceptionOrNull() is IllegalArgumentException) }finally { invalid.fill(0) }
        assertEquals(original,repo.fingerprint())
    }
    @Test fun pendingPrivacyWriteKeepsImmediateScreenshotProtection() {
        runBlocking { repo.setting("language","en");repo.setting("theme","dark");repo.setting("privacyScreen","false");repo.setting("hideAmounts","false") }
        scenario=ActivityScenario.launch(MainActivity::class.java)
        ui.waitUntil(30000){ui.onAllNodesWithContentDescription("Hide amounts").fetchSemanticsNodes().isNotEmpty()}
        val held=kotlinx.coroutines.CompletableDeferred<Unit>();val release=kotlinx.coroutines.CompletableDeferred<Unit>()
        val job=kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            repo.db.withTransaction { held.complete(Unit);release.await() }
        }
        try {
            runBlocking { kotlinx.coroutines.withTimeout(5000){held.await()} }
            ui.onNodeWithContentDescription("Hide amounts").performClick()
            ui.waitUntil(10000) { var busy=false;scenario!!.onActivity { busy=androidx.lifecycle.ViewModelProvider(it)[VaultModel::class.java].busy.value };busy }
            ui.waitForIdle()
            scenario!!.onActivity {
                val model=androidx.lifecycle.ViewModelProvider(it)[VaultModel::class.java]
                assertEquals("false",model.state.value!!.setting("hideAmounts","false"))
                assertTrue(it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE!=0)
            }
        }finally { release.complete(Unit);runBlocking { job.join() } }
        ui.waitUntil(10000){runBlocking { repo.snapshot().setting("hideAmounts","false")=="true" }}
        scenario!!.onActivity { assertTrue(it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE!=0) }
    }
    @Test fun privateSearchRemainsMaskedUntilExplicitReveal() {
        runBlocking { repo.setting("language","en");repo.setting("privacyScreen","false");repo.setting("hideAmounts","false") }
        scenario=ActivityScenario.launch(MainActivity::class.java)
        ui.waitUntil(30000){ui.onAllNodesWithText("Search entries").fetchSemanticsNodes().isNotEmpty()}
        val query="12.5 EGP private search"
        ui.onNodeWithText("Search entries").performScrollTo().performTextReplacement(query)
        ui.onNodeWithText("Search entries").performImeAction()
        ui.onNodeWithContentDescription("Hide amounts").performClick()
        ui.waitUntil(10000){runBlocking { repo.snapshot().setting("hideAmounts","false")=="true" }}
        ui.onAllNodesWithText(query,substring=true).assertCountEquals(0)
        ui.onAllNodesWithText("Search entries",substring=false).assertCountEquals(0)
        ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onAllNodesWithText(query,substring=true).assertCountEquals(0)
        ui.onNodeWithContentDescription("Show amounts").performClick()
        ui.waitUntil(10000){ui.onAllNodesWithText("Search entries").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("Search entries").assertTextContains(query)
    }
    @Test fun localizedOpeningSearchRetainsRawNotesAcrossAllViews() {
        val original=runBlocking { repo.snapshot() };val opening=original.entries.single { it.kind==EntryKind.OPENING }
        assertEquals("Opening balance",opening.note);val observations=JSONArray()
        for(ar in listOf(false,true))for(dark in listOf(true,false)) {
            runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",if(dark)"dark"else"light");repo.setting("privacyScreen","false");repo.setting("hideAmounts","false") }
            scenario=ActivityScenario.launch(MainActivity::class.java)
            val field=if(ar)"البحث في المعاملات"else"Search entries";val localized=if(ar)"الرصيد الافتتاحي"else"Opening balance"
            ui.waitUntil(30000){ui.onAllNodesWithText(field).fetchSemanticsNodes().isNotEmpty()}
            for(query in listOf(localized,"Opening balance").distinct()) {
                ui.onNodeWithText(field).performScrollTo().performTextReplacement(query)
                ui.onNodeWithText(field).performImeAction()
                for(view in listOf("daily","calendar","weekly","monthly","total")) {
                    ui.onNodeWithTag("records-period-$view").performScrollTo().performClick()
                    val cards=ui.onAllNodes(SemanticsMatcher("Entry card"){it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("entry-")==true}).fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag] }.toSet()
                    assertEquals(setOf("entry-${opening.id}"),cards)
                    ui.onNode(hasText(localized) and hasAnyAncestor(hasTestTag("entry-${opening.id}")),useUnmergedTree=true).assertExists()
                    for(i in 0..2)ui.onNodeWithTag("records-amount-$i").assertTextEquals(money(0,Currency.EGP))
                    if(view=="total")ui.onNodeWithTag("records-current-valuation").assertTextEquals(money(8750,Currency.EGP))
                }
                observations.put(JSONObject().put("arabic",ar).put("dark",dark).put("fontScale",context.resources.configuration.fontScale).put("query",query).put("allFiveViewsSelectOnlyOpening",true).put("nativeBalanceMinor",8750))
            }
            assertEquals(original.accounts,runBlocking { repo.snapshot().accounts });assertEquals(original.entries,runBlocking { repo.snapshot().entries })
            scenario!!.close();scenario=null
        }
        receipt("localized-search").writeText(observations.toString(2))
    }
}
