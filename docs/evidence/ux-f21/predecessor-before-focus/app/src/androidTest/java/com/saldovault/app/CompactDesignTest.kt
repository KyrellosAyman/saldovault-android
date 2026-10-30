package com.saldovault.app

import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class CompactDesignTest {
    @get:Rule val ui=createEmptyComposeRule()
    private lateinit var scenario:ActivityScenario<MainActivity>
    private val repo get()=(InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as VaultApp).repository
    @Before fun prepare() {
        runBlocking { repo.seed();repo.setting("language","en");repo.setting("theme","dark");repo.setting("appLock","false");repo.setting("privacyScreen","false") }
        scenario=ActivityScenario.launch(MainActivity::class.java)
        ui.waitUntil(120000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
    }
    @After fun close(){if(::scenario.isInitialized)scenario.close()}
    @Test fun snackbarHasOneLocalizedDismissActionInFourModes() {
        val suffix=java.util.UUID.randomUUID().toString().take(8)
        for(ar in listOf(true,false))for(theme in listOf("light","dark")) {
            runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme) }
            ui.waitUntil(30000){
                var ready=false
                scenario.onActivity {
                    val state=androidx.lifecycle.ViewModelProvider(it)[VaultModel::class.java].state.value
                    ready=state?.setting("language","en")==if(ar)"ar"else"en"
                    ready=ready&&state?.setting("theme","dark")==theme
                }
                ready
            }
            ui.waitForIdle()
            val message=csvImportFeedback("No transactions to import",ar)
            val label=if(ar)"إغلاق"else"Dismiss"
            scenario.onActivity { androidx.lifecycle.ViewModelProvider(it)[VaultModel::class.java].report(message) }
            ui.waitUntil(10000){ui.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty()}
            val context=InstrumentationRegistry.getInstrumentation().targetContext
            val out=java.io.File(context.filesDir,"qa08-snackbar/$suffix-${context.resources.configuration.fontScale}-${if(ar)"ar"else"en"}-$theme.png")
            out.parentFile!!.mkdirs()
            ui.stableNativeScreenshot(InstrumentationRegistry.getInstrumentation().uiAutomation).let { bitmap->try { out.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { bitmap.recycle() } }
            ui.onAllNodesWithContentDescription("Dismiss",useUnmergedTree=true).assertCountEquals(0)
            ui.onAllNodes(hasText(label) and hasClickAction()).assertCountEquals(1)
            val action=ui.onNode(hasText(label) and hasClickAction()).assertIsDisplayed()
            val touch=action.fetchSemanticsNode().touchBoundsInRoot
            assertTrue("Dismiss touch target is smaller than48dp: $touch",touch.height+0.5f>=48*context.resources.displayMetrics.density)
            action.performClick()
            ui.waitUntil(10000){
                var cleared=false
                scenario.onActivity { cleared=androidx.lifecycle.ViewModelProvider(it)[VaultModel::class.java].message.value==null }
                cleared
            }
            ui.onNodeWithText(message).assertDoesNotExist()
        }
    }
    @Test fun disabledReviewConfirmationCannotPostAndIsCapturedInFourModes() {
        assertTrue("Synthetic debug emulator only",android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&InstrumentationRegistry.getInstrumentation().targetContext.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val suffix=java.util.UUID.randomUUID().toString().take(8)
        val text="Paid EGP 125 with debit card ending 6407 at Contrast QA $suffix"
        val account="qa-disabled-contrast"
        val candidate=runBlocking {
            repo.createAccount("Contrast bank",com.saldovault.core.Currency.EGP,com.saldovault.core.AccountType.ASSET,100000,com.saldovault.core.PaymentMethod.DEBIT,"6407",account)
            val id="qa-disabled:$suffix"
            repo.dao.document(com.saldovault.app.data.DocumentRow(id,"candidate",org.json.JSONObject()
                .put("evidence","qa-disabled-source:$suffix").put("provisional",true).put("text",text)
                .put("minor",12500).put("currency","EGP").put("kind","EXPENSE").put("account",account)
                .put("category","food").put("occurredAt",System.currentTimeMillis()).put("issues",org.json.JSONArray()).toString()))
            id
        }
        val before=runBlocking { repo.snapshot() }
        try {
            ui.onNodeWithTag("nav-more").performClick()
            ui.onNodeWithText("Review inbox").performScrollTo().performClick()
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme) }
                val label=if(ar)"تأكيد المعاملة الفعلية"else"Confirm actual entry"
                ui.waitUntil(30000){
                    var ready=false
                    scenario.onActivity {
                        val state=androidx.lifecycle.ViewModelProvider(it)[VaultModel::class.java].state.value
                        ready=state?.setting("language","en")==if(ar)"ar"else"en"
                        ready=ready&&state?.setting("theme","dark")==theme
                    }
                    ready
                }
                ui.waitForIdle()
                ui.waitUntil(30000){ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()}
                val button=ui.onNode(hasText(label) and hasAnyAncestor(hasAnyChild(hasText(text))))
                button.performScrollTo().assertIsDisplayed().assertIsNotEnabled()
                button.performTouchInput { click() }
                ui.waitForIdle()
                runBlocking {
                    val after=repo.snapshot()
                    assertEquals(before.entries.size,after.entries.size)
                    assertEquals(before.balance(account),after.balance(account))
                    assertTrue(org.json.JSONObject(requireNotNull(repo.dao.document(candidate)).payload).getBoolean("provisional"))
                }
                val context=InstrumentationRegistry.getInstrumentation().targetContext
                val out=java.io.File(context.filesDir,"qa-dev16-disabled/$suffix-${context.resources.configuration.fontScale}-${if(ar)"ar"else"en"}-$theme.png")
                out.parentFile!!.mkdirs()
                ui.stableNativeScreenshot(InstrumentationRegistry.getInstrumentation().uiAutomation).let { bitmap->try { out.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { bitmap.recycle() } }
            }
        }finally { runBlocking { repo.dao.deleteDocument(candidate) } }
    }
    @Test fun wholeAccountRowOpensDetailsAndKeepsItsOriginalCurrencyInFourModes() {
        val name="Daily savings account · حساب الادخار اليومي الطويل"
        runBlocking { repo.setting("currency","EGP");repo.createAccount(name,com.saldovault.core.Currency.EUR,com.saldovault.core.AccountType.ASSET,97525,null,null,"qa-compact-account") }
        ui.onNodeWithTag("nav-accounts").performClick()
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme) }
            ui.waitUntil(30000){ui.onAllNodesWithText(if(ar)"الحسابات"else"Accounts").fetchSemanticsNodes().isNotEmpty()}
            ui.waitUntil(30000){ui.onAllNodes(hasText(name) and hasClickAction()).fetchSemanticsNodes().size==1}
            val row=ui.onNode(hasText(name) and hasClickAction()).performScrollTo()
            row.assert(hasText(money(97525,com.saldovault.core.Currency.EUR)))
            row.assertHeightIsAtLeast(48.dp)
            row.performClick()
            ui.onNodeWithText(if(ar)"أرشفة الحساب"else"Archive account").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText(if(ar)"تم"else"Done").performClick()
        }
    }
    @Test fun voiceShowsBundledExperimentalSpeechWithoutDownloadSelectors() {
        ui.onNodeWithTag("nav-more").performClick()
        ui.onNodeWithText("Voice diary").performScrollTo().performClick()
        ui.onNodeWithText("On-device speech · experimental").assertIsDisplayed()
        ui.onNodeWithText("Included in the app. Check the transcript and every draft before saving.").assertIsDisplayed()
        ui.onNodeWithText("Install selected speech model").assertDoesNotExist()
        ui.onNodeWithText("Private speech quality").assertDoesNotExist()
        ui.onNodeWithText("Start recording").assertIsEnabled()
        ui.onNodeWithText("Stop recording").assertIsNotEnabled()
    }
    @Test fun nonSpeechResultHasLocalizedGuidanceAndRetainsRawEvidenceInFourModes() {
        val id=java.util.UUID.randomUUID().toString();val raw="[BLANK_AUDIO] [BLANK_AUDIO]"
        try {
            runBlocking { repo.dao.document(com.saldovault.app.data.DocumentRow(id,"voice",org.json.JSONObject().put("status","ready").put("startedAt",System.currentTimeMillis()).put("transcript",raw).toString())) }
            ui.onNodeWithTag("nav-more").performClick();ui.onNodeWithText("Voice diary").performScrollTo().performClick()
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme) }
                val label=if(ar)"لم يتم التعرف على كلام. عدّل النص أو سجّل من جديد."else"No speech recognized. Edit the transcript or record again."
                ui.waitUntil(30000){ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()}
                ui.onAllNodesWithText(label).onFirst().performScrollTo().assertIsDisplayed()
                ui.onAllNodesWithText(raw).assertCountEquals(0)
                runBlocking { assertEquals(raw,org.json.JSONObject(requireNotNull(repo.dao.document(id)).payload).getString("transcript")) }
            }
        }finally { runBlocking { repo.dao.deleteDocument(id) } }
    }
    @Test fun savedAudioProcessingOffersPauseWithoutClaimingToRecord() {
        val id=java.util.UUID.randomUUID().toString()
        try {
            runBlocking { repo.dao.document(com.saldovault.app.data.DocumentRow(id,"voice",org.json.JSONObject().put("status","processing").put("startedAt",System.currentTimeMillis()).put("transcript","").toString())) }
            ui.onNodeWithTag("nav-more").performClick();ui.onNodeWithText("Voice diary").performScrollTo().performClick()
            ui.onNodeWithText("Pause processing").assertIsEnabled()
            ui.onNodeWithText("Start recording").assertIsNotEnabled()
            ui.onNodeWithText("Stop recording").assertDoesNotExist()
        }finally { runBlocking { repo.dao.deleteDocument(id) } }
    }
    @Test fun settingsSwitchExposesItsNameStateAndWholeRowAction() {
        ui.onNodeWithContentDescription("Settings").performClick()
        val row=ui.onNodeWithText("Hide screenshots").performScrollTo()
        row.assertIsToggleable().assertIsOff()
        try {
            row.performClick()
            ui.waitUntil(30000){ui.onAllNodes(hasText("Hide screenshots") and isOn()).fetchSemanticsNodes().isNotEmpty()}
            row.assertIsOn()
        }finally{runBlocking { repo.setting("privacyScreen","false") }}
    }
    @Test fun settingsReturnsToOriginalTabAfterRecreation() {
        for(tab in listOf("home","stats","accounts","more")) {
            ui.onNodeWithTag("nav-$tab").performClick()
            ui.onNodeWithContentDescription("Settings").performClick()
            ui.onNodeWithText("Appearance").assertIsDisplayed()
            scenario.recreate()
            ui.waitUntil(120000){ui.onAllNodesWithText("Appearance").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithContentDescription("Back").performClick()
            ui.onNodeWithTag("nav-$tab").assertIsSelected()
            ui.onNodeWithText("Appearance").assertDoesNotExist()
        }
    }
    @Test fun navigationLabelsAreCenteredUnderTheirOwnIconsInFourModes() {
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            runBlocking {repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme)}
            val expected=if(ar)"السجل"else"Records"
            ui.waitUntil(30000){ui.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty()};ui.waitForIdle()
            listOf("home","stats","accounts","more").forEach { key->
                val parent=ui.onNodeWithTag("nav-$key").fetchSemanticsNode().boundsInRoot
                val icon=ui.onNodeWithTag("nav-icon-$key",useUnmergedTree=true).fetchSemanticsNode().boundsInRoot
                val label=ui.onNodeWithTag("nav-label-$key",useUnmergedTree=true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                assertTrue("Label shifted away from icon: $ar/$theme/$key",abs(label.center.x-icon.center.x)<2f)
                assertTrue("Label crosses item boundaries: $key",label.left>=parent.left-1f&&label.right<=parent.right+1f)
                assertTrue(label.top>=icon.bottom-1f)
            }
        }
    }
    @Test fun emptyBackupSecretShowsInlineGuidanceBeforeFileOrGoogleUi() {
        ui.onNodeWithText("More").performClick();ui.onNodeWithText("Backup & restore").performScrollTo().performClick()
        ui.onNodeWithText("Back up now").performScrollTo().performClick()
        ui.onNodeWithText("Enter a recovery secret of at least 12 characters.").performScrollTo().assertIsDisplayed()
        ui.onAllNodes(isDialog()).assertCountEquals(0)
        ui.onNodeWithText("Restore local copy · replaces records").performScrollTo().performClick()
        ui.onAllNodes(isDialog()).assertCountEquals(0)
        ui.onNodeWithText("Recovery secret · 12+ characters").performScrollTo().performTextInput("Synthetic recovery 2026")
        ui.onNodeWithText("Recovery secret · 12+ characters").performImeAction()
        ui.onNodeWithText("Enter a recovery secret of at least 12 characters.").assertDoesNotExist()
    }
}
