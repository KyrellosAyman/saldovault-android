package com.saldovault.app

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
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*

/** Read-only presentation of the retained, synthetic CARD03 links; never prepares money. */
class EntryEvidencePresentationTest {
    @get:Rule val ui=createEmptyComposeRule()
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<ComponentActivity>
    private lateinit var original:String
    private var ar by mutableStateOf(false)
    private var dark by mutableStateOf(true)
    private lateinit var sources:List<String>
    @Before fun setup()=runBlocking {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        original=repo.fingerprint()
        val state=repo.snapshot()
        val evidence=state.docs("source").filter { JSONObject(it.payload).optString("sourceId") in setOf("qa-card03-debit","qa-card03-credit") }
        require(evidence.size==2)
        sources=evidence.map { JSONObject(it.payload).getString("text") }
        val ids=evidence.map { it.id }.toSet()
        val links=state.docs("captureLink").map { JSONObject(it.payload) }.filter { it.getString("evidence") in ids }
        require(links.size==2&&links.none { it.optBoolean("voided") })
        val entry=links.map { it.getString("entry") }.distinct().single()
        scenario=ActivityScenario.launch(ComponentActivity::class.java)
        scenario.onActivity { activity->
            val model=ViewModelProvider(activity)[VaultModel::class.java]
            activity.setContent {
                CompositionLocalProvider(LocalArabic provides ar,LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    MaterialTheme(colorScheme=vaultColorScheme(dark),typography=compactTypography(ar)) { EntryDetails(state,model,entry,{},{}) }
                }
            }
        }
        ui.waitForIdle()
    }
    @After fun close()=runBlocking {
        if(::scenario.isInitialized)scenario.close()
        if(::original.isInitialized)assertEquals(original,repo.fingerprint())
    }
    @Test fun linkedOriginalsAndUndoAreVisibleInFourModes() {
        ui.waitUntil(5000) { sources.all { ui.onAllNodesWithText(it).fetchSemanticsNodes().size==1 } }
        for(language in listOf(false,true))for(theme in listOf(true,false)) {
            ui.runOnUiThread { ar=language;dark=theme };ui.waitForIdle()
            for(text in sources)ui.onNodeWithText(text).performScrollTo().assertIsDisplayed()
            ui.onAllNodesWithText(if(language)"إلغاء الربط"else"Undo link").assertCountEquals(2)
        }
    }
}
