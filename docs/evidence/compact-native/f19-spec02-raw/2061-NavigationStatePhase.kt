package com.saldovault.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.withTransaction
import com.saldovault.app.data.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Read-only navigation on the dedicated synthetic survey wallet. */
class NavigationStatePhase {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var original:String
    private var appearance=emptyMap<String,DocumentRow?>()
    private var scenario:ActivityScenario<MainActivity>?=null
    @Before fun prepare():Unit=runBlocking {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
        check(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(repo.snapshot().userAccounts().map { it.id }.toSet()==setOf("survey-egp","survey-eur"))
        repo.db.withTransaction {
            original=repo.fingerprint()
            appearance=listOf("language","theme").associateWith { repo.dao.document("setting:$it") }
        }
    }
    @After fun close():Unit=runBlocking {
        try { scenario?.close() }finally {
            if(::original.isInitialized)repo.db.withTransaction {
                for((key,row)in appearance)if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row)
                assertEquals(original,repo.fingerprint())
            }
        }
    }
    @Test fun recordsScopeSurvivesSettingsRecreationAndTabReturn() {
        for(ar in listOf(false,true))for(dark in listOf(true,false)) {
            runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",if(dark)"dark"else"light") }
            scenario=ActivityScenario.launch(MainActivity::class.java)
            val search=if(ar)"البحث في المعاملات"else"Search entries"
            ui.waitUntil(30000){ui.onAllNodesWithText(search).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithTag("records-period-calendar").performClick()
            ui.onNodeWithText(search).performScrollTo().performTextReplacement("Lunch")
            ui.onNodeWithText(search).performImeAction()
            val zone=runBlocking { repo.snapshot().homeZone() }
            val month=java.time.YearMonth.now(zone).minusMonths(1).format(java.time.format.DateTimeFormatter.ofPattern("LLLL yyyy",java.util.Locale.forLanguageTag(if(ar)"ar"else"en")))
            val previous=ui.onNodeWithContentDescription(if(ar)"الشهر السابق"else"Previous month")
            val beforeBounds=previous.fetchSemanticsNode().boundsInRoot
            val displayedBefore=runCatching { previous.assertIsDisplayed() }.isSuccess
            previous.performScrollTo().assertIsDisplayed()
            val afterBounds=previous.fetchSemanticsNode().boundsInRoot
            val run=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
            require(Regex("[a-z0-9-]{1,24}").matches(run))
            val target=File(context.filesDir,"qa-navigation/$run/month-target-${context.resources.configuration.fontScale}-$ar-$dark.json")
            target.parentFile!!.mkdirs();check(!target.exists())
            target.writeText(org.json.JSONObject().put("expectedMonth",month).put("displayedBefore",displayedBefore).put("beforeBounds",beforeBounds.toString()).put("afterBounds",afterBounds.toString()).put("displayedAfter",true).toString(2))
            previous.performClick()
            ui.waitUntil(30000){ui.onAllNodesWithTag("records-month").fetchSemanticsNodes().singleOrNull()?.config?.get(androidx.compose.ui.semantics.SemanticsProperties.Text)?.singleOrNull()?.text==month}
            ui.onNodeWithTag("records-month").assertTextEquals(month)
            ui.onNodeWithContentDescription(if(ar)"الإعدادات"else"Settings").performClick()
            scenario!!.recreate()
            ui.waitUntil(30000){ui.onAllNodesWithText(if(ar)"المظهر"else"Appearance").fetchSemanticsNodes().isNotEmpty()}
            instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            ui.waitUntil(30000){ui.onAllNodesWithText(search).fetchSemanticsNodes().isNotEmpty()}
            assertScope(search,month)
            for(tab in listOf("stats","accounts","more")) {
                ui.onNodeWithTag("nav-$tab").performClick().assertIsSelected()
                ui.onNodeWithContentDescription(if(ar)"الإعدادات"else"Settings").performClick()
                scenario!!.recreate()
                ui.waitUntil(30000){ui.onAllNodesWithText(if(ar)"المظهر"else"Appearance").fetchSemanticsNodes().isNotEmpty()}
                ui.onNodeWithContentDescription(if(ar)"رجوع"else"Back").performClick()
                ui.onNodeWithTag("nav-$tab").assertIsSelected()
                ui.onNodeWithTag("nav-home").performClick()
                assertScope(search,month)
            }
            val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
            require(Regex("[a-z0-9-]{1,24}").matches(label))
            val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
            val file=File(context.filesDir,"qa-navigation/$label/${context.resources.configuration.fontScale}-$ar-$dark.png")
            file.parentFile!!.mkdirs();check(!file.exists())
            try { file.outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
            scenario!!.close();scenario=null
        }
    }
    @Test fun actualCsvPickerCancellationPreservesBackupDraft() {
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
        require(Regex("[a-z0-9-]{1,24}").matches(label))
        for(ar in listOf(false,true))for(dark in listOf(true,false)) {
            runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",if(dark)"dark"else"light") }
            scenario=ActivityScenario.launch(MainActivity::class.java)
            ui.waitUntil(30000){ui.onAllNodesWithTag("nav-more").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithTag("nav-more").performClick()
            ui.onNodeWithText(if(ar)"النسخ والاستعادة"else"Backup & restore").performScrollTo().performClick()
            val secretLabel=if(ar)"سر الاستعادة · ١٢ حرفاً أو أكثر"else"Recovery secret · 12+ characters"
            val secret="Synthetic navigation 2026"
            ui.onNodeWithText(secretLabel).performScrollTo().performTextInput(secret)
            ui.onNodeWithText(secretLabel).performImeAction()
            ui.onNodeWithText(if(ar)"الاستيراد والتصدير"else"Import & export").performScrollTo().performClick()
            ui.onNodeWithText(if(ar)"استيراد CSV للمعاملات · معاينة أولاً"else"Import transaction CSV · preview first").performScrollTo().performClick()
            ui.waitUntil(30000){instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString() in setOf("com.google.android.documentsui","com.android.documentsui")}
            val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
            val file=File(context.filesDir,"qa-navigation/$label/picker-${context.resources.configuration.fontScale}-$ar-$dark.png")
            file.parentFile!!.mkdirs();check(!file.exists())
            try { file.outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
            instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            ui.waitUntil(30000){instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString()==context.packageName}
            ui.onNodeWithTag("nav-more").assertIsSelected()
            ui.onNodeWithText(secretLabel).performScrollTo().assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.InputText,androidx.compose.ui.text.AnnotatedString(secret)))
            scenario!!.recreate()
            ui.waitUntil(30000){ui.onAllNodesWithText(secretLabel).fetchSemanticsNodes().isNotEmpty()}
            // Recovery secrets deliberately stay in memory rather than saved-instance state.
            ui.onNodeWithText(secretLabel).assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.InputText,androidx.compose.ui.text.AnnotatedString("")))
            ui.onNodeWithContentDescription(if(ar)"رجوع"else"Back").performClick()
            ui.onNodeWithTag("nav-more").assertIsSelected()
            scenario!!.close();scenario=null
        }
    }
    @Test fun statisticsFiltersSurviveSettingsAndEveryTab() {
        for(ar in listOf(false,true))for(dark in listOf(true,false)) {
            runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",if(dark)"dark"else"light") }
            scenario=ActivityScenario.launch(MainActivity::class.java)
            ui.waitUntil(30000){ui.onAllNodesWithTag("nav-stats").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithTag("nav-stats").performClick()
            ui.onNodeWithTag("report-filters").performClick()
            ui.onNodeWithText(if(ar)"الفئة"else"Category",substring=false).performScrollTo().performClick()
            val category=runBlocking { repo.snapshot().categoryRows().single { it.id=="transport" } }
            val name=categoryName(category,ar)
            ui.onNodeWithText(name,substring=false).performScrollTo().performClick()
            val from=if(ar)"من · سنة-شهر-يوم"else"From · YYYY-MM-DD"
            ui.onNodeWithText(from).performScrollTo().performTextReplacement("2025-01-01")
            ui.onNodeWithText(from).performImeAction()
            ui.onNodeWithTag("report-filters").performScrollTo().performClick()
            val period=ui.onNodeWithTag("report-period").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].single().text
            for(tab in listOf("home","accounts","more")) {
                ui.onNodeWithTag("nav-$tab").performClick()
                ui.onNodeWithTag("nav-stats").performClick()
                ui.onNodeWithTag("report-period").assertTextEquals(period)
                ui.onNodeWithTag("report-active-filters").assertTextEquals(name)
                ui.onNodeWithTag("report-amount-1",useUnmergedTree=true).assertTextEquals(money(0,com.saldovault.core.Currency.EGP))
                ui.onNodeWithText(from).assertDoesNotExist()
            }
            ui.onNodeWithContentDescription(if(ar)"الإعدادات"else"Settings").performClick()
            scenario!!.recreate()
            ui.waitUntil(30000){ui.onAllNodesWithText(if(ar)"المظهر"else"Appearance").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithContentDescription(if(ar)"رجوع"else"Back").performClick()
            ui.onNodeWithTag("report-period").assertTextEquals(period)
            ui.onNodeWithTag("report-active-filters").assertTextEquals(name)
            ui.onNodeWithTag("report-filters").performClick()
            ui.onNodeWithText(from).performScrollTo().assertTextContains("2025-01-01")
            scenario!!.close();scenario=null
        }
    }
    @Test fun selectedCalendarDaySurvivesTabReturnAndRecreation() {
        for(ar in listOf(false,true))for(dark in listOf(true,false)) {
            runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",if(dark)"dark"else"light") }
            scenario=ActivityScenario.launch(MainActivity::class.java)
            ui.waitUntil(30000){ui.onAllNodesWithTag("records-period-calendar").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithTag("records-period-calendar").performClick()
            ui.onNodeWithTag("records-day-1").performScrollTo().performClick()
            ui.onNodeWithTag("nav-accounts").performClick()
            ui.onNodeWithTag("nav-home").performClick()
            ui.onNodeWithTag("records-day-1").assertIsSelected()
            scenario!!.recreate()
            ui.waitUntil(30000){ui.onAllNodesWithTag("records-day-1").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithTag("records-day-1").assertIsSelected()
            scenario!!.close();scenario=null
        }
    }
    @Test fun rotationKeepsSettingsOriginAndSelectedScopes() {
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
        require(Regex("[a-z0-9-]{1,24}").matches(label))
        for(ar in listOf(false,true))for(dark in listOf(true,false)) {
            runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",if(dark)"dark"else"light") }
            scenario=ActivityScenario.launch(MainActivity::class.java)
            try {
                ui.waitUntil(30000){ui.onAllNodesWithTag("records-period-calendar").fetchSemanticsNodes().isNotEmpty()}
                ui.onNodeWithTag("records-period-calendar").performClick()
                ui.onNodeWithTag("records-day-1").performScrollTo().performClick().assertIsSelected()
                val search=if(ar)"البحث في المعاملات"else"Search entries"
                ui.onNodeWithText(search).performScrollTo().performTextReplacement("Lunch")
                ui.onNodeWithText(search).performImeAction()
                ui.onNodeWithTag("records-day-1").assertIsSelected()
                for(tab in listOf("home","stats","accounts","more")) {
                    ui.onNodeWithTag("nav-$tab").performClick()
                    ui.onNodeWithContentDescription(if(ar)"الإعدادات"else"Settings").performClick()
                    rotateSettings(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,android.content.res.Configuration.ORIENTATION_LANDSCAPE,ar)
                    instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                    // The bottom tab remains present on Settings; wait for the returned toolbar.
                    ui.waitUntil(30000){ui.onAllNodesWithContentDescription(if(ar)"الإعدادات"else"Settings").fetchSemanticsNodes().isNotEmpty()}
                    ui.onNodeWithTag("nav-$tab").assertIsSelected()
                    if(tab=="home") {
                        ui.onNodeWithTag("records-day-1").assertIsSelected()
                        ui.onNodeWithText(search).assertTextContains("Lunch")
                    }
                    val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
                    val file=File(context.filesDir,"qa-navigation/$label/rotation-${context.resources.configuration.fontScale}-$ar-$dark-$tab.png")
                    file.parentFile!!.mkdirs();check(!file.exists())
                    try { file.outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
                    ui.onNodeWithContentDescription(if(ar)"الإعدادات"else"Settings").performClick()
                    rotateSettings(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,android.content.res.Configuration.ORIENTATION_PORTRAIT,ar)
                    ui.onNodeWithContentDescription(if(ar)"رجوع"else"Back").performClick()
                    ui.waitUntil(30000){ui.onAllNodesWithContentDescription(if(ar)"الإعدادات"else"Settings").fetchSemanticsNodes().isNotEmpty()}
                    ui.onNodeWithTag("nav-$tab").assertIsSelected()
                }
            }finally { scenario?.onActivity { it.requestedOrientation=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED } }
            scenario!!.close();scenario=null
        }
    }
    private fun rotateSettings(request:Int,orientation:Int,ar:Boolean) {
        var previous:MainActivity?=null
        scenario!!.onActivity { previous=it;it.requestedOrientation=request }
        ui.waitUntil(30000) {
            var focused=false
            scenario!!.onActivity { focused=it!==previous&&it.resources.configuration.orientation==orientation&&it.hasWindowFocus() }
            focused&&ui.onAllNodesWithText(if(ar)"المظهر"else"Appearance").fetchSemanticsNodes().isNotEmpty()
        }
        ui.waitForIdle()
    }
    private fun assertScope(search:String,month:String) {
        ui.onNodeWithTag("nav-home").assertIsSelected()
        ui.onNodeWithTag("records-month").assertTextEquals(month)
        ui.onNodeWithTag("records-period-calendar").assertIsSelected()
        ui.onNodeWithText(search).assertTextContains("Lunch")
    }
}
