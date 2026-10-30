package com.saldovault.app

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File

/** Real create editor and native SettingToggle; Cancel is the only persistence action. */
@RunWith(AndroidJUnit4::class)
class RecurringOptInPresentationTest {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val context=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<ComponentActivity>
    private lateinit var before:String
    private lateinit var folder:File
    private var mode by mutableStateOf(0)
    private var visible by mutableStateOf(true)
    private var flags:Int?=null

    @Before fun setup():Unit=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        withTimeout(20000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
        before=repo.fingerprint()
        check(before=="6ec307854a40d4320d594e6fb772d2dd2690054ea7f0ac548f4492400cd027d2")
        val original=repo.snapshot();check(original.entries.isEmpty()&&original.userAccounts().isEmpty())
        val label=InstrumentationRegistry.getArguments().getString("evaluationLabel")?:"opt-in"
        require(Regex("[a-z0-9-]{1,32}").matches(label))
        folder=File(context.filesDir,"qa-rec05-ui/$label");check(!folder.exists());check(folder.mkdirs())
        flags=instrumentation.uiAutomation.serviceInfo.flags
        instrumentation.uiAutomation.serviceInfo=instrumentation.uiAutomation.serviceInfo.apply {
            flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        scenario=ActivityScenario.launch(ComponentActivity::class.java)
        scenario.onActivity { activity->
            val model=ViewModelProvider(activity)[VaultModel::class.java]
            activity.setContent {
                val ar=mode>=2
                CompositionLocalProvider(LocalArabic provides ar,LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    MaterialTheme(colorScheme=vaultColorScheme(mode%2==0),typography=compactTypography(ar)) {
                        key(mode){if(visible)RecurringEditor(original,model){visible=false}}
                    }
                }
            }
        }
    }
    @After fun cleanup():Unit=runBlocking {
        if(::scenario.isInitialized)scenario.close()
        flags?.let { original->instrumentation.uiAutomation.serviceInfo=instrumentation.uiAutomation.serviceInfo.apply { flags=original } }
        if(::before.isInitialized) {
            val after=repo.fingerprint()
            if(::folder.isInitialized)File(folder,"wallet.json").writeText(JSONObject().put("before",before).put("after",after).put("exactWalletUnchanged",before==after).toString())
            assertEquals("Cancelling the opt-in editor changed the wallet",before,after)
        }
    }
    @Test fun defaultOffCanBeEnabledDisabledAndCancelledInBothLanguagesAndThemes() {
        val results=JSONArray()
        for(index in 0..3) {
            ui.runOnUiThread { mode=index;visible=true };ui.waitForIdle()
            val ar=index>=2
            val title=if(ar)"تجهيز القيود المتوقعة تلقائياً"else"Automatically prepare expected records"
            val toggle=ui.onNode(isToggleable() and hasText(title))
            toggle.performScrollTo().assertIsDisplayed().assertIsOff()
            toggle.performClick().assertIsOn()
            ui.waitUntil(10000){instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString()==context.packageName}
            assertEquals(context.packageName,instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString())
            val image=requireNotNull(instrumentation.uiAutomation.takeScreenshot())
            try { File(folder,"${if(ar)"ar"else"en"}-${if(index%2==0)"dark"else"light"}-opt-in.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally{image.recycle()}
            toggle.performClick().assertIsOff()
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
            ui.waitForIdle();ui.runOnIdle { assertFalse(visible) }
            results.put(JSONObject().put("language",if(ar)"ar"else"en").put("theme",if(index%2==0)"dark"else"light")
                .put("fontScale",context.resources.configuration.fontScale).put("defaultOff",true).put("enabled",true).put("disabled",true).put("cancelled",true))
            File(folder,"modes.json").writeText(results.toString(2))
        }
        assertEquals(4,results.length())
    }
}
