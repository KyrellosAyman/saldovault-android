package com.saldovault.app

import androidx.compose.ui.test.*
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
        ui.onNodeWithText(text).performScrollTo().performClick()
        ui.onNodeWithText("Correct transaction").performScrollTo().performClick()
        ui.onNodeWithText("Amount in account currency · EGP").performScrollTo().performTextReplacement("30")
        ui.onNodeWithText("Tags · optional · comma separated").performScrollTo().performTextInput("رحلة, VIP")
        ui.onNodeWithText("Correction reason").performScrollTo().performTextInput("Bank receipt correction")
        ui.onNodeWithText("Save",substring=false).performClick()
        ui.waitUntil(30000){runBlocking { repo.snapshot().entries.any { it.note==text&&it.kind==EntryKind.EXPENSE&&it.idempotencyKey.startsWith("correction:") } }}
        runBlocking { val s=repo.snapshot();val e=s.entries.first { it.note==text&&it.kind==EntryKind.EXPENSE&&it.idempotencyKey.startsWith("correction:") };assertEquals(listOf("رحلة","VIP"),s.tags(e.id));assertEquals(-3000L,e.postings.first { it.accountId=="ui-personal-bank" }.signedMinor) }
    }
    @Test fun balanceHistoryHasNativeCurrencyChoiceAndDailyValues() {
        ui.waitUntil(120000){ui.onAllNodesWithText("Statistics").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("Statistics").performClick();ui.onNodeWithText("Report",substring=false).performClick();ui.onNodeWithText("Balance history").performClick()
        ui.onNodeWithText("Account",substring=false).performClick();ui.onNodeWithText("UI personal bank · EGP").performClick()
        ui.onNodeWithText("Daily closing balances").performScrollTo().assertIsDisplayed()
    }
    @Test fun splitCorrectionEditorRetainsAllThreeCategoryParts() {
        val suffix=java.util.UUID.randomUUID().toString();val text="UI split "+suffix.take(6)
        runBlocking { repo.split("ui-personal-bank",listOf("food" to 1000L,"transport" to 2000L,"groceries" to 3000L),text,Instant.now(),suffix) }
        ui.waitUntil(120000){ui.onAllNodesWithText("Search entries").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("Search entries").performScrollTo().performTextInput(text);ui.onNodeWithText(text).performScrollTo().performClick();ui.onNodeWithText("Correct transaction").performScrollTo().performClick()
        ui.onNodeWithText("Correct split purchase").assertIsDisplayed()
        ui.onAllNodesWithText("Amount · EGP")[0].performScrollTo().performTextReplacement("15")
        ui.onNodeWithText("Correction reason").performScrollTo().performTextInput("Three-part receipt")
        ui.onNodeWithText("Save",substring=false).performClick()
        ui.waitUntil(30000){runBlocking { repo.snapshot().entries.any { it.note==text&&it.idempotencyKey.startsWith("correction:") } }}
        runBlocking { val e=repo.snapshot().entries.first { it.note==text&&it.idempotencyKey.startsWith("correction:") };assertEquals(4,e.postings.size);assertEquals(-6500L,e.postings.first { it.accountId=="ui-personal-bank" }.signedMinor) }
    }

}
