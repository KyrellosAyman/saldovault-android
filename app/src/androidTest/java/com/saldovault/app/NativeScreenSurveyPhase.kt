package com.saldovault.app

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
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
    @Before fun prepare() {
        assertTrue("Dedicated synthetic emulator only",Build.HARDWARE in listOf("ranchu","goldfish"))
        runBlocking {
            repo.seed();repo.setting("language","en");repo.setting("theme","dark");repo.setting("appLock","false");repo.setting("privacyScreen","false")
            repo.createAccount("Daily bank · البنك",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.DEBIT,null,"survey-egp")
            repo.createAccount("Euro savings · اليورو",Currency.EUR,AccountType.ASSET,10000,null,null,"survey-eur")
            repo.postPayment("survey-egp","food",3500,EntryKind.EXPENSE,"Lunch · الغداء",Instant.now())
        }
        scenario=ActivityScenario.launch(MainActivity::class.java)
        ui.waitUntil(120000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
    }
    @After fun close(){if(::scenario.isInitialized)scenario.close()}
    private fun capture(name:String) {
        ui.waitForIdle()
        ui.waitUntil(30000){instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString()==context.packageName}
        // Native window animations can continue after Compose becomes idle.
        var image=instrumentation.uiAutomation.takeScreenshot()
        assertNotNull("Native screenshot missing",image)
        ui.waitUntil(10000) {
            android.os.SystemClock.sleep(150)
            val next=instrumentation.uiAutomation.takeScreenshot()
            assertNotNull("Native screenshot missing",next)
            val settled=image.sameAs(next);image.recycle();image=next;settled
        }
        val scale=context.resources.configuration.fontScale.toString()
        val file=File(context.filesDir,"qa-dev13/$scale/$name.png");file.parentFile!!.mkdirs()
        file.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,it)) };image.recycle()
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
            for(tab in listOf("home","stats","accounts","more")) {
                ui.onNodeWithTag("nav-$tab").performClick();capture("$prefix-$tab")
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
