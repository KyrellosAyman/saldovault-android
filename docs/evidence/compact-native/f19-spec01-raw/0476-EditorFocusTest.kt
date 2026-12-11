package com.saldovault.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.fingerprint
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Real shared dialog/fields with an in-memory draft; no settings or money writes. */
class EditorFocusTest {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<ComponentActivity>
    private lateinit var original:String
    private var ar by mutableStateOf(false)
    private var dark by mutableStateOf(true)
    @Before fun prepare()=runBlocking {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        repo.seed();original=repo.fingerprint()
        instrumentation.uiAutomation.serviceInfo=instrumentation.uiAutomation.serviceInfo.apply { flags=flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        scenario=ActivityScenario.launch(ComponentActivity::class.java)
        scenario.onActivity { activity->activity.setContent {
            CompositionLocalProvider(LocalArabic provides ar,LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                MaterialTheme(colorScheme=vaultColorScheme(dark),typography=compactTypography(ar)) {
                    key(ar,dark) {
                        var name by remember { mutableStateOf("") };var amount by remember { mutableStateOf("0") };var currency by remember { mutableStateOf("EGP") }
                        Editor(tr("Draft","مسودة"),{},{}) {
                            Field(tr("Name","الاسم"),name,{name=it})
                            Choice(tr("Currency","العملة"),currency,listOf("EGP" to "EGP","EUR" to "EUR")){currency=it}
                            Field(tr("Amount","المبلغ"),amount,{amount=it},numeric=true)
                        }
                    }
                }
            }
        } }
        ui.waitForIdle()
    }
    @After fun close()=runBlocking {
        if(::scenario.isInitialized)scenario.close()
        if(::original.isInitialized)assertEquals("Presentation test changed the wallet",original,repo.fingerprint())
    }
    private fun modes(action:String,perform:(String)->Unit) {
        for(language in listOf(false,true))for(theme in listOf(true,false)) {
            ui.runOnUiThread { ar=language;dark=theme };ui.waitForIdle()
            val amount=if(language)"المبلغ"else"Amount"
            ui.onNodeWithText(amount).performScrollTo().performTouchInput { click() }.performTextReplacement("12.34")
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.any { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            perform(amount)
            try {
                ui.waitUntil(5000){
                    ui.onAllNodes(isFocused() and hasSetTextAction() and !hasText("12.34")).fetchSemanticsNodes().isEmpty()&&
                        instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                }
            }catch(failure:ComposeTimeoutException) {
                runCatching {
                    val focus=instrumentation.uiAutomation.rootInActiveWindow?.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT)
                    val prefix="qa-ux01-focus-$action-$language-$theme-${context.resources.configuration.fontScale}"
                    File(context.filesDir,"$prefix.json").writeText(JSONObject().put("action",action).put("arabic",language).put("dark",theme).put("focus",focus?.toString()).put("focusedFields",ui.onAllNodes(isFocused() and hasSetTextAction()).fetchSemanticsNodes().size).toString())
                    val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
                    try { File(context.filesDir,"$prefix.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
                }.exceptionOrNull()?.let(failure::addSuppressed)
                throw failure
            }
            ui.onNodeWithText("12.34").assertExists()
            val prefix="qa-ux01-focus-$action-$language-$theme-${context.resources.configuration.fontScale}"
            File(context.filesDir,"$prefix-pass.json").writeText(JSONObject().put("action",action).put("arabic",language).put("dark",theme).put("fontScale",context.resources.configuration.fontScale).put("amount","12.34").put("keyboardVisible",false).put("otherFieldFocused",false).toString())
            if(action=="choice") {
                val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
                try { File(context.filesDir,"$prefix-pass.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
            }
        }
    }
    @Test fun imeDoneDoesNotRefocusAnotherField()=modes("ime") { ui.onNodeWithText(it).performImeAction() }
    @Test fun enterDoesNotRefocusAnotherField()=modes("enter") {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("input keyevent 66")).use { it.readBytes() }
    }
    @Test fun returningFromChoiceDoesNotReopenTheKeyboard()=modes("choice") {
        ui.onNodeWithText(if(ar)"العملة"else"Currency").performClick()
        ui.onNodeWithText("EUR",useUnmergedTree=true).performClick()
        ui.onNodeWithText("EUR").assertExists()
    }
    @Test fun closingChoiceDoesNotReopenTheKeyboard()=modes("close") {
        ui.onNodeWithText(if(ar)"العملة"else"Currency").performClick()
        ui.onNodeWithText(if(ar)"إغلاق"else"Close").performClick()
        ui.onNodeWithText("EGP").assertExists()
    }
    @Test fun backingOutOfChoiceDoesNotReopenTheKeyboard()=modes("back") {
        ui.onNodeWithText(if(ar)"العملة"else"Currency").performClick()
        val close=if(ar)"إغلاق"else"Close"
        ui.onNodeWithText(close).assertIsDisplayed()
        ui.waitUntil(5000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("input keyevent 4")).use { it.readBytes() }
        ui.waitUntil(5000){ui.onAllNodesWithText(close).fetchSemanticsNodes().isEmpty()}
        ui.onNodeWithText("EGP").assertExists()
    }
}
