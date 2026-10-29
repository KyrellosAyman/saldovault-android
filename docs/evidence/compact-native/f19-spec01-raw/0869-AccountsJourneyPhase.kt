package com.saldovault.app

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Explicit phase on its own synthetic AVD, excluded from ordinary test discovery. */
class AccountsJourneyPhase {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<MainActivity>
    private lateinit var model:VaultModel
    private lateinit var original:String
    private lateinit var folder:File
    private var appearance=emptyMap<String,DocumentRow?>()
    private var ar=false
    private var dark=true
    private val bank="Daily bank · البنك"
    private fun text(en:String,arabic:String)=if(ar)arabic else en
    @Before fun prepare()=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish"))
        check(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(InstrumentationRegistry.getArguments().getString("accountsQa")=="true")
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
        check(Regex("[a-z0-9-]{1,24}").matches(label))
        folder=File(context.filesDir,"qa-accounts/$label/${context.resources.configuration.fontScale}")
        check(!folder.exists());check(folder.mkdirs())
        instrumentation.uiAutomation.serviceInfo=instrumentation.uiAutomation.serviceInfo.apply { flags=flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        val existing=repo.snapshot()
        check(existing.userAccounts().all { it.id in setOf("accounts-bank","accounts-euro","accounts-card") })
        check(existing.entries.all { it.idempotencyKey in setOf("opening:accounts-bank","opening:accounts-euro","opening:accounts-card") })
        repo.seed()
        if(existing.userAccounts().isEmpty()) {
            repo.setting("language","en");repo.setting("theme","dark");repo.setting("currency","EGP")
            repo.setting("appLock","false");repo.setting("privacyScreen","false")
            repo.createAccount(bank,Currency.EGP,AccountType.ASSET,96500,PaymentMethod.DEBIT,"4821","accounts-bank")
            repo.createAccount("Euro savings · اليورو",Currency.EUR,AccountType.ASSET,10000,null,null,"accounts-euro")
            repo.createAccount("Credit · الائتمان",Currency.EGP,AccountType.LIABILITY,-2500,PaymentMethod.CREDIT,"9216","accounts-card")
        }
        repo.db.withTransaction {
            appearance=listOf("language","theme").associateWith { repo.dao.document("setting:$it") }
            original=repo.fingerprint()
        }
        scenario=ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
        ui.waitUntil(120000){ui.onAllNodesWithTag("nav-accounts").fetchSemanticsNodes().isNotEmpty()}
    }
    @After fun close()=runBlocking {
        try {
            if(::original.isInitialized)repo.db.withTransaction {
                for((key,row)in appearance)if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row)
                assertEquals("Accounts journey changed the wallet",original,repo.fingerprint())
            }
        }finally { if(::scenario.isInitialized)scenario.close() }
    }
    private fun mode(arabic:Boolean,isDark:Boolean) {
        ar=arabic;dark=isDark
        runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",if(dark)"dark"else"light") }
        ui.waitUntil(30000){model.state.value?.let { it.setting("language","en")==if(ar)"ar"else"en" }==true&&model.state.value?.setting("theme","dark")==if(dark)"dark"else"light"}
        ui.onNodeWithTag("nav-accounts").performClick()
    }
    private fun capture(name:String) {
        ui.waitForIdle()
        val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        try { File(folder,"${if(ar)"ar"else"en"}-${if(dark)"dark"else"light"}-$name.png").outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
    }
    @Test fun externalJourneyWalletReadback()=runBlocking {
        val state=repo.snapshot()
        assertEquals(3,state.entries.size)
        assertEquals(96500L,state.balance("accounts-bank"));assertEquals(10000L,state.balance("accounts-euro"));assertEquals(-2500L,state.balance("accounts-card"))
        val key=InstrumentationRegistry.getArguments().getString("externalKey")?:"original"
        check(Regex("[a-z0-9-]{1,24}").matches(key))
        val marker=File(context.filesDir,"qa-accounts-external-$key.json")
        when(InstrumentationRegistry.getArguments().getString("externalStage")) {
            "before"->{
                check(!marker.exists())
                val rows=org.json.JSONArray()
                appearance.values.filterNotNull().forEach { rows.put(org.json.JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt)) }
                marker.writeText(org.json.JSONObject().put("fingerprint",repo.fingerprint()).put("appearance",rows).toString())
            }
            "after"->{
                val saved=org.json.JSONObject(marker.readText());val rows=saved.getJSONArray("appearance")
                repo.db.withTransaction {
                    InstrumentationRegistry.getArguments().getString("recoverNameBase64")?.let {
                        val expected=String(android.util.Base64.decode(it,android.util.Base64.DEFAULT),Charsets.UTF_8)
                        check(repo.dao.accounts().single { it.id=="accounts-bank" }.name==expected)
                        repo.renameAccount("accounts-bank",bank)
                    }
                    for(i in 0 until rows.length()) {
                        val row=rows.getJSONObject(i)
                        check(row.getString("id") in appearance.keys.map { "setting:$it" })
                        repo.dao.document(DocumentRow(row.getString("id"),row.getString("kind"),row.getString("payload"),row.getLong("updatedAt")))
                    }
                    assertEquals("External journey changed financial/configuration data",saved.getString("fingerprint"),repo.fingerprint())
                    // Teardown must retain the restored originals rather than the GUI's newer appearance rows.
                    appearance=listOf("language","theme").associateWith { repo.dao.document("setting:$it") }
                    original=repo.fingerprint()
                }
            }
            else->error("Select explicit externalStage before/after")
        }
        File(folder,"wallet-fingerprint.txt").writeText(repo.fingerprint())
    }
    @Test fun captureExistingAccountsAndDetails() {
        for(arabic in listOf(false,true))for(isDark in listOf(true,false)) {
            mode(arabic,isDark);capture("accounts")
            ui.onNodeWithText(bank).performScrollTo().performClick();capture("details")
            ui.onNodeWithText(text("Done","تم")).performClick()
        }
    }
    @Test fun focusedRenameValidatesCancelsAndSavesWithoutChangingMoney() {
        for(arabic in listOf(false,true))for(isDark in listOf(true,false)) {
            mode(arabic,isDark)
            val valuation=runBlocking { repo.snapshot().currentValuation(Currency.EGP) }
            ui.onNodeWithTag("accounts-total").performScrollTo().assertTextEquals(money(valuation.total.minor,Currency.EGP))
            ui.onNodeWithText(bank).performScrollTo().performClick();capture("details")
            action(text("Rename account","تغيير اسم الحساب")).performClick()
            val field=ui.onNodeWithText(text("Account name","اسم الحساب"))
            val error=text("Use an account name from 1 to 80 characters.","استخدم اسماً للحساب من حرف إلى ٨٠ حرفاً.")
            field.performTextClearance();ui.onNodeWithText(text("Save","حفظ")).performClick()
            ui.waitUntil(10000){ui.onAllNodesWithText(error,substring=true).fetchSemanticsNodes().isNotEmpty()}
            capture("rename-error")
            field.performTextReplacement("Wallet · محفظتي")
            ui.onNodeWithText(error).assertDoesNotExist();keyboard("rename-keyboard")
            field.performImeAction()
            ui.onNodeWithText(text("Cancel","إلغاء")).performClick()
            ui.onNode(hasText(bank)and hasAnyAncestor(isDialog())).assertIsDisplayed()
            action(text("Rename account","تغيير اسم الحساب")).performClick()
            field.performTextReplacement("Wallet · محفظتي");field.performImeAction()
            val before=runBlocking { repo.snapshot() }
            ui.onNodeWithText(text("Save","حفظ")).performClick()
            ui.waitUntil(10000){runBlocking { repo.snapshot().accounts.single { it.id=="accounts-bank" }.name=="Wallet · محفظتي" }}
            try {
                val after=runBlocking { repo.snapshot() }
                assertEquals(before.entries,after.entries);assertEquals(before.documents,after.documents)
                assertEquals(before.accounts.toSet(),after.accounts.map { if(it.id=="accounts-bank")it.copy(name=bank)else it }.toSet())
                ui.onNode(hasText("Wallet · محفظتي")and hasAnyAncestor(isDialog())).assertIsDisplayed();capture("renamed")
            }finally {
                runBlocking { repo.db.withTransaction {
                    val row=repo.dao.accounts().single { it.id=="accounts-bank" }
                    check(row==before.accounts.single { it.id==row.id }.copy(name="Wallet · محفظتي"))
                    repo.dao.updateAccount(row.copy(name=bank))
                } }
            }
            ui.onNodeWithText(text("Done","تم")).performClick()
        }
    }
    @Test fun renameErrorActionsStayAboveKeyboard() {
        for(arabic in listOf(false,true))for(isDark in listOf(true,false)) {
            mode(arabic,isDark)
            ui.onNodeWithText(bank).performScrollTo().performClick()
            action(text("Rename account","تغيير اسم الحساب")).performClick()
            ui.onNodeWithText(text("Account name","اسم الحساب")).performTextClearance()
            action(text("Save","حفظ")).performClick()
            val error=text("Use an account name from 1 to 80 characters.","استخدم اسماً للحساب من حرف إلى ٨٠ حرفاً.")
            ui.waitUntil(10000){ui.onAllNodesWithText(error).fetchSemanticsNodes().isNotEmpty()}
            keyboard("rename-error-settled")
            ui.onNodeWithText(error).assertIsDisplayed()
            action(text("Cancel rename","إلغاء تغيير الاسم")).performClick()
            action(text("Done","تم")).performClick()
        }
    }
    private fun action(label:String):SemanticsNodeInteraction {
        val node=ui.onNode(hasText(label)and hasClickAction()and !hasSetTextAction())
        if(!node.isDisplayed())node.performScrollTo()
        node.assertIsDisplayed()
        val bounds=node.fetchSemanticsNode().touchBoundsInRoot
        assertTrue("Action below48dp: $label",minOf(bounds.width,bounds.height)+0.5f>=48*context.resources.displayMetrics.density)
        return node
    }
    private fun keyboard(name:String) {
        val automation=instrumentation.uiAutomation
        fun find(node:AccessibilityNodeInfo?,label:String):AccessibilityNodeInfo? {
            if(node==null)return null
            if(node.text?.toString()==label)return node
            for(i in 0 until node.childCount)find(node.getChild(i),label)?.let { return it }
            return null
        }
        val records=mutableListOf<String>()
        try { ui.waitUntil(10000) {
            val ime=automation.windows.singleOrNull { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }?:return@waitUntil false
            val keyboard=Rect().also(ime::getBoundsInScreen)
            records.clear();records.add("ime=$keyboard")
            listOf(text("Save","حفظ"),text("Cancel","إلغاء")).all { label->
                var node=find(automation.rootInActiveWindow,label)?:return@all false
                while(!node.isClickable)node=node.parent?:return@all false
                val bounds=Rect().also(node::getBoundsInScreen)
                records.add("$label: action=$bounds,ime=$keyboard")
                bounds.bottom<=keyboard.top&&bounds.top>=0&&minOf(bounds.width(),bounds.height())+1>=48*context.resources.displayMetrics.density
            }
        }
        }finally { File(folder,"${if(ar)"ar"else"en"}-${if(dark)"dark"else"light"}-$name.txt").writeText(records.joinToString("\n")) }
        capture(name)
    }
    @Test fun archivedAccountExplainsStateAndDisablesInstrumentEdits() {
        val before=runBlocking { repo.snapshot().accounts.single { it.id=="accounts-euro" } }
        check(!before.archived)
        runBlocking { repo.archiveAccount(before.id,true) }
        try {
            for(arabic in listOf(false,true))for(isDark in listOf(true,false)) {
                mode(arabic,isDark)
                ui.onNodeWithText(before.name).performScrollTo().performClick()
                ui.onNodeWithText(text("Archived account","حساب مؤرشف")).performScrollTo().assertIsDisplayed()
                ui.onNode(hasText(text("Add payment method","إضافة طريقة دفع"))and hasClickAction()).assertIsNotEnabled()
                capture("archived")
                action(text("Rename account","تغيير اسم الحساب")).performClick()
                action(text("Cancel","إلغاء")).performClick();action(text("Done","تم")).performClick()
            }
        }finally { runBlocking { repo.db.withTransaction {
            check(repo.dao.accounts().single { it.id==before.id }==before.copy(archived=true))
            repo.dao.updateAccount(before)
        } } }
    }
    @Test fun paymentMethodErrorsEmptyStateAndLiabilityPreserveWallet() {
        for(arabic in listOf(false,true))for(isDark in listOf(true,false)) {
            mode(arabic,isDark)
            ui.onNodeWithText("Euro savings · اليورو").performScrollTo().performClick()
            ui.onNodeWithText(text("No payment methods yet.","لم تُضف طرق دفع بعد.")).performScrollTo().assertIsDisplayed();capture("empty-methods")
            action(text("Add payment method","إضافة طريقة دفع")).performClick()
            val suffix=ui.onNodeWithText(text("Last 4 digits · optional","آخر ٤ أرقام · اختياري"))
            suffix.performTextInput("12345");suffix.performImeAction()
            action(text("Save","حفظ")).performClick()
            val error=text("Use only the last four card digits.","اكتب آخر أربعة أرقام للبطاقة فقط.")
            ui.waitUntil(10000){ui.onAllNodesWithText(error).fetchSemanticsNodes().isNotEmpty()};capture("method-error")
            suffix.performTextReplacement("1234");ui.onNodeWithText(error).assertDoesNotExist()
            suffix.performImeAction();action(text("Cancel","إلغاء")).performClick()
            action(text("Done","تم")).performClick()
            ui.onNodeWithText("Credit · الائتمان").performScrollTo().performClick()
            ui.onNodeWithText(text("Liability · native balance","التزام · الرصيد بعملة الحساب")).assertIsDisplayed()
            ui.onNodeWithText(text("Current debt: ","الدين الحالي: ")+money(2500,Currency.EGP)).performScrollTo().assertIsDisplayed();capture("liability")
            action(text("Add payment method","إضافة طريقة دفع")).performClick()
            ui.onNodeWithText(text("Credit card","بطاقة ائتمان")).assertIsDisplayed()
            ui.onNodeWithText(text("Debit card","بطاقة خصم")).assertDoesNotExist()
            action(text("Cancel","إلغاء")).performClick();action(text("Done","تم")).performClick()
        }
    }
}
