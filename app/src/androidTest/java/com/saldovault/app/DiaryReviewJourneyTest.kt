package com.saldovault.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.CaptureService
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.UUID

/** Runs the actual Review inbox controls and reads the resulting encrypted ledger. */
@RunWith(AndroidJUnit4::class)
class DiaryReviewJourneyTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private val repo get()=(InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as VaultApp).repository

    @Test fun createMissingAccountAndCategoryFromReviewThenConfirmExactlyOnce() {
        val suffix=UUID.randomUUID().toString().take(6).filter(Char::isLetter).ifBlank { "qa" }
        val wallet="Travel Wallet "+suffix
        val category="piano lessons "+suffix
        val transcript="I paid 25 USD for "+category+" from my "+wallet
        val sourceId="voice:ui-diary-"+UUID.randomUUID()
        val evidenceId="source:"+FinancialParser.fingerprint(sourceId)
        runBlocking {
            repo.seed()
            repo.setting("language","en")
            repo.setting("theme","dark")
            repo.setting("appLock","false")
            repo.setting("privacyScreen","false")
            assertEquals(1,CaptureService(repo).ingest(transcript,sourceId,replaceDraft=true))
        }
        ui.waitUntil(120000){ui.onAllNodesWithText("More",useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("More").performClick()
        ui.onNodeWithText("Review inbox").performScrollTo().performClick()
        val addAccount=ui.onNodeWithTag("draft-create-account")
        ui.waitUntil(60000){ui.onAllNodes(hasTestTag("draft-create-account") and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("Suggested account: "+wallet).assertExists()
        addAccount.performScrollTo().performClick()
        ui.onNodeWithText("Create payment account").assertIsDisplayed()
        ui.onNode(hasText(wallet) and hasSetTextAction()).assertExists()
        ui.onNodeWithText("Account type").performClick()
        ui.onNodeWithText("Bank / debit").performClick()
        ui.onNodeWithText("Save",substring=false).performClick()
        ui.waitUntil(60000){runBlocking { repo.snapshot().accounts.any { it.name==wallet&&it.currency=="USD" } }}
        val account=runBlocking { repo.snapshot().accounts.single { it.name==wallet } }
        ui.onNodeWithText("Suggested category: "+category).assertExists()
        ui.onNodeWithTag("draft-create-category").performScrollTo().performClick()
        ui.onNodeWithText("Create expense category").assertIsDisplayed()
        ui.onNode(hasText(category) and hasSetTextAction()).assertExists()
        ui.onNodeWithText("Save",substring=false).performClick()
        ui.waitUntil(60000){runBlocking { repo.snapshot().categoryRows().any { it.english==category } }}
        val categoryId=runBlocking { repo.snapshot().categoryRows().single { it.english==category }.id }
        assertTrue(runBlocking { repo.snapshot().entries.none { it.evidenceId==evidenceId } })
        val confirm=ui.onNodeWithText("Confirm actual entry",substring=false)
        ui.waitUntil(60000){ui.onAllNodes(hasText("Confirm actual entry") and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
        confirm.performScrollTo().performClick()
        ui.waitUntil(60000){runBlocking { repo.snapshot().entries.any { it.evidenceId==evidenceId } }}
        val state=runBlocking { repo.snapshot() }
        val entry=state.entries.single { it.evidenceId==evidenceId }
        assertEquals(setOf(Posting(account.id,-2500,Currency.USD),Posting(categoryId+":USD",2500,Currency.USD,categoryId+":USD")),entry.postings.toSet())
        assertEquals(-2500L,state.balance(account.id))
        assertTrue(state.docs("candidate").none { org.json.JSONObject(it.payload).optString("evidence")==evidenceId })
    }
}
