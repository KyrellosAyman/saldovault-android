package com.saldovault.app

import android.graphics.Bitmap
import android.os.Build
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Actual editors on the existing synthetic wallet; no valid Save is attempted. */
class EntryEditorSurveyPhase {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<ComponentActivity>
    private lateinit var model:VaultModel
    private lateinit var original:String
    private lateinit var folder:File
    private lateinit var transportLabels:List<String>
    private var arabic by mutableStateOf(false)
    private var dark by mutableStateOf(true)
    private var diary by mutableStateOf(false)
    private var transfer by mutableStateOf(false)
    @Before fun setup():Unit=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
        require(Regex("[a-z0-9-]{1,24}").matches(label))
        folder=File(context.filesDir,"qa-ux01-editors/$label/${context.resources.configuration.fontScale}")
        check(!folder.exists());check(folder.mkdirs())
        original=repo.fingerprint();val state=repo.snapshot()
        check(state.userAccounts().map { it.id }.toSet()==setOf("survey-egp","survey-eur")&&state.entries.size==3)
        val transport=state.categoryRows().single { it.id=="transport" }
        transportLabels=listOf(categoryName(transport,false),categoryName(transport,true))
        instrumentation.uiAutomation.serviceInfo=instrumentation.uiAutomation.serviceInfo.apply { flags=flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        scenario=ActivityScenario.launch(ComponentActivity::class.java)
        scenario.onActivity { activity->
            activity.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            model=ViewModelProvider(activity)[VaultModel::class.java]
            activity.setContent {
                LaunchedEffect(dark) { activity.enableEdgeToEdge(statusBarStyle=if(dark)SystemBarStyle.dark(0xFF0B0C0F.toInt())else SystemBarStyle.light(0xFFF4F6FA.toInt(),0xFF0B0C0F.toInt()),navigationBarStyle=if(dark)SystemBarStyle.dark(0xFF0B0C0F.toInt())else SystemBarStyle.light(0xFFF4F6FA.toInt(),0xFF0B0C0F.toInt())) }
                CompositionLocalProvider(LocalArabic provides arabic,LocalLayoutDirection provides if(arabic)LayoutDirection.Rtl else LayoutDirection.Ltr,LocalBusy provides model.busy.collectAsState().value) {
                    MaterialTheme(colorScheme=vaultColorScheme(dark),typography=compactTypography(arabic)) {
                        Box(Modifier.fillMaxSize().imePadding()) {
                        key(arabic,dark) {
                            var open by remember { mutableStateOf(true) }
                            if(open) {
                                if(transfer)TransferEditor(state,model,close={open=false})
                                else if(diary)CaptureEditor(model,onSaved={error("Diary survey must not save")},close={open=false})
                                else EntryEditor(state,model,close={open=false})
                            }else Text("Draft closed")
                        }
                        }
                    }
                }
            }
        }
    }
    @After fun close():Unit=runBlocking {
        if(::scenario.isInitialized)scenario.close()
        if(::original.isInitialized)assertEquals("Editor survey changed the wallet",original,repo.fingerprint())
    }
    private fun capture(name:String) {
        ui.waitForIdle();val bitmap=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        val prefix="${if(arabic)"ar"else"en"}-${if(dark)"dark"else"light"}"
        try { File(folder,"$prefix-$name.png").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) } }finally { bitmap.recycle() }
    }
    private fun findNative(node:AccessibilityNodeInfo?,label:String):AccessibilityNodeInfo? {
        if(node==null)return null
        if(node.text?.toString()==label)return node
        for(i in 0 until node.childCount)findNative(node.getChild(i),label)?.let { return it }
        return null
    }
    private fun captureKeyboard(name:String) {
        instrumentation.uiAutomation.waitForIdle(500,5000)
        val automation=instrumentation.uiAutomation
        val width=context.resources.displayMetrics.widthPixels;val height=context.resources.displayMetrics.heightPixels
        var keyboard=android.graphics.Rect()
        var actionBounds=emptyList<Pair<AccessibilityNodeInfo,android.graphics.Rect>>()
        var previous:List<android.graphics.Rect>?=null
        var first:List<android.graphics.Rect>?=null
        try {
            ui.waitUntil(10000) {
                val windows=automation.windows
                val ime=windows.singleOrNull { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                if(ime==null){previous=null;return@waitUntil false}
                keyboard=android.graphics.Rect().also(ime::getBoundsInScreen)
                actionBounds=listOf(if(arabic)"حفظ"else"Save",if(arabic)"إلغاء"else"Cancel").mapNotNull { label->
                    val nodes=windows.filter { it.type==AccessibilityWindowInfo.TYPE_APPLICATION&&it.root?.packageName?.toString()==context.packageName }.mapNotNull { findNative(it.root,label) }
                    var action=nodes.singleOrNull()?:return@mapNotNull null
                    while(!action.isClickable)action=action.parent?:return@mapNotNull null
                    action to android.graphics.Rect().also(action::getBoundsInScreen)
                }
                val geometry=listOf(keyboard)+actionBounds.map { it.second }
                if(first==null)first=geometry
                val fits=actionBounds.size==2&&!keyboard.isEmpty&&keyboard.top>=0&&keyboard.bottom<=height&&actionBounds.all { (_,bounds)->!bounds.isEmpty&&bounds.left>=0&&bounds.right<=width&&bounds.top>=0&&bounds.bottom<=keyboard.top }
                val settled=fits&&geometry==previous
                previous=geometry
                settled
            }
        }catch(failure:ComposeTimeoutException) {
            runCatching { capture("$name-unqualified") }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }finally {
            File(context.filesDir,"qa-ux01-editor-actions-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$arabic/$dark/$name: screen=$width/$height,first=$first,final=$previous\n")
        }
        for((action,bounds) in actionBounds) {
            File(context.filesDir,"qa-ux01-editor-actions-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$arabic/$dark/$name: label=${action.text},bounds=$bounds,keyboard=$keyboard\n")
            assertTrue("Editor action must remain fully above the keyboard",bounds.bottom<=keyboard.top)
        }
        capture(name)
        for((action,bounds) in actionBounds) {
            assertTrue(action.refresh())
            assertEquals("Action moved during its screenshot",bounds,android.graphics.Rect().also(action::getBoundsInScreen))
        }
    }
    @Test fun transferFieldsRemainReadableAndDraftCanBeCancelled() {
        ui.runOnUiThread { transfer=true };ui.waitForIdle()
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            ui.runOnUiThread { arabic=ar;dark=theme };ui.waitForIdle()
            ui.onNodeWithText(if(ar)"تحويل / سداد بطاقة"else"Transfer / card repayment").assertIsDisplayed();capture("empty")
            val fields=if(ar)listOf("إجمالي الخصم" to "12.34","المبلغ المستلم" to "0.25","الرسوم" to "2.50")else listOf("Total debited" to "12.34","Received" to "0.25","Fee" to "2.50")
            for((index,pair) in fields.withIndex()) {
                val (prefix,value)=pair
                val field=ui.onNode(hasText(prefix,substring=true) and hasSetTextAction())
                field.performScrollTo().performTouchInput { click() }.performTextReplacement(value)
                try {
                    ui.waitUntil(10000){instrumentation.uiAutomation.windows.any { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
                }catch(failure:ComposeTimeoutException) {
                    runCatching {
                        File(context.filesDir,"qa-ux01-transfer-focus-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme/$index: focusedFields=${ui.onAllNodes(isFocused() and hasSetTextAction()).fetchSemanticsNodes().map { it.boundsInRoot }},windows=${instrumentation.uiAutomation.windows.map { it.type }}\n")
                        capture("field-$index-ime-failed")
                    }.exceptionOrNull()?.let(failure::addSuppressed)
                    throw failure
                }
                instrumentation.uiAutomation.waitForIdle(500,5000)
                captureKeyboard("field-$index-keyboard")
                val labelText=prefix+" · "+if(index==1)"EUR"else"EGP"
                val label=ui.onNode(hasText(labelText) and !hasSetTextAction(),useUnmergedTree=true).fetchSemanticsNode()
                val layouts=mutableListOf<TextLayoutResult>()
                check(label.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
                val text=layouts.single()
                File(context.filesDir,"qa-ux01-transfer-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme/$index: lines=${text.lineCount},size=${text.size},bounds=${label.boundsInRoot}\n")
                assertEquals("Transfer amount labels must fit on one line",1,text.lineCount)
                assertTrue("Transfer label must remain complete",text.getLineEnd(0,visibleEnd=true)==labelText.length&&!text.isLineEllipsized(0))
                assertTrue("Transfer label must remain visible",label.boundsInRoot.width+0.5f>=text.size.width&&label.boundsInRoot.height+0.5f>=text.size.height)
                field.performImeAction()
                ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
                instrumentation.uiAutomation.waitForIdle(500,5000)
            }
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();ui.onNodeWithText("Draft closed").assertIsDisplayed()
        }
    }
    @Test fun diaryDraftCanBeReadEditedAndCancelledInFourModes() {
        ui.runOnUiThread { diary=true };ui.waitForIdle()
        val draft="دفعت 35 جنيه for lunch\nand 12 EUR للمواصلات"
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            ui.runOnUiThread { arabic=ar;dark=theme };ui.waitForIdle()
            ui.onNodeWithText(if(ar)"احكِ يومك"else"Tell your day").assertIsDisplayed();capture("empty")
            val field=ui.onNodeWithText(if(ar)"عربي + English"else"Arabic + English")
            field.performScrollTo().performTouchInput { click() }.performTextReplacement(draft)
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.any { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            instrumentation.uiAutomation.waitForIdle(500,5000)
            ui.onNodeWithText(draft).assertIsDisplayed();ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").assertIsDisplayed()
            val caption=ui.onNode(hasText(if(ar)"راجع التفاصيل"else"before posting.",substring=true) and !hasSetTextAction()).fetchSemanticsNode()
            val layouts=mutableListOf<TextLayoutResult>()
            check(caption.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
            val text=layouts.single()
            File(context.filesDir,"qa-ux01-diary-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme: field=${field.fetchSemanticsNode().boundsInRoot},captionLines=${text.lineCount},captionSize=${text.size},captionBounds=${caption.boundsInRoot}\n")
            assertTrue("Diary guidance must remain fully visible above the keyboard",caption.boundsInRoot.height+0.5f>=text.size.height)
            captureKeyboard("draft-keyboard")
            android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("input keyevent 4")).use { it.readBytes() }
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            ui.onNodeWithText(draft).assertIsDisplayed();capture("draft")
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();ui.onNodeWithText("Draft closed").assertIsDisplayed()
        }
    }
    @Test fun invalidAmountIsLocalizedAndDraftCanBeEditedAndCancelled() {
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            ui.runOnUiThread { arabic=ar;dark=theme };ui.waitForIdle()
            val save=if(ar)"حفظ"else"Save"
            val amount=(if(ar)"المبلغ"else"Amount")+" · EGP"
            val error=if(ar)"استخدم مبلغاً دقيقاً بمنزلتين عشريتين على الأكثر."else"Use an exact amount with at most two decimal places"
            ui.onNodeWithText(if(ar)"إضافة معاملة"else"Add transaction").assertIsDisplayed();capture("empty")
            ui.onNodeWithText(save).performClick()
            ui.waitUntil(10000){!model.busy.value&&ui.onAllNodesWithText(error).fetchSemanticsNodes().isNotEmpty()};capture("amount-error")
            assertNull("Inline validation must not also enqueue a snackbar",model.message.value)
            ui.onNodeWithText(error).assertIsDisplayed();ui.onNodeWithText(save).assertIsEnabled()
            ui.onNodeWithText(amount).performScrollTo().performTouchInput { click() }.performTextReplacement("12.34")
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.any { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            ui.onNodeWithText(error).assertDoesNotExist();ui.onNodeWithText("12.34").assertIsDisplayed();captureKeyboard("draft-keyboard")
            val label=ui.onNode(hasText(amount) and !hasSetTextAction(),useUnmergedTree=true).fetchSemanticsNode()
            val layouts=mutableListOf<TextLayoutResult>()
            check(label.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
            val text=layouts.single()
            File(context.filesDir,"qa-ux01-amount-label-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme: lines=${text.lineCount},overflow=${text.hasVisualOverflow},size=${text.size},paragraph=${text.multiParagraph.width}/${text.multiParagraph.height},line=${text.getLineLeft(0)}/${text.getLineTop(0)}/${text.getLineRight(0)}/${text.getLineBottom(0)},end=${text.getLineEnd(0,visibleEnd=true)},length=${amount.length},ellipsized=${text.isLineEllipsized(0)},bounds=${label.boundsInRoot}\n")
            assertEquals("Floating amount label must fit on one line",1,text.lineCount)
            assertTrue("Floating amount label must remain complete",text.getLineEnd(0,visibleEnd=true)==amount.length&&!text.isLineEllipsized(0))
            assertTrue("Floating amount label glyphs must fit",text.getLineRight(0)-text.getLineLeft(0)<=text.size.width+0.5f&&text.getLineTop(0)>=-0.5f&&text.getLineBottom(0)<=text.size.height+0.5f)
            assertTrue("Floating amount label must stay visible",label.boundsInRoot.width+0.5f>=text.size.width&&label.boundsInRoot.height+0.5f>=text.size.height)
            ui.onNodeWithText(amount).performImeAction()
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
            ui.onNodeWithText("Draft closed").assertIsDisplayed()
        }
    }
    @Test fun categoryChoiceFitsAndStillSelects() {
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            ui.runOnUiThread { arabic=ar;dark=theme };ui.waitForIdle()
            val category=if(ar)"الفئة"else"Category"
            val node=ui.onNodeWithText(category,useUnmergedTree=true).performScrollTo().fetchSemanticsNode()
            capture("category-choice")
            val layouts=mutableListOf<TextLayoutResult>()
            check(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
            val text=layouts.single()
            File(context.filesDir,"qa-ux01-choice-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme: size=${text.size},paragraph=${text.multiParagraph.width}/${text.multiParagraph.height},lines=${text.lineCount},widthOverflow=${text.didOverflowWidth},heightOverflow=${text.didOverflowHeight},line=${text.getLineLeft(0)}/${text.getLineTop(0)}/${text.getLineRight(0)}/${text.getLineBottom(0)}\n")
            assertEquals("Short category label must remain a whole word",1,text.lineCount)
            assertFalse(text.didOverflowWidth||text.didOverflowHeight)
            ui.onNode(hasText(category) and hasClickAction()).assertHeightIsAtLeast(48.dp).performClick()
            val transport=transportLabels[if(ar)1 else 0]
            ui.onNodeWithText(transport,useUnmergedTree=true).performClick()
            ui.onNodeWithText(transport).assertIsDisplayed();capture("category-selected")
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
            ui.onNodeWithText("Draft closed").assertIsDisplayed()
        }
    }
}
