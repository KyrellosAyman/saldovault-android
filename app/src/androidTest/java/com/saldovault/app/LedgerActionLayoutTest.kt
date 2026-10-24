package com.saldovault.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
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
import java.util.UUID

/** Actual full native layout, synthetic debug emulator only; never posts an entry. */
@RunWith(AndroidJUnit4::class)
class LedgerActionLayoutTest {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<MainActivity>
    private lateinit var original:String
    private lateinit var prior:Map<String,DocumentRow?>
    @Before fun prepare():Unit=runBlocking {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        withTimeout(20000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
        repo.seed();original=repo.fingerprint()
        prior=listOf("language","theme","appLock","privacyScreen").associateWith { repo.dao.document("setting:$it") }
        repo.setting("language","en");repo.setting("theme","dark");repo.setting("appLock","false");repo.setting("privacyScreen","false")
        scenario=ActivityScenario.launch(MainActivity::class.java)
        ui.waitUntil(120000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
    }
    @After fun close():Unit=runBlocking { withContext(NonCancellable) {
        if(::scenario.isInitialized)scenario.close()
        if(::prior.isInitialized)repo.db.withTransaction { prior.forEach { (key,row)->if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row) } }
        if(::original.isInitialized)assertEquals("Layout check changed the wallet",original,repo.fingerprint())
    } }
    @Test fun addNeverCoversReviewInFourModes() {
        val folder=File(context.filesDir,"qa-ux01b").apply { mkdirs() };val suffix=UUID.randomUUID().toString().take(8)
        val rows=JSONArray();val failures=mutableListOf<String>()
        try {
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                val language=if(ar)"ar"else"en"
                runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
                ui.waitUntil(30000){var ready=false;scenario.onActivity { val s=ViewModelProvider(it)[VaultModel::class.java].state.value;ready=s?.setting("language","en")==language&&s.setting("theme","dark")==theme };ready}
                val review=ui.onNode(hasText(if(ar)"مراجعة المعاملات"else"Review inbox",substring=true) and hasClickAction()).performScrollTo().assertIsDisplayed()
                val add=ui.onNodeWithContentDescription(if(ar)"إضافة معاملة"else"Add entry").assertIsDisplayed()
                val a=review.fetchSemanticsNode().boundsInRoot;val b=add.fetchSemanticsNode().boundsInRoot
                val overlap=(minOf(a.right,b.right)-maxOf(a.left,b.left)).coerceAtLeast(0f)*(minOf(a.bottom,b.bottom)-maxOf(a.top,b.top)).coerceAtLeast(0f)
                val touch=add.fetchSemanticsNode().touchBoundsInRoot
                val targetFits=touch.width+0.5f>=48*context.resources.displayMetrics.density&&touch.height+0.5f>=48*context.resources.displayMetrics.density
                rows.put(JSONObject().put("language",language).put("theme",theme).put("fontScale",context.resources.configuration.fontScale).put("review",a.toString()).put("add",b.toString()).put("overlapPixels",overlap).put("touch48dp",targetFits))
                if(overlap>0f||!targetFits)failures+="$language/$theme overlap=$overlap touch48dp=$targetFits"
                val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
                try { File(folder,"$suffix-$language-$theme.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
            }
        }finally { File(folder,"$suffix-result.json").writeText(rows.toString(2)) }
        assertTrue("Ledger actions collide or lose touch target: ${failures.joinToString()}",failures.isEmpty())
    }
}
