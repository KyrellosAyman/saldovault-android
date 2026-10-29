package com.saldovault.app

import android.Manifest
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Ordered measurement, host cold GUI launch, then independent persisted-wallet readback. */
class ManualFirstJourneyPhase {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val language get()=requireNotNull(InstrumentationRegistry.getArguments().getString("qaLanguage")).also { require(it in listOf("en","ar")) }
    private fun folder():File {
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
        require(Regex("[a-z0-9-]{1,24}").matches(label))
        return File(context.filesDir,"qa-compact-entry/$label")
    }
    private fun guard() {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE!=0)
        for(permission in listOf(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS)) {
            assertNotEquals("Optional permission must remain denied: $permission",PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(permission))
        }
    }
    private fun capture(folder:File,name:String) {
        val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        try { File(folder,"$name.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
    }
    private fun export(folder:File,name:String)=runBlocking {
        val bytes=repo.exportJson()
        try { File(folder,"$name.json").writeBytes(bytes) }finally { bytes.fill(0) }
    }
    private fun verifyWallet(expectedLanguage:String):VaultState=runBlocking {
        val state=repo.snapshot()
        val account=state.userAccounts().single()
        assertEquals("Compact bank",account.name);assertEquals("EGP",account.currency);assertEquals("ASSET",account.type)
        assertEquals(expectedLanguage,state.setting("language","en"))
        assertEquals("EGP",state.setting("currency","EGP"))
        assertEquals(2,state.entries.size)
        val opening=state.entries.single { it.kind==EntryKind.OPENING }
        val expense=state.entries.single { it.kind==EntryKind.EXPENSE }
        assertEquals(listOf(Posting(account.id,10000,Currency.EGP),Posting("equity:EGP",-10000,Currency.EGP)).sortedBy { it.accountId },opening.postings.sortedBy { it.accountId })
        assertEquals(listOf(Posting(account.id,-1250,Currency.EGP),Posting("food:EGP",1250,Currency.EGP,"food:EGP")).sortedBy { it.accountId },expense.postings.sortedBy { it.accountId })
        assertEquals(8750L,state.balance(account.id))
        state
    }
    @Test fun measureFirstManualEntry() {
        guard();val requestedLanguage=language;val folder=folder();check(!folder.exists()) { "Refuse an existing measurement label; never replay money" }
        runBlocking {
            withTimeout(20000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
            repo.seed()
            val initial=repo.snapshot()
            check(initial.userAccounts().isEmpty()&&initial.entries.isEmpty()) { "First-entry timing requires a fresh synthetic wallet" }
            check(initial.setting("language","en")=="en"&&initial.setting("currency","EGP")=="EGP"&&initial.setting("appLock","false")=="false")
            // Synthetic screenshot fixture only; this preparation is outside the measured journey.
            repo.setting("privacyScreen","false")
        }
        check(folder.mkdirs())
        check(context.getSharedPreferences(AccessPlan.preferences,0).edit().clear().commit())
        export(folder,"before")
        val checkpoints=JSONObject()
        val measurement=JSONObject().put("language",requestedLanguage).put("targetMs",60000)
            .put("scope","Automated Activity launch through visible persisted first manual entry, including onboarding capture; excludes instrumentation, process startup and test seed. Not a human usability study.")
            .put("syntheticScreenshotPrivacyDisabled",true).put("beforeFingerprint",runBlocking { repo.fingerprint() }).put("checkpointsMs",checkpoints)
        var scenario:ActivityScenario<MainActivity>?=null
        val started=SystemClock.elapsedRealtime()
        fun checkpoint(name:String){checkpoints.put(name,SystemClock.elapsedRealtime()-started)}
        try {
            scenario=ActivityScenario.launch(MainActivity::class.java)
            ui.waitUntil(30000){ui.onAllNodesWithTag("setup-skip").fetchSemanticsNodes().isNotEmpty()}
            checkpoint("onboardingVisible")
            if(requestedLanguage=="ar") {
                ui.onNodeWithText("Language / اللغة").performScrollTo().assertIsDisplayed().performClick()
                ui.onNodeWithText("العربية").performScrollTo().assertIsDisplayed().performClick()
                ui.waitUntil(30000){ui.onAllNodesWithText("إدخال أسهل").fetchSemanticsNodes().isNotEmpty()}
            }
            capture(folder,"onboarding");checkpoint("onboardingCaptured")
            ui.onNodeWithTag("setup-skip").performScrollTo().assertIsDisplayed().performClick()
            val ar=requestedLanguage=="ar";val save=if(ar)"حفظ"else"Save"
            ui.onNodeWithText(if(ar)"إنشاء حساب"else"Create account").performScrollTo().assertIsDisplayed().performClick()
            ui.onNodeWithText(if(ar)"اسم الحساب"else"Account name").performScrollTo().assertIsDisplayed().performClick().performTextReplacement("Compact bank")
            ui.onNodeWithText(if(ar)"الرصيد الافتتاحي"else"Opening balance").performScrollTo().assertIsDisplayed().performClick().performTextReplacement("100.00")
            ui.onNodeWithText(if(ar)"الرصيد الافتتاحي"else"Opening balance").performImeAction()
            ui.onNodeWithText(save,substring=false).assertIsEnabled().assertIsDisplayed().performClick()
            ui.waitUntil(30000){runBlocking { val state=repo.snapshot();state.userAccounts().size==1&&state.entries.size==1 }&&ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()}
            val openingId=runBlocking { repo.snapshot().entries.single { it.kind==EntryKind.OPENING }.id }
            ui.waitUntil(30000){ui.onAllNodesWithTag("entry-$openingId").fetchSemanticsNodes().isNotEmpty()}
            checkpoint("accountPersisted")
            ui.onNodeWithContentDescription(if(ar)"إضافة معاملة"else"Add entry").assertIsDisplayed().performClick()
            ui.onNodeWithText(if(ar)"مصروف"else"Expense",substring=false).assertExists()
            ui.onNodeWithText(if(ar)"الطعام والمطاعم"else"Food & dining",substring=false).assertExists()
            val amount=if(ar)"المبلغ · EGP"else"Amount · EGP"
            ui.onNodeWithText(amount).performScrollTo().assertIsDisplayed().performClick().performTextReplacement("12.50")
            ui.onNodeWithText(amount).performImeAction()
            ui.onNodeWithText(save,substring=false).assertIsEnabled().assertIsDisplayed().performClick()
            ui.waitUntil(30000){runBlocking { repo.snapshot().entries.size==2 }&&ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()}
            val state=verifyWallet(requestedLanguage)
            val expense=state.entries.single { it.kind==EntryKind.EXPENSE }
            ui.onNodeWithTag("entry-${expense.id}").performScrollTo().assertIsDisplayed()
            val elapsed=SystemClock.elapsedRealtime()-started
            checkpoints.put("visiblePersistedEntry",elapsed)
            measurement.put("elapsedMs",elapsed).put("targetMet",elapsed<=60000).put("entryId",expense.id)
                .put("fingerprint",runBlocking { repo.fingerprint() }).put("completed",true)
            // Keep the observation durable before optional capture/export can fail.
            File(folder,"measurement.json").writeText(measurement.put("artifactsComplete",false).toString(2))
            guard();capture(folder,"first-entry");export(folder,"after")
            File(folder,"measurement.json").writeText(measurement.put("artifactsComplete",true).toString(2))
            assertTrue("Automated first manual entry exceeded60 seconds: $elapsed ms",elapsed<=60000)
        }finally {
            try {
                if(!File(folder,"measurement.json").exists()) {
                    measurement.put("completed",false).put("elapsedMs",SystemClock.elapsedRealtime()-started)
                    File(folder,"measurement.json").writeText(measurement.toString(2))
                    export(folder,"interrupted")
                }
            }finally { scenario?.close() }
        }
    }
    @Test fun verifyFirstManualEntryAfterColdLaunch() {
        guard();val requestedLanguage=language;val folder=folder()
        val measurement=JSONObject(File(folder,"measurement.json").readText())
        check(measurement.getBoolean("completed"));assertEquals(requestedLanguage,measurement.getString("language"))
        val state=verifyWallet(requestedLanguage)
        assertEquals(measurement.getString("entryId"),state.entries.single { it.kind==EntryKind.EXPENSE }.id)
        assertEquals(measurement.getString("fingerprint"),runBlocking { repo.fingerprint() })
        assertEquals(AccessPlan.version,context.getSharedPreferences(AccessPlan.preferences,0).getInt("completed",0))
        guard()
        File(folder,"cold-readback.json").writeText(JSONObject().put("verified",true).put("language",requestedLanguage)
            .put("entries",2).put("openingMinor",10000).put("expenseMinor",1250).put("balanceMinor",8750)
            .put("optionalPermissionsDenied",true).put("fullFingerprintUnchanged",true)
            .put("scope","Independent persisted-wallet readback after the host performs a cold GUI launch; this method does not simulate that launch.").toString(2))
    }
}
