package com.saldovault.app

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.view.WindowManager
import android.view.accessibility.AccessibilityWindowInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TestName
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/** In-memory VoicePage presentation only: never start/stop a service or persist a fixture. */
class VoiceAmountPrivacyPhase {
    @get:Rule val ui=createEmptyComposeRule()
    @get:Rule val testName=TestName()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var wallet:VaultState
    private lateinit var before:JSONObject
    private lateinit var folder:File
    private var scenario:ActivityScenario<MainActivity>?=null
    private var automationFlags:Int?=null
    private var qualified=false
    private var originalSecure:Boolean?=null
    private var secureRestored=false
    private val captures=JSONArray()

    private fun doc(row:DocumentRow)=JSONObject().put("id",row.id).put("kind",row.kind).put("payload",row.payload).put("updatedAt",row.updatedAt)
    private suspend fun rawWallet():JSONObject=repo.db.withTransaction {
        JSONObject().put("fingerprint",repo.fingerprint())
            .put("accounts",JSONArray(repo.dao.accounts().sortedBy { it.id }.map { a->JSONObject().put("id",a.id).put("name",a.name).put("currency",a.currency).put("type",a.type).put("archived",a.archived) }))
            .put("entries",JSONArray(repo.dao.entries().sortedBy { it.entry.id }.map { e->JSONObject().put("journal",JsonCodec.entry(e.domain()))
                .put("rawPostings",JSONArray(e.postings.sortedBy { it.id }.map { p->JSONObject().put("id",p.id).put("entryId",p.entryId).put("accountId",p.accountId).put("signedMinor",p.signedMinor).put("currency",p.currency).put("categoryId",p.categoryId?:JSONObject.NULL) })) }))
            .put("documents",JSONArray(repo.dao.documents().sortedBy { it.id }.map(::doc)))
    }
    private fun persist(name:String,value:JSONObject) {
        val file=File(folder,"$name.json");check(!file.exists())
        val text=value.toString(2)
        FileOutputStream(file).use { stream->stream.write(text.toByteArray(Charsets.UTF_8));stream.fd.sync() }
        check(file.readText(Charsets.UTF_8)==text)
    }
    @Before fun guard():Unit=runBlocking {
        check(Build.VERSION.SDK_INT>=33&&Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE!=0)
        assertNotEquals("Root must deny notifications before this test",PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS))
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,24}").matches(label))
        folder=File(context.filesDir,"qa-voice-amount-privacy/$label/${testName.methodName}");check(!folder.exists()&&folder.mkdirs())
        repo.db.withTransaction { wallet=repo.snapshot();before=rawWallet() }
        val bank=wallet.userAccounts().single();assertEquals("Compact bank",bank.name);assertEquals("EGP",bank.currency);assertEquals(8750L,wallet.balance(bank.id));assertEquals(2,wallet.entries.size)
        assertEquals(listOf(Posting(bank.id,10000,Currency.EGP),Posting("equity:EGP",-10000,Currency.EGP)).sortedBy { it.accountId },wallet.entries.single { it.kind==EntryKind.OPENING }.postings.sortedBy { it.accountId })
        assertEquals(listOf(Posting(bank.id,-1250,Currency.EGP),Posting("food:EGP",1250,Currency.EGP,"food:EGP")).sortedBy { it.accountId },wallet.entries.single { it.kind==EntryKind.EXPENSE }.postings.sortedBy { it.accountId })
        assertTrue(wallet.docs("voice").isEmpty()&&wallet.docs("voicechunk").isEmpty())
        assertEquals("false",wallet.setting("appLock","false"));assertEquals("false",wallet.setting("privacyScreen","true"));assertEquals("false",wallet.setting("hideAmounts","false"))
        persist("preimage",before)
        assertEquals(before.getString("fingerprint"),repo.fingerprint())
        automationFlags=instrumentation.uiAutomation.serviceInfo.flags
        instrumentation.uiAutomation.serviceInfo=instrumentation.uiAutomation.serviceInfo.apply { flags=flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
    }
    @After fun finish():Unit=runBlocking {
        try { try { restoreSecureWindow() }finally { scenario?.close() } }finally {
            try { if(::before.isInitialized) {
                val after=rawWallet();val exact=listOf("accounts","entries","documents").all { before.getJSONArray(it).toString()==after.getJSONArray(it).toString() }
                if(::folder.isInitialized) {
                    persist("after",after)
                    persist("guard",JSONObject().put("before",before.getString("fingerprint")).put("after",after.getString("fingerprint"))
                        .put("rawRowsUnchanged",exact).put("walletUnchanged",exact&&before.getString("fingerprint")==after.getString("fingerprint"))
                        .put("presentationAssertionsPassed",qualified).put("actualServiceQualified",false)
                        .put("testOnlyWindowOverride",originalSecure!=null).put("originalFlagSecure",originalSecure?:JSONObject.NULL).put("exactWindowStateRestored",secureRestored))
                }
                assertTrue("Read-only voice fixture changed raw wallet rows",exact);assertEquals(before.getString("fingerprint"),after.getString("fingerprint"))
            } }finally { automationFlags?.let { original->instrumentation.uiAutomation.serviceInfo=instrumentation.uiAutomation.serviceInfo.apply { flags=original } } }
        }
    }
    private fun restoreSecureWindow() {
        originalSecure?.let { original->scenario?.onActivity { activity->
            if(original)activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            secureRestored=(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE!=0)==original
            assertTrue("Restore the exact original window flag before Activity close",secureRestored)
        } }
    }

    private fun bounds(node:SemanticsNodeInteraction):JSONObject {
        val semantic=node.fetchSemanticsNode();val at=semantic.positionOnScreen;val root=semantic.boundsInRoot;val expanded=semantic.touchBoundsInRoot
        val visual=RectF(at.x,at.y,at.x+semantic.size.width,at.y+semantic.size.height)
        val touch=RectF(at.x+expanded.left-root.left,at.y+expanded.top-root.top,at.x+expanded.right-root.left,at.y+expanded.bottom-root.top).apply { union(visual) }
        val automation=instrumentation.uiAutomation;if(Build.VERSION.SDK_INT>=34)automation.clearCache()
        val windows=automation.windows
        val window=windows.singleOrNull { it.type==AccessibilityWindowInfo.TYPE_APPLICATION&&it.isFocused&&it.root?.packageName?.toString()==context.packageName }
        val app=window?.let { Rect().also(it::getBoundsInScreen) }
        val screen=context.resources.displayMetrics;val density=semantic.layoutInfo.density.density;val minimum=48*density
        val noIme=windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        val clear=app!=null&&!app.isEmpty&&app.left>=0&&app.top>=0&&app.right<=screen.widthPixels&&app.bottom<=screen.heightPixels&&
            RectF(app).contains(visual)&&RectF(app).contains(touch)&&touch.left>=0&&touch.top>=0&&touch.right<=screen.widthPixels&&touch.bottom<=screen.heightPixels&&
            touch.width()+0.5f>=minimum&&touch.height()+0.5f>=minimum&&noIme
        return JSONObject().put("visual",JSONArray(listOf(visual.left,visual.top,visual.right,visual.bottom))).put("touch",JSONArray(listOf(touch.left,touch.top,touch.right,touch.bottom)))
            .put("focusedApp",app?.let { JSONArray(listOf(it.left,it.top,it.right,it.bottom)) }?:JSONObject.NULL).put("focusedPackage",window?.root?.packageName?.toString()?:JSONObject.NULL)
            .put("screen",JSONArray(listOf(screen.widthPixels,screen.heightPixels))).put("density",density).put("fontScale",semantic.layoutInfo.density.fontScale)
            .put("minimumTouchPx",minimum).put("noIme",noIme).put("completeTargetContained",clear)
    }
    private fun captureWindow():JSONObject {
        var result=JSONObject()
        ui.waitUntil(10000) {
            val automation=instrumentation.uiAutomation;if(Build.VERSION.SDK_INT>=34)automation.clearCache()
            val window=automation.windows.singleOrNull { it.type==AccessibilityWindowInfo.TYPE_APPLICATION&&it.isFocused&&it.root?.packageName?.toString()==context.packageName }
            val app=window?.let { Rect().also(it::getBoundsInScreen) };val screen=context.resources.displayMetrics
            if(window==null||app==null||app.isEmpty||app.left<0||app.top<0||app.right>screen.widthPixels||app.bottom>screen.heightPixels)return@waitUntil false
            result=JSONObject().put("id",window.id).put("type",window.type).put("focused",window.isFocused).put("package",window.root?.packageName?.toString())
                .put("bounds",JSONArray(listOf(app.left,app.top,app.right,app.bottom))).put("screen",JSONArray(listOf(screen.widthPixels,screen.heightPixels)))
            true
        }
        return result
    }
    private fun capture(name:String) {
        check(originalSecure!=null&&!secureRestored) { "Layout pixels require the scoped synthetic window override" }
        scenario!!.onActivity { assertEquals(0,it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) }
        val window=captureWindow();val entry=JSONObject().put("name",name).put("focusedAppBefore",window).put("testOnlyFlagSecureOverride",true)
            .put("originalFlagSecure",originalSecure).put("flagSecureDuringCapture",false)
        captures.put(entry)
        val file=File(folder,"$name.png");check(!file.exists());val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        try { FileOutputStream(file).use { stream->check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,stream));stream.fd.sync() } }finally { image.recycle() }
        val after=captureWindow();entry.put("focusedAppAfter",after)
        assertEquals("Capture must remain in the same focused app window",window.toString(),after.toString())
        scenario!!.onActivity { assertEquals(0,it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) }
    }
    private fun present(ar:Boolean,status:String) {
        val overrideTheme=InstrumentationRegistry.getArguments().getString("qaTheme")?.also { require(it in listOf("dark","light")) }
        val requestedTheme=overrideTheme?:wallet.setting("theme","dark")
        val dark=requestedTheme=="dark"||requestedTheme=="system"&&(context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES
        val uuid=UUID.randomUUID().toString();val sentinel="PRIVATE TRANSCRIPT 123456789 $uuid";val rawError="PRIVATE RAW ERROR 123456789 $uuid"
        val history=DocumentRow(uuid,"voice",JSONObject().put("status","ready").put("startedAt",1).put("transcript",sentinel).put("error",rawError).put("manualEdit",true).toString(),1)
        val active=if(status=="closed")emptyList()else listOf(DocumentRow(UUID.randomUUID().toString(),"voice",JSONObject().put("status",status).put("startedAt",2).put("transcript",sentinel).put("processingError",rawError).toString(),2))
        val settings=listOf(DocumentRow("setting:hideAmounts","setting","true",0),DocumentRow("setting:language","setting",if(ar)"ar"else"en",0),DocumentRow("setting:speechAttention","setting",rawError,0))
        val state=wallet.copy(documents=wallet.documents.filter { it.id !in settings.map { row->row.id } }+settings+history+active)
        val report=JSONObject().put("language",if(ar)"ar"else"en").put("syntheticStatus",status).put("actualServiceQualified",false)
            .put("requestedTheme",requestedTheme).put("qaThemeOverride",overrideTheme?:JSONObject.NULL).put("androidFontScale",context.resources.configuration.fontScale)
            .put("captures",captures).put("testOnlyFlagSecureOverride",true)
            .put("scope","Read-only in-memory VoicePage presentation; direct content bypasses root route gate; no Start/Stop/Show click or service execution")
            .put("fixtureDocuments",JSONArray((settings+history+active).map(::doc))).put("notificationPermissionDenied",true).put("passed",false)
        persist("fixture",report)
        scenario=ActivityScenario.launch(MainActivity::class.java)
        scenario!!.onActivity { activity->
            // @Before authenticates the synthetic emulator and original privacy settings.
            originalSecure=activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE!=0
            report.put("originalFlagSecure",originalSecure)
            val model=ViewModelProvider(activity)[VaultModel::class.java]
            activity.setContent {
                CompositionLocalProvider(LocalAmountsHidden provides true,LocalArabic provides ar,LocalBusy provides false,LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    MaterialTheme(colorScheme=vaultColorScheme(dark),typography=compactTypography(ar)) {
                        val palette=MaterialTheme.colorScheme;val fontScale=LocalDensity.current.fontScale
                        SideEffect { report.put("actualPaletteDark",palette.background.luminance()<0.5f).put("actualBackgroundArgb",palette.background.toArgb()).put("actualSurfaceArgb",palette.surface.toArgb()).put("composeFontScale",fontScale) }
                        Surface(Modifier.fillMaxSize()) { Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) { VoicePage(state,model,activity) } }
                    }
                }
            }
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            assertEquals(0,activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)
        }
        val start=if(ar)"بدء التسجيل"else"Start recording"
        val stop=if(status=="processing"){if(ar)"إيقاف التفريغ مؤقتاً"else"Pause processing"}else{if(ar)"إيقاف التسجيل"else"Stop recording"}
        try {
            ui.waitUntil(30000){ui.onAllNodesWithText(start,substring=false).fetchSemanticsNodes().isNotEmpty()}
            ui.waitForIdle();capture("initial")
            for(unmerged in listOf(false,true)) {
                ui.onAllNodesWithText(sentinel,substring=true,useUnmergedTree=unmerged).assertCountEquals(0)
                ui.onAllNodesWithText(rawError,substring=true,useUnmergedTree=unmerged).assertCountEquals(0)
                for(text in listOf("Edit transcript","تعديل النص","Play original audio","تشغيل الصوت الأصلي","Remove original audio","إزالة الصوت الأصلي","Resume saved audio","استكمال الصوت المحفوظ","Audio storage","تخزين الصوت","Keep original audio · days · 0 means forever","الاحتفاظ بالصوت الأصلي · أيام · صفر دائماً"))ui.onAllNodesWithText(text,substring=false,useUnmergedTree=unmerged).assertCountEquals(0)
            }
            ui.onAllNodes(isDialog()).assertCountEquals(0)
            ui.onNodeWithText(if(ar)"إظهار المبالغ"else"Show amounts",substring=false).assertExists()
            ui.onNodeWithText(if(ar)"تعذر إكمال إجراء الصوت. حاول مجدداً."else"The audio action couldn't finish. Try again.").assertExists()
            val controls=JSONArray()
            report.put("controls",controls)
            for(label in listOf(start,stop)) {
                val node=ui.onNodeWithText(label,substring=false);node.performScrollTo().assertIsDisplayed().assertHasClickAction()
                val enabled=if(label==start)status=="closed"else status!="closed"
                if(enabled)node.assertIsEnabled()else node.assertIsNotEnabled()
                var last="";var stable=0;var current=JSONObject()
                try { ui.waitUntil(10000) {
                        current=bounds(node);val encoded=current.toString()
                        stable=if(current.getBoolean("completeTargetContained")&&encoded==last)stable+1 else 0;last=encoded
                        stable>=2
                    }
                }finally { controls.put(JSONObject().put("label",label).put("enabled",enabled).put("stableSamples",stable).put("bounds",current)) }
                capture(if(label==start)"start-control"else"stop-control")
            }
            report.put("controls",controls).put("privateEvidenceAbsent",true).put("sanitizedAttentionPresent",true)
            qualified=true
        }finally {
            report.put("composedTexts",JSONArray(ui.onAllNodes(SemanticsMatcher("Text nodes"){it.config.getOrNull(SemanticsProperties.Text)!=null},useUnmergedTree=true).fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text].map { text->text.text } }))
            var finalFrameSaved=false
            try { capture("final");finalFrameSaved=true }finally {
                try { restoreSecureWindow() }finally {
                    report.put("exactWindowStateRestored",secureRestored).put("passed",qualified&&finalFrameSaved&&secureRestored);persist("observation",report)
                }
            }
        }
    }
    @Test fun englishClosed()=present(false,"closed")
    @Test fun englishRecording()=present(false,"recording")
    @Test fun englishProcessing()=present(false,"processing")
    @Test fun arabicClosed()=present(true,"closed")
    @Test fun arabicRecording()=present(true,"recording")
    @Test fun arabicProcessing()=present(true,"processing")
}
