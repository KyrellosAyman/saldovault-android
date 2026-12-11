package com.saldovault.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.DocumentRow
import com.saldovault.app.integration.CaptureService
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class VoiceReviewScreenTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()

    @Test fun arabicReviewIsScopedToOnePaymentAndExitsCleanly() {
        val repo=(InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as VaultApp).repository
        val id=UUID.randomUUID().toString()
        val text="دفعت 20 جنيه في المترو وبعدين اشتريت تفاح بخمسين جنيه"
        runBlocking {
            repo.seed()
            repo.setting("language","ar")
            repo.setting("hideAmounts","false")
            repo.dao.document(DocumentRow(id,"voice",JSONObject().put("status","ready").put("transcript",text).toString()))
            assertEquals(1,CaptureService(repo).ingest("I paid 87 EGP for a book.", "manual:$id"))
            assertEquals(2,CaptureService(repo).ingest(text,"voice:$id",replaceDraft=true))
        }
        fun waitText(value:String) {
            ui.waitUntil(60000) { ui.onAllNodesWithText(value,substring=true).fetchSemanticsNodes().isNotEmpty() }
        }
        waitText("المزيد")
        ui.onNodeWithTag("nav-more").performClick()
        ui.onNodeWithText("اليومية الصوتية").performScrollTo().performClick()
        ui.onNodeWithTag("voice-review-drafts").performScrollTo().performClick()
        waitText("دفعت 20")
        ui.onNodeWithText("اشتريت تفاح",substring=true).assertDoesNotExist()
        ui.onNodeWithContentDescription("المعاملة التالية").performClick()
        waitText("اشتريت تفاح")
        ui.onNodeWithText("دفعت 20",substring=true).assertDoesNotExist()
        ui.onNodeWithText("تجاهل").performScrollTo().performClick()
        waitText("دفعت 20")
        ui.onNodeWithText("تجاهل").performScrollTo().performClick()
        waitText("تمت المراجعة لهذا التسجيل")
        ui.onNodeWithText("87 EGP",substring=true).assertDoesNotExist()
        assertEquals(1, runBlocking { repo.dao.documentsOfKinds(listOf("candidate")).size })
        ui.onNodeWithContentDescription("رجوع").performClick()
        waitText("المقاطع الصوتية المحفوظة")
        ui.onNodeWithText("اشتريت تفاح",substring=true).assertDoesNotExist()
    }
}
