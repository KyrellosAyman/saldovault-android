package com.saldovault.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.getOrNull
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class NewScreensTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private val repo get()=(InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as VaultApp).repository
    @Before fun prepare()=runBlocking { repo.seed();repo.setting("language","en");repo.setting("theme","dark");repo.setting("currency","EGP");repo.setting("appLock","false");repo.setting("privacyScreen","false") }
    @Test fun categoryStudioSearchesNativeIconsAndSavesBilingualCategory() {
        ui.waitUntil(120000){ui.onAllNodesWithText("More").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("More").performClick();ui.onNodeWithText("Categories & icons").performScrollTo().performClick();ui.onNodeWithText("New category").performClick()
        val suffix=java.util.UUID.randomUUID().toString().take(6);val name="Travel test "+suffix;val arabic="سفر تجريبي "+suffix
        ui.onNodeWithText("English name").performTextInput(name)
        ui.onNodeWithText("English name").assertTextContains(name)
        ui.onNodeWithText("Arabic name").performTextInput(arabic)
        ui.onNodeWithText("Arabic name").assertTextContains(arabic)
        ui.onNodeWithText("Accent · #RRGGBB").performScrollTo().performTextReplacement("#12AB34")
        ui.onNodeWithText("Choose an icon").performScrollTo().performClick()
        ui.onNodeWithText("Search in Arabic or English").performTextInput("Wallet")
        ui.onNode(hasText("Wallet") and hasClickAction() and !hasSetTextAction()).performClick();ui.onNodeWithText("Save",substring=false).performClick()
        try {
            ui.waitUntil(20000){runBlocking { repo.snapshot().categoryRows().any { it.english==name&&it.arabic==arabic&&it.icon=="lucide:wallet"&&it.accent=="#12AB34" } }}
        }catch(failure:androidx.compose.ui.test.ComposeTimeoutException) {
            val diagnostic=runCatching {
                val actual=runBlocking { repo.snapshot().categoryRows().filter { it.english.contains(suffix)||it.arabic.contains(suffix) }.map { Triple(it.english,it.arabic,it.icon) } }
                val fields=ui.onAllNodes(hasSetTextAction(),useUnmergedTree=true).fetchSemanticsNodes().map { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.EditableText)?.text }
                var message:String?=null
                ui.runOnUiThread { message=androidx.lifecycle.ViewModelProvider(ui.activity)[VaultModel::class.java].message.value }
                "matching=$actual; fields=$fields; message=$message"
            }.getOrElse { "Diagnostic failed: ${it.javaClass.simpleName}" }
            throw AssertionError("Category save timed out: expected=$name/$arabic/lucide:wallet; $diagnostic",failure)
        }
        ui.waitUntil(10000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()}
        ui.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("category-search"))).performTextReplacement(name)
        ui.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("category-search"))).performImeAction()
        ui.onNode(hasText(name) and !hasSetTextAction()).assertIsDisplayed()
    }
    @Test fun historicalReportConvertsEuroAndShowsAccountFilter() {
        runBlocking {
            repo.createAccount("Report Euro",Currency.EUR,AccountType.ASSET,100000,PaymentMethod.DEBIT,null,"report-euro")
            val now=Instant.now();repo.saveFx(FxSnapshot("report-rate","synthetic",now,now,null,mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal.ONE,Currency.EGP to BigDecimal("50"))))
            repo.postPayment("report-euro","food",2500,EntryKind.EXPENSE,"Report dinner",now,"report-dinner")
        }
        ui.waitUntil(120000){ui.onAllNodesWithText("Statistics").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("Statistics").performClick();ui.onNodeWithText("Filters",substring=false).performClick();ui.onNodeWithText("Account",substring=false).performScrollTo().performClick()
        ui.onNodeWithText("Report Euro · EUR").performScrollTo().assertIsDisplayed().performClick()
        ui.waitUntil(30000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()}
        ui.onNode(hasText("Report Euro · EUR") and hasClickAction()).assertIsDisplayed()
        ui.onNodeWithText("Hide filters",substring=false).performScrollTo().performClick()
        ui.onNodeWithTag("report-amount-1",useUnmergedTree=true).performScrollTo().assert(hasVisibleText("1250 EGP"))
        ui.onNodeWithText("Print / save report as PDF").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Report dinner").performScrollTo().assertIsDisplayed()
    }
}
