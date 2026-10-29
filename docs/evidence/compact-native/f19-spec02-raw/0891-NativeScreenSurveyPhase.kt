package com.saldovault.app

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.withTransaction
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.Instant

/** Explicit synthetic-emulator visual survey, run separately at normal and enlarged system fonts. */
class NativeScreenSurveyPhase {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<MainActivity>
    private lateinit var original:String
    private var appearance=emptyMap<String,DocumentRow?>()
    private val label get()=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel")).also { require(Regex("[a-z0-9-]{1,24}").matches(it)) }
    @Before fun prepare() {
        assertTrue("Dedicated synthetic emulator only",Build.HARDWARE in listOf("ranchu","goldfish"))
        check(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(!File(context.filesDir,"qa-ux01-survey/$label/${context.resources.configuration.fontScale}").exists()) { "Use a fresh survey label" }
        check(context.getSharedPreferences(AccessPlan.preferences,0).getInt("completed",0)==AccessPlan.version) { "Complete the actual first-run sheet before this survey" }
        runBlocking {
            val existing=repo.snapshot();check(existing.userAccounts().all { it.id in setOf("survey-egp","survey-eur") })
            check(existing.entries.all { it.idempotencyKey in setOf("opening:survey-egp","opening:survey-eur","survey-lunch-v1") })
            repo.seed();repo.setting("language","en");repo.setting("theme","dark");repo.setting("appLock","false");repo.setting("privacyScreen","false")
            repo.createAccount("Daily bank · البنك",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.DEBIT,null,"survey-egp")
            repo.createAccount("Euro savings · اليورو",Currency.EUR,AccountType.ASSET,10000,null,null,"survey-eur")
            repo.postPayment("survey-egp","food",3500,EntryKind.EXPENSE,"Lunch · الغداء",Instant.now(),key="survey-lunch-v1")
            repo.db.withTransaction {
                appearance=listOf("language","theme").associateWith { repo.dao.document("setting:$it") }
                original=repo.fingerprint()
            }
        }
        scenario=ActivityScenario.launch(MainActivity::class.java)
        ui.waitUntil(120000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
    }
    @After fun close()=runBlocking {
        if(::scenario.isInitialized)scenario.close()
        if(::original.isInitialized)repo.db.withTransaction {
            for((key,row)in appearance)if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row)
            assertEquals("Page survey changed non-appearance wallet data",original,repo.fingerprint())
        }
    }
    private fun capture(name:String) {
        ui.waitForIdle()
        ui.waitUntil(30000){instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString()==context.packageName}
        val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        val scale=context.resources.configuration.fontScale.toString()
        val file=File(context.filesDir,"qa-ux01-survey/$label/$scale/$name.png");file.parentFile!!.mkdirs()
        try { file.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
    }
    @Test fun categoryFixtureIsReady()=runBlocking {
        val state=repo.snapshot()
        assertEquals(setOf("survey-egp","survey-eur"),state.userAccounts().map { it.id }.toSet())
        assertEquals(3,state.entries.size);assertEquals(96500L,state.balance("survey-egp"));assertEquals(10000L,state.balance("survey-eur"))
        File(context.filesDir,"qa-f14-fixture-$label.json").writeText(org.json.JSONObject().put("fingerprint",repo.fingerprint()).put("entries",3).put("egp",96500).put("eur",10000).toString())
    }
    @Test fun nativePagesAndCurrencyDialogInBothLanguagesAndThemes() {
        val pages=listOf(
            Triple("voice","Voice diary","اليومية الصوتية"),Triple("review","Review inbox","مراجعة المعاملات"),
            Triple("rules","Read-only bank messages","رسائل البنك للقراءة فقط"),Triple("bills","Recurring expenses","المصروفات المتكررة"),
            Triple("categories","Categories & icons","الفئات والأيقونات"),Triple("budgets","Budgets","الميزانيات"),
            Triple("goals","Savings goals","أهداف الادخار"),Triple("rates","Currencies & rates","العملات وأسعار الصرف"),
            Triple("backup","Backup & restore","النسخ والاستعادة"),Triple("audit","Corrections & history","التصحيح والتاريخ"),
            Triple("settings","Settings","الإعدادات"))
        for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
            runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
            val ar=language=="ar";val prefix="$language-$theme"
            ui.waitUntil(30000){ui.onAllNodesWithText(if(ar)"السجل"else"Records").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithTag("nav-more").performClick()
            ui.onNodeWithContentDescription(if(ar)"الإعدادات"else"Settings").performClick()
            val appearance=if(theme=="dark"){if(ar)"أسود وذهبي"else"Black Gold"}else{if(ar)"أبيض لؤلؤي"else"Porcelain"}
            ui.waitUntil(30000){ui.onAllNodesWithText(appearance).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText(appearance).performScrollTo().assertIsDisplayed()
            capture("$prefix-mode-confirmation")
            ui.onNodeWithContentDescription(if(ar)"رجوع"else"Back").performClick()
            ui.onNodeWithTag("nav-more").assertIsSelected()
            for(tab in listOf("home","stats","accounts","more")) {
                ui.onNodeWithTag("nav-$tab").performClick();capture("$prefix-$tab")
                if(tab=="home") {
                    ui.onNodeWithText(if(ar)"شهري"else"Monthly").performClick();capture("$prefix-home-monthly")
                    ui.onNodeWithText(if(ar)"يومي"else"Daily").performClick()
                }
            }
            for((key,en,arabic) in pages) {
                ui.onNodeWithText(if(ar)arabic else en).performScrollTo().performClick()
                if(key=="voice")ui.onNodeWithText(if(ar)"إيقاف التسجيل"else"Stop recording").assertIsNotEnabled()
                capture("$prefix-$key-top")
                ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).onFirst()
                    .performTouchInput { swipeUp() };capture("$prefix-$key-lower")
                if(key=="voice") {
                    ui.onNodeWithText(if(ar)"تخزين الصوت"else"Audio storage").performScrollTo().performClick()
                    ui.onNodeWithText(if(ar)"حفظ مدة الاحتفاظ بالصوت"else"Save audio retention").performScrollTo().assertIsDisplayed()
                    ui.onNodeWithText(if(ar)"إخفاء التفاصيل"else"Hide details").performScrollTo().performClick()
                }
                if(key=="rates") {
                    ui.onNodeWithText(if(ar)"العملة الرئيسية"else"Main currency").performScrollTo().performClick()
                    listOf("EGP","EUR","USD").forEach { ui.onNode(hasText(it) and hasAnyAncestor(isDialog())).assertIsDisplayed() }
                    capture("$prefix-currency-dialog")
                    ui.onNodeWithText(if(ar)"إغلاق"else"Close").performClick()
                }
                ui.onNodeWithContentDescription(if(ar)"رجوع"else"Back").performClick()
                ui.onNodeWithTag("nav-more").assertIsSelected()
            }
        }
    }
}
