package com.saldovault.app

import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.TextLayoutResult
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
    @get:Rule(order=0) val preimage=BackupFixturePreimage()
    @get:Rule(order=1) val ui=createEmptyComposeRule()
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
    @Test fun categoryValidationStaysVisibleInsideEditorInFourModes() {
        val folder=File(context.filesDir,"qa-cat01a").apply { mkdirs() };val suffix=UUID.randomUUID().toString().take(8)
        val rows=JSONArray();val failures=mutableListOf<String>()
        val categories=runBlocking { repo.metadata(listOf("category")).categoryRows() };val duplicate=categories.first();check(listOf(duplicate.english,duplicate.arabic).all { it.isNotBlank()&&it.length<=60 })
        val controlName="Category validation control";check(categories.flatMap { listOf(it.english,it.arabic) }.none { com.saldovault.core.CategoryResolver.normalize(it)==com.saldovault.core.CategoryResolver.normalize(controlName) })
        val automation=instrumentation.uiAutomation;val priorFlags=automation.serviceInfo.flags
        automation.serviceInfo=automation.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        fun settleWithoutKeyboard(expectKeyboard:Boolean=false) {
            fun keyboardVisible()=automation.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            if(expectKeyboard)ui.waitUntil(15000){keyboardVisible()}
            if(keyboardVisible())android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input keyevent 4")).use { check(it.readBytes().isEmpty()) }
            ui.waitUntil(15000){!keyboardVisible()}
            ui.stableNativeScreenshot(automation).recycle()
            check(!keyboardVisible()) { "Keyboard reappeared after teardown" }
        }
        fun nativeNamed(node:android.view.accessibility.AccessibilityNodeInfo?,label:String):android.view.accessibility.AccessibilityNodeInfo? {
            if(node==null||!node.refresh())return null
            if(node.isVisibleToUser&&(node.text?.toString()==label||node.contentDescription?.toString()==label))return node
            for(index in 0 until node.childCount)nativeNamed(node.getChild(index),label)?.let { return it }
            return null
        }
        try {
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                val language=if(ar)"ar"else"en"
                runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
                ui.waitUntil(30000){var ready=false;scenario.onActivity { val s=ViewModelProvider(it)[VaultModel::class.java].state.value;ready=s?.setting("language","en")==language&&s.setting("theme","dark")==theme };ready}
                settleWithoutKeyboard()
                ui.onNodeWithTag("nav-more").performClick()
                ui.stableNativeScreenshot(automation).recycle()
                ui.onNodeWithText(if(ar)"الفئات والأيقونات"else"Categories & icons").performScrollTo().performClick()
                ui.stableNativeScreenshot(automation).recycle()
                for(kind in listOf("empty","duplicate","arabic-duplicate","color")) {
                    val before=runBlocking { repo.fingerprint() }
                    val entryLabel=if(ar)"فئة جديدة"else"New category"
                    val newCategory=ui.onNodeWithText(entryLabel).performScrollTo().assertIsDisplayed()
                    val composeEntryBounds=newCategory.fetchSemanticsNode().boundsInRoot.toString()
                    val frame=ui.stableNativeScreenshot(automation)
                    val screen=android.graphics.Rect(0,0,frame.width,frame.height)
                    try { if(kind=="empty")File(folder,"$suffix-$language-$theme-entry-before.png").outputStream().use { check(frame.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { frame.recycle() }
                    ui.waitUntil(10000){nativeNamed(automation.rootInActiveWindow,entryLabel)!=null}
                    var action=nativeNamed(automation.rootInActiveWindow,entryLabel)
                    while(action!=null&&!action.isClickable)action=action.parent
                    val nativeEntryBounds=android.graphics.Rect();requireNotNull(action).getBoundsInScreen(nativeEntryBounds)
                    check(action.isEnabled&&action.isVisibleToUser&&action.packageName?.toString()==context.packageName&&nativeEntryBounds.width()>0&&nativeEntryBounds.height()>0&&screen.contains(nativeEntryBounds))
                    android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input tap ${nativeEntryBounds.centerX()} ${nativeEntryBounds.centerY()}")).use { check(it.readBytes().isEmpty()) }
                    val english=if(ar)"الاسم بالإنجليزية"else"English name"
                    ui.waitUntil(10000){ui.onAllNodesWithText(english).fetchSemanticsNodes().isNotEmpty()}
                    val actualName=ui.onNodeWithText(english).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
                    if(actualName.isNotEmpty()) {
                        val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
                        try { File(folder,"$suffix-$language-$theme-$kind-wrong-editor.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
                        File(folder,"$suffix-$language-$theme-$kind-wrong-editor.txt").writeText(ui.onAllNodes(isRoot(),useUnmergedTree=true).printToString())
                    }
                    assertEquals("New-category validation must never save an existing category","",actualName)
                    val accent=if(ar)"لون التمييز · \u2066#RRGGBB\u2069"else"Accent · #RRGGBB"
                    val name=when(kind){"duplicate"->duplicate.english;"color","arabic-duplicate"->controlName;else->""}
                    if(name.isNotEmpty())ui.onNodeWithText(english).performTextInput(name)
                    if(kind=="arabic-duplicate")ui.onNodeWithText(if(ar)"الاسم بالعربية"else"Arabic name").performTextInput(duplicate.arabic)
                    if(kind=="color")ui.onNodeWithText(accent).performScrollTo().performTextReplacement("invalid")
                    scenario.onActivity { ViewModelProvider(it)[VaultModel::class.java].clearMessage() }
                    val expected=when(kind){
                        "empty"->if(ar)"اكتب اسماً بالإنجليزية من حرف إلى ٦٠ حرفاً."else"Enter an English name of 1 to 60 characters."
                        "duplicate","arabic-duplicate"->if(ar)"توجد فئة بهذا الاسم بالفعل. اختر اسماً آخر."else"A category with this name already exists"
                        else->if(ar)"اكتب لوناً بصيغة \u2066#RRGGBB\u2069، مثل \u2066#D9B76A\u2069."else"Enter a colour as #RRGGBB, for example #D9B76A."
                    }
                    val saveLabel=if(ar)"حفظ"else"Save"
                    val save=ui.onNode(hasText(saveLabel) and hasClickAction() and hasAnyAncestor(isDialog()))
                    var beforeSave="not measured";val nativeSaveBounds=android.graphics.Rect()
                    try {
                        settleWithoutKeyboard(expectKeyboard=kind!="empty")
                        val node=save.assertIsEnabled().assertIsDisplayed().fetchSemanticsNode()
                        beforeSave=node.boundsInRoot.toString()
                        val position=node.positionOnScreen
                        val visual=android.graphics.RectF(position.x,position.y,position.x+node.size.width,position.y+node.size.height)
                        val clipped=node.boundsInRoot
                        check(clipped.width+0.5f>=node.size.width&&clipped.height+0.5f>=node.size.height) { "Save is clipped before validation" }
                        ui.waitUntil(10000){nativeNamed(automation.rootInActiveWindow,saveLabel)!=null}
                        var nativeSave=nativeNamed(automation.rootInActiveWindow,saveLabel)
                        while(nativeSave!=null&&!nativeSave.isClickable)nativeSave=nativeSave.parent
                        requireNotNull(nativeSave).getBoundsInScreen(nativeSaveBounds)
                        check(nativeSave.isEnabled&&nativeSave.isVisibleToUser&&nativeSave.packageName?.toString()==context.packageName&&
                            !nativeSaveBounds.isEmpty&&screen.contains(nativeSaveBounds)&&
                            nativeSaveBounds.left<=visual.left+0.5f&&nativeSaveBounds.top<=visual.top+0.5f&&
                            nativeSaveBounds.right>=visual.right-0.5f&&nativeSaveBounds.bottom>=visual.bottom-0.5f) { "Save is not fully available in the active native window" }
                        check(automation.windows.none { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD })
                        android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input tap ${nativeSaveBounds.centerX()} ${nativeSaveBounds.centerY()}")).use { check(it.readBytes().isEmpty()) }
                        ui.waitUntil(10000){var finished=false;scenario.onActivity { val m=ViewModelProvider(it)[VaultModel::class.java];finished=!m.busy.value };finished&&ui.onAllNodes(hasText(expected) and hasAnyAncestor(isDialog()),useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
                    }catch(failure:Throwable) {
                        val key="$suffix-$language-$theme-$kind-wait-failure"
                        runCatching {
                            val observation=JSONObject().put("kind","category-save-wait").put("case",kind).put("language",language).put("theme",theme).put("saveBoundsBefore",beforeSave).put("saveNativeBounds",nativeSaveBounds.toShortString()).put("failure",failure.toString())
                            File(folder,"$key.json").writeText(observation.toString(2))
                            val image=instrumentation.uiAutomation.takeScreenshot();try { File(folder,"$key.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
                            scenario.onActivity { val m=ViewModelProvider(it)[VaultModel::class.java];observation.put("busy",m.busy.value).put("message",m.message.value?:JSONObject.NULL).put("windowFocus",it.hasWindowFocus()) }
                            File(folder,"$key.json").writeText(observation.toString(2))
                            File(folder,"$key.txt").writeText(ui.onRoot(useUnmergedTree=true).printToString())
                        }.onFailure { diagnostic->runCatching { File(folder,"$key-capture-error.txt").writeText(diagnostic.toString()) } }
                        throw failure
                    }
                    val geometry=JSONObject()
                    val visible=runCatching {
                        val node=ui.onNode(hasText(expected) and hasAnyAncestor(isDialog()),useUnmergedTree=true).assertIsDisplayed().fetchSemanticsNode()
                        val layouts=mutableListOf<TextLayoutResult>();check(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts));val text=layouts.single()
                        val bounds=node.boundsInRoot
                        val fits=(0 until text.lineCount).all { line->text.getLineTop(line)>=-0.5f&&text.getLineBottom(line)<=text.size.height+0.5f&&text.getLineLeft(line)>=-0.5f&&text.getLineRight(line)<=text.size.width+0.5f&&!text.isLineEllipsized(line) }&&text.getLineEnd(text.lineCount-1,visibleEnd=true)==expected.length
                        val complete=text.layoutInput.text.text==expected&&text.getLineEnd(text.lineCount-1,visibleEnd=true)==expected.length&&(0 until text.lineCount).none(text::isLineEllipsized)
                        val lineBounds=JSONArray();for(line in 0 until text.lineCount)lineBounds.put(JSONObject().put("left",text.getLineLeft(line)).put("right",text.getLineRight(line)).put("top",text.getLineTop(line)).put("bottom",text.getLineBottom(line)))
                        geometry.put("visibleBounds",bounds.toString()).put("textWidth",text.size.width).put("textHeight",text.size.height).put("lines",lineBounds).put("paragraphOverflow",text.hasVisualOverflow).put("actualLinesFit",fits).put("complete",complete)
                        complete&&bounds.width+0.5f>=text.size.width&&bounds.height+0.5f>=text.size.height
                    }.getOrDefault(false)
                    val correctlyAttributed=kind !in listOf("duplicate","arabic-duplicate")||(
                        ui.onAllNodes(hasText(expected) and hasAnyAncestor(isDialog()),useUnmergedTree=true).fetchSemanticsNodes().size==1&&
                        listOf(english,if(ar)"الاسم بالعربية"else"Arabic name").all { label->!ui.onNodeWithText(label).fetchSemanticsNode().config.contains(SemanticsProperties.Error) })
                    val persisted=runBlocking { repo.fingerprint() }==before
                    var actual:String?=null;scenario.onActivity { actual=ViewModelProvider(it)[VaultModel::class.java].message.value }
                    assertNull("Visible category errors must remain inline",actual)
                    val actions=JSONArray()
                    rows.put(JSONObject().put("language",language).put("theme",theme).put("case",kind).put("entryComposeBounds",composeEntryBounds).put("entryNativeBounds",nativeEntryBounds.toShortString()).put("physicalEntryTap",true).put("saveComposeBounds",beforeSave).put("saveNativeBounds",nativeSaveBounds.toShortString()).put("physicalSaveTap",true).put("expected",expected).put("actualMessage",actual).put("insideEditor",visible).put("errorGeometry",geometry).put("actionBounds",actions).put("fontScale",context.resources.configuration.fontScale).put("correctlyAttributed",correctlyAttributed).put("persistedDataUnchanged",persisted))
                    if(!visible||!correctlyAttributed||!persisted)failures+="$language/$theme/$kind insideEditor=$visible attributed=$correctlyAttributed unchanged=$persisted"
                    val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
                    try { File(folder,"$suffix-$language-$theme-$kind.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
                    ui.onNodeWithText(english).assertTextContains(name)
                    settleWithoutKeyboard()
                    val actionFrame=ui.stableNativeScreenshot(automation)
                    try {
                        for(label in if(ar)listOf("حفظ","إلغاء")else listOf("Save","Cancel")) {
                            val node=ui.onNode(hasText(label) and hasClickAction() and hasAnyAncestor(isDialog())).fetchSemanticsNode()
                            val position=node.positionOnScreen;val dx=position.x-node.positionInRoot.x;val dy=position.y-node.positionInRoot.y
                            val visual=android.graphics.RectF(position.x,position.y,position.x+node.size.width,position.y+node.size.height)
                            val clipped=node.boundsInRoot.let { android.graphics.RectF(it.left+dx,it.top+dy,it.right+dx,it.bottom+dy) }
                            val touch=node.touchBoundsInRoot.let { android.graphics.RectF(it.left+dx,it.top+dy,it.right+dx,it.bottom+dy) }
                            val density=node.layoutInfo.density.density;val minimum=48*density
                            fun onScreen(bounds:android.graphics.RectF)=!bounds.isEmpty&&bounds.left>=-0.5f&&bounds.top>=-0.5f&&bounds.right<=actionFrame.width+0.5f&&bounds.bottom<=actionFrame.height+0.5f
                            val complete=onScreen(visual)&&clipped.left<=visual.left+0.5f&&clipped.top<=visual.top+0.5f&&clipped.right>=visual.right-0.5f&&clipped.bottom>=visual.bottom-0.5f
                            val touch48=touch.width()+0.5f>=minimum&&touch.height()+0.5f>=minimum
                            var native=nativeNamed(automation.rootInActiveWindow,label)
                            while(native!=null&&!native.isClickable)native=native.parent
                            val nativeBounds=android.graphics.Rect();native?.getBoundsInScreen(nativeBounds)
                            val nativeComplete=native?.isVisibleToUser==true&&!nativeBounds.isEmpty&&onScreen(android.graphics.RectF(nativeBounds))&&
                                nativeBounds.left<=visual.left+0.5f&&nativeBounds.top<=visual.top+0.5f&&nativeBounds.right>=visual.right-0.5f&&nativeBounds.bottom>=visual.bottom-0.5f
                            val imeVisible=automation.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                            val fits=complete&&nativeComplete&&touch48&&onScreen(touch)&&!imeVisible
                            actions.put(JSONObject().put("label",label).put("visualBounds",visual.toString()).put("visibleBounds",clipped.toString()).put("touchBounds",touch.toString()).put("nativeBounds",nativeBounds.toShortString())
                                .put("visualWidthPixels",visual.width()).put("visualHeightPixels",visual.height()).put("touchWidthPixels",touch.width()).put("touchHeightPixels",touch.height())
                                .put("density",density).put("minimumTouchPixels",minimum).put("screenWidthPixels",actionFrame.width).put("screenHeightPixels",actionFrame.height)
                                .put("screenWidthDp",context.resources.configuration.screenWidthDp).put("screenHeightDp",context.resources.configuration.screenHeightDp)
                                .put("imeVisible",imeVisible).put("fullyVisible",complete).put("nativeFullyVisible",nativeComplete).put("touch48dp",touch48).put("fits",fits))
                            if(!fits)failures+="$language/$theme/$kind action=$label full=$complete native=$nativeComplete touch48=$touch48 ime=$imeVisible"
                        }
                        File(folder,"$suffix-$language-$theme-$kind-actions-ime-closed.png").outputStream().use { check(actionFrame.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) }
                    }finally { actionFrame.recycle() }
                    ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
                    ui.waitUntil(10000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()&&nativeNamed(automation.rootInActiveWindow,english)==null}
                    ui.stableNativeScreenshot(automation).recycle()
                }
                ui.onNodeWithTag("nav-home").performClick()
                ui.stableNativeScreenshot(automation).recycle()
            }
        }finally { automation.serviceInfo=automation.serviceInfo.apply { flags=priorFlags };File(folder,"$suffix-result.json").writeText(rows.toString(2)) }
        assertTrue("Category validation is hidden, untranslated or writes data: ${failures.joinToString()}",failures.isEmpty())
    }

    @Test fun categoryColourTokensRemainLeftToRightInFourModes() {
        val folder=File(context.filesDir,"qa-cat01b").apply { mkdirs() };val suffix=UUID.randomUUID().toString().take(8)
        val rows=JSONArray();val failures=mutableListOf<String>()
        val controlName="Colour direction control"
        check(runBlocking { repo.metadata(listOf("category")).categoryRows() }.flatMap { listOf(it.english,it.arabic) }.none { com.saldovault.core.CategoryResolver.normalize(it)==com.saldovault.core.CategoryResolver.normalize(controlName) })
        fun inspect(node:SemanticsNodeInteraction,token:String,mode:String,part:String) {
            node.assertIsDisplayed()
            val layouts=mutableListOf<TextLayoutResult>();node.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
            val text=layouts.single();val value=text.layoutInput.text.text;val start=value.indexOf(token);check(start>=0)
            val boxes=(token.indices).map { text.getBoundingBox(start+it) }
            val ordered=boxes.zipWithNext().all { (a,b)->a.center.x<b.center.x }&&text.getBidiRunDirection(start)==androidx.compose.ui.text.style.ResolvedTextDirection.Ltr
            rows.put(JSONObject().put("mode",mode).put("part",part).put("token",token).put("text",value).put("fontScale",context.resources.configuration.fontScale).put("leftToRight",ordered).put("centres",JSONArray(boxes.map { it.center.x })))
            if(!ordered)failures+="$mode/$part/$token"
        }
        fun capture(name:String) {
            val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
            try { File(folder,"$suffix-$name.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
        }
        try {
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                val language=if(ar)"ar"else"en";val mode="$language-$theme"
                runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
                ui.waitUntil(30000){var ready=false;scenario.onActivity { val s=ViewModelProvider(it)[VaultModel::class.java].state.value;ready=s?.setting("language","en")==language&&s.setting("theme","dark")==theme };ready}
                ui.onNodeWithTag("nav-more").performClick();ui.onNodeWithText(if(ar)"الفئات والأيقونات"else"Categories & icons").performScrollTo().performClick()
                val before=runBlocking { repo.fingerprint() }
                ui.onNodeWithText(if(ar)"فئة جديدة"else"New category").performClick()
                val prefix=if(ar)"لون التمييز"else"Accent"
                val field=ui.onNode(hasText(prefix,substring=true) and hasSetTextAction()).performScrollTo()
                inspect(ui.onNode(hasText(prefix,substring=true) and !hasSetTextAction(),useUnmergedTree=true),"#RRGGBB",mode,"label")
                inspect(field,"#D9B76A",mode,"initial-value");capture("$mode-initial")
                field.performTextReplacement("#12AB34");field.assertTextContains("#12AB34")
                inspect(field,"#12AB34",mode,"edited-value");capture("$mode-edited")
                ui.onNodeWithText(if(ar)"الاسم بالإنجليزية"else"English name").performScrollTo().performTextInput(controlName)
                field.performScrollTo().performTextReplacement("invalid")
                ui.onNodeWithText(if(ar)"حفظ"else"Save",substring=false).performClick()
                ui.waitUntil(10000){var finished=false;scenario.onActivity { val m=ViewModelProvider(it)[VaultModel::class.java];finished=!m.busy.value };finished&&ui.onAllNodes(hasText(if(ar)"اكتب لوناً بصيغة"else"Enter a colour as",substring=true) and hasAnyAncestor(isDialog()),useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
                val error=ui.onNode(hasText(if(ar)"اكتب لوناً بصيغة"else"Enter a colour as",substring=true) and hasAnyAncestor(isDialog()),useUnmergedTree=true)
                inspect(error,"#RRGGBB",mode,"error-format");inspect(error,"#D9B76A",mode,"error-example");capture("$mode-error")
                assertEquals("Colour rendering must not write data",before,runBlocking { repo.fingerprint() })
                ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();ui.onNodeWithTag("nav-home").performClick()
            }
        }finally { File(folder,"$suffix-result.json").writeText(rows.toString(2)) }
        assertTrue("Colour tokens reverse in the native editor: ${failures.joinToString()}",failures.isEmpty())
    }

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

    @Test fun dismissedAccountSaveStillShowsItsDelayedFailure()=delayedAccountFailure(false)
    @Test fun cancelledAccountSaveReportsBeforeCompositionDisposal()=delayedAccountFailure(true)
    private fun delayedAccountFailure(beforeApply:Boolean) {
        ui.onNodeWithTag("nav-accounts").performClick()
        ui.onNodeWithText("Add account").performScrollTo().performClick()
        val locked=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>()
        val blocker=(context.applicationContext as VaultApp).scope.launch(Dispatchers.IO) {
            repo.db.withTransaction { locked.complete(Unit);release.await() }
        }
        try {
            runBlocking { withTimeout(10000){locked.await()} }
            ui.onNodeWithText("Save").performClick()
            ui.waitUntil(10000){var saving=false;scenario.onActivity { saving=ViewModelProvider(it)[VaultModel::class.java].busy.value };saving}
            try {
                if(beforeApply)ui.mainClock.autoAdvance=false
                ui.onNodeWithText("Cancel").performClick()
                if(!beforeApply)ui.onNodeWithText("New account").assertDoesNotExist()
                release.complete(Unit)
                if(beforeApply)ui.waitUntil(10000) {
                    var reported=false
                    scenario.onActivity { val m=ViewModelProvider(it)[VaultModel::class.java];reported=m.message.value!=null&&!m.busy.value }
                    reported
                }
            }finally { ui.mainClock.autoAdvance=true }
            ui.onNodeWithText("New account").assertDoesNotExist()
            ui.waitUntil(10000){ui.onAllNodesWithText("Use an account name from 1 to 80 characters.").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText("Use an account name from 1 to 80 characters.").assertIsDisplayed()
            ui.onNodeWithText("Dismiss").performClick()
        }finally { release.complete(Unit);runBlocking { withTimeout(10000){blocker.join()} } }
    }

    @Test fun quickEntryDismissalReturnsHomeAfterRecreation() {
        val folder=File(context.filesDir,"qa-ux01d").apply { mkdirs() };val suffix=UUID.randomUUID().toString().take(8)
        val rows=JSONArray();val failures=mutableListOf<String>()
        try {
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                val language=if(ar)"ar"else"en"
                runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
                ui.waitUntil(30000){var ready=false;scenario.onActivity { val state=ViewModelProvider(it)[VaultModel::class.java].state.value;ready=state?.setting("language","en")==language&&state.setting("theme","dark")==theme };ready}
                for(cancel in listOf(true,false)) {
                    ui.onNodeWithText(if(ar)"إدخال سريع"else"Quick entry").performScrollTo().performClick()
                    val title=if(ar)"احكِ يومك"else"Tell your day"
                    ui.onNodeWithText(title).assertIsDisplayed()
                    scenario.recreate()
                    ui.waitUntil(30000){ui.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()}
                    if(cancel)ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
                    else instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                    ui.waitUntil(10000){ui.onAllNodesWithText(title).fetchSemanticsNodes().isEmpty()};ui.waitForIdle()
                    val home=ui.onAllNodesWithContentDescription(if(ar)"إضافة معاملة"else"Add entry").fetchSemanticsNodes().isNotEmpty()
                    val action=if(cancel)"cancel"else"back"
                    rows.put(JSONObject().put("language",language).put("theme",theme).put("action",action).put("recreated",true).put("returnedHome",home))
                    if(!home)failures+="$language/$theme/$action"
                    val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
                    try { File(folder,"$suffix-$language-$theme-$action.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
                    if(!home)ui.onNodeWithContentDescription(if(ar)"رجوع"else"Back").performClick()
                    ui.onNodeWithContentDescription(if(ar)"إضافة معاملة"else"Add entry").assertIsDisplayed()
                }
            }
        }finally { File(folder,"$suffix-result.json").writeText(rows.toString(2)) }
        assertTrue("Quick entry dismissal navigated away from ledger: ${failures.joinToString()}",failures.isEmpty())
    }
    @Test fun savedQuickEntryStillOpensReviewAndRetainsEvidence() {
        // Keep fixture identity out of the amount parser's numeric tokens.
        val suffix=UUID.randomUUID().toString().take(8).map { if(it in '0'..'9')('g'.code+(it-'0')).toChar()else it }.joinToString("")
        val rows=JSONArray()
        try {
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                val language=if(ar)"ar"else"en"
                runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
                ui.waitUntil(30000){var ready=false;scenario.onActivity { val state=ViewModelProvider(it)[VaultModel::class.java].state.value;ready=state?.setting("language","en")==language&&state.setting("theme","dark")==theme };ready}
                val text="Paid EGP 25 for lunch at QuickCaptureQA $suffix $language $theme"
                val beforeEntries=runBlocking { repo.snapshot().entries };var owned=emptyList<DocumentRow>()
                try {
                    ui.onNodeWithText(if(ar)"إدخال سريع"else"Quick entry").performScrollTo().performClick()
                    ui.onNodeWithText(if(ar)"عربي + English"else"Arabic + English").performTextInput(text)
                    ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick()
                    ui.waitUntil(30000){runBlocking { repo.metadata(listOf("source")).docs("source").any { JSONObject(it.payload).optString("text")==text } }}
                    val snapshot=runBlocking { repo.snapshot() }
                    val source=snapshot.docs("source").single { JSONObject(it.payload).optString("text")==text }
                    check(JSONObject(source.payload).getString("sourceId").startsWith("manual-text:"))
                    val drafts=snapshot.docs("candidate").filter { JSONObject(it.payload).getString("evidence")==source.id }
                    owned=listOf(source)+drafts;assertEquals(beforeEntries,snapshot.entries);assertEquals(1,drafts.size)
                    val draft=JSONObject(drafts.single().payload);assertEquals(2500,draft.getLong("minor"));assertEquals("EGP",draft.getString("currency"))
                    ui.waitUntil(10000){ui.onAllNodesWithText(if(ar)"مراجعة المعاملات"else"Review inbox").fetchSemanticsNodes().isNotEmpty()}
                    ui.onNodeWithText(if(ar)"مراجعة المعاملات"else"Review inbox").assertIsDisplayed()
                    ui.onNodeWithContentDescription(if(ar)"إضافة معاملة"else"Add entry").assertDoesNotExist()
                    rows.put(JSONObject().put("language",language).put("theme",theme).put("review",true).put("entriesUnchanged",true).put("draftMinor",2500).put("originalTextRetained",true))
                    ui.onNodeWithContentDescription(if(ar)"رجوع"else"Back").performClick()
                }finally { runBlocking { withContext(NonCancellable) { repo.db.withTransaction {
                    check(owned.all { repo.dao.document(it.id)==it }) { "Owned capture fixture changed before cleanup" }
                    owned.forEach { repo.dao.deleteDocument(it.id) }
                } } } }
            }
        }finally { File(context.filesDir,"qa-ux01d").apply { mkdirs() }.resolve("$suffix-save-result.json").writeText(rows.toString(2)) }
    }

    @Test fun navigationLabelsRemainReadableInFourModes() {
        val folder=File(context.filesDir,"qa-ux01c").apply { mkdirs() };val suffix=UUID.randomUUID().toString().take(8)
        val rows=JSONArray();val failures=mutableListOf<String>();val keys=listOf("home","stats","accounts","more")
        try {
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                val language=if(ar)"ar"else"en"
                runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
                ui.waitUntil(30000){var ready=false;scenario.onActivity { val state=ViewModelProvider(it)[VaultModel::class.java].state.value;ready=state?.setting("language","en")==language&&state.setting("theme","dark")==theme };ready}
                val names=if(ar)listOf("السجل","الإحصائيات","الحسابات","المزيد")else listOf("Records","Statistics","Accounts","More")
                for(selected in keys) {
                    ui.onNodeWithTag("nav-$selected").performClick();ui.waitForIdle()
                    for((index,key) in keys.withIndex()) {
                        val item=ui.onNodeWithTag("nav-$key");val node=item.fetchSemanticsNode();val touch=node.touchBoundsInRoot
                        val label=ui.onNodeWithTag("nav-label-$key",useUnmergedTree=true).assertIsDisplayed()
                        label.assertTextEquals(names[index])
                        val layouts=mutableListOf<TextLayoutResult>();label.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                        val r=layouts.single();val icon=ui.onNodeWithTag("nav-icon-$key",useUnmergedTree=true).fetchSemanticsNode().boundsInRoot;val box=label.fetchSemanticsNode().boundsInRoot
                        val counts=(0 until r.lineCount).map { line->r.layoutInput.text.text.substring(r.getLineStart(line),r.getLineEnd(line,visibleEnd=true)).count { it.isLetterOrDigit() } }
                        val fits=!r.didOverflowHeight&&(0 until r.lineCount).all { line->r.getLineBottom(line)<=r.size.height+0.5f&&r.getLineRight(line)<=r.size.width+0.5f&&r.getLineLeft(line)>=-0.5f&&!r.isLineEllipsized(line) }
                        val centered=(0 until r.lineCount).all { line->kotlin.math.abs(icon.center.x-(box.left+(r.getLineLeft(line)+r.getLineRight(line))/2f))<=1f }
                        val itemBounds=node.boundsInRoot;val contained=box.left>=itemBounds.left-0.5f&&box.right<=itemBounds.right+0.5f&&box.top>=itemBounds.top-0.5f&&box.bottom<=itemBounds.bottom+0.5f
                        val touch48=touch.width+0.5f>=48*context.resources.displayMetrics.density&&touch.height+0.5f>=48*context.resources.displayMetrics.density
                        val selectedCorrect=node.config[SemanticsProperties.Selected]==(key==selected)
                        val readable=fits&&counts.all { it>=2 }&&centered&&contained&&touch48&&selectedCorrect
                        rows.put(JSONObject().put("language",language).put("theme",theme).put("fontScale",context.resources.configuration.fontScale).put("selected",selected).put("key",key).put("label",r.layoutInput.text.text).put("lines",r.lineCount).put("lineLetters",JSONArray(counts)).put("width",r.size.width).put("intrinsicWidth",r.multiParagraph.intrinsics.maxIntrinsicWidth).put("fits",fits).put("centered",centered).put("contained",contained).put("touch48dp",touch48).put("selectedCorrect",selectedCorrect).put("readable",readable))
                        if(!readable)failures+="$language/$theme/$selected/$key letters=$counts width=${r.size.width} intrinsic=${r.multiParagraph.intrinsics.maxIntrinsicWidth} fits=$fits centered=$centered contained=$contained touch48=$touch48 selected=$selectedCorrect"
                    }
                    val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
                    try { File(folder,"$suffix-$language-$theme-$selected.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
                }
            }
        }finally { File(folder,"$suffix-result.json").writeText(rows.toString(2)) }
        assertTrue("Navigation labels lose readability or access: ${failures.joinToString()}",failures.isEmpty())
    }
}
