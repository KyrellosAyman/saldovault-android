package com.saldovault.app

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.*
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.util.UUID

/** Real shared components, explicit font-scale fixtures and no ledger fixture writes. */
@RunWith(AndroidJUnit4::class)
class CategoryIconLayoutTest {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<MainActivity>
    private lateinit var original:String
    private data class Mode(val scale:Float=1f,val ar:Boolean=false,val dark:Boolean=true)
    private var mode by mutableStateOf(Mode())
    @Before fun prepare():Unit=runBlocking {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        repo.seed();original=repo.fingerprint()
        val category=DocumentRow("qa-food","category",JSONObject().put("en","Food").put("ar","طعام").put("icon","🍽").put("accent","#D9B76A").put("aliases",JSONArray()).toString())
        val entry=JournalEntry("qa-icon-entry","qa-icon-entry",EntryKind.EXPENSE,Instant.parse("2026-10-24T08:00:00Z"),"Food · طعام",listOf(Posting("qa-cash",-12500,Currency.EGP),Posting("qa-food:EGP",12500,Currency.EGP)))
        val state=VaultState(listOf(AccountRow("qa-cash","Synthetic cash","EGP","ASSET"),AccountRow("qa-food:EGP","Food","EGP","EXPENSE")),listOf(entry),listOf(category))
        scenario=ActivityScenario.launch(MainActivity::class.java)
        ui.waitUntil(120000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
        ui.waitForIdle()
        scenario.onActivity { activity->
            activity.setContent {
                val current=mode
                CompositionLocalProvider(LocalDensity provides Density(context.resources.displayMetrics.density,current.scale),LocalLayoutDirection provides if(current.ar)LayoutDirection.Rtl else LayoutDirection.Ltr,LocalArabic provides current.ar) {
                    MaterialTheme(colorScheme=vaultColorScheme(current.dark),typography=compactTypography(current.ar)) {
                        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
                            Column(Modifier.safeDrawingPadding().padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                                Text("CAT-02A · ${current.scale} · ${if(current.ar)"AR"else"EN"} · ${if(current.dark)"dark"else"light"}")
                                Box(Modifier.testTag("cat-entry")){EntryCard(state,entry)}
                                CategoryIcon(state.categoryRows().single(),state,Modifier.testTag("cat-reference"))
                                CategoryIcon(state.categoryRows().single().copy(icon="lucide:wallet"),state,Modifier.testTag("cat-vector"))
                            }
                        }
                    }
                }
            }
            activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
    @After fun close()=runBlocking {
        if(::scenario.isInitialized)scenario.close()
        if(::original.isInitialized)assertEquals(original,repo.fingerprint())
    }
    @Test fun ledgerAndReferenceEmojiFitAtThreeFontScalesInFourModes() {
        val suffix=UUID.randomUUID().toString().take(8)
        val folder=File(context.filesDir,"qa-cat02-icons").apply { mkdirs() }
        val results=JSONArray();val failures=mutableListOf<String>()
        for(scale in listOf(1f,1.4f,2f))for(ar in listOf(false,true))for(dark in listOf(true,false)) {
            ui.runOnUiThread { mode=Mode(scale,ar,dark) };ui.waitForIdle()
            val label="$scale-${if(ar)"ar"else"en"}-${if(dark)"dark"else"light"}"
            for(tag in listOf("cat-entry","cat-reference")) {
                val node=if(tag=="cat-entry")ui.onNode(hasText("🍽") and hasAnyAncestor(hasTestTag(tag)),useUnmergedTree=true)else ui.onNodeWithTag(tag,useUnmergedTree=true)
                node.assertIsDisplayed()
                val layouts=mutableListOf<TextLayoutResult>();node.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                check(layouts.size==1)
                // Paragraph width can include unused available space; require the actual line to fit.
                val r=layouts.single();val fits=r.lineCount==1&&!r.didOverflowHeight&&r.getLineBottom(0)<=r.size.height+0.5f&&r.getLineRight(0)<=r.size.width+0.5f&&r.getLineLeft(0)>=-0.5f
                results.put(JSONObject().put("mode",label).put("component",tag).put("width",r.size.width).put("height",r.size.height).put("lines",r.lineCount).put("paragraphWidth",r.multiParagraph.width).put("paragraphHeight",r.multiParagraph.height).put("lineBottom",r.getLineBottom(0)).put("lineRight",r.getLineRight(0)).put("overflowWidth",r.didOverflowWidth).put("overflowHeight",r.didOverflowHeight).put("overflow",r.hasVisualOverflow).put("fits",fits))
                if(!fits)failures.add("$label/$tag ${r.size} bottom=${r.getLineBottom(0)} overflow=${r.hasVisualOverflow}")
            }
            ui.onNodeWithTag("cat-vector").assertWidthIsEqualTo(28.dp).assertHeightIsEqualTo(28.dp)
            val bitmap=ui.stableNativeScreenshot(instrumentation.uiAutomation)
            try { File(folder,"$suffix-$label.png").outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { bitmap.recycle() }
        }
        File(folder,"$suffix-layout.json").writeText(results.toString(2))
        assertTrue("Clipped category emoji: ${failures.joinToString()}",failures.isEmpty())
    }
}
