package com.saldovault.app

import android.os.Build
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.MultiParagraph
import androidx.compose.ui.text.MultiParagraphIntrinsics
import androidx.compose.ui.text.resolveDefaults
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.withTransaction
import com.saldovault.app.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeout
import org.junit.*
import org.junit.Assert.*

/** Explicit synthetic-device audit; appearance changes must preserve the complete wallet. */
class AccessibilityDesignTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get() = (context.applicationContext as VaultApp).repository
    private lateinit var scenario: ActivityScenario<MainActivity>
    private lateinit var before: String
    private var settings = emptyList<DocumentRow>()
    private val captureRun=(InstrumentationRegistry.getArguments().getString("evaluationLabel")?:
        "a11y-"+java.util.UUID.randomUUID().toString().take(8)).also { check(it.matches(Regex("[a-z0-9-]{1,24}"))) }

    @Before fun prepare() = runBlocking {
        check(Build.HARDWARE in listOf("ranchu", "goldfish"))
        check(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0)
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.serviceInfo=automation.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        withTimeout(20000) { (context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() } }
        repo.seed()
        settings = repo.dao.documents().filter { it.id in setOf("setting:language", "setting:theme", "setting:privacyScreen", "setting:appLock") }
        before = repo.fingerprint()
        repo.setting("language", "en"); repo.setting("theme", "dark")
        repo.setting("privacyScreen", "false"); repo.setting("appLock", "false")
        scenario = ActivityScenario.launch(MainActivity::class.java)
        ui.waitUntil(120000) { ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty() }
    }

    private suspend fun restoreAppearance() {
        repo.db.withTransaction {
            for(key in listOf("language","theme","privacyScreen","appLock"))repo.dao.deleteDocument("setting:$key")
            settings.forEach { repo.dao.document(it) }
        }
        assertEquals("Accessibility audit changed wallet data",before,repo.fingerprint())
    }

    @After fun close() = runBlocking {
        try { if(::before.isInitialized)restoreAppearance() }
        finally { if(::scenario.isInitialized)scenario.close() }
    }

    @Test fun appearanceCleanupCommitsEvenWhenTheWalletGuardDetectsDrift() = runBlocking {
        val id="a11y-guard:"+java.util.UUID.randomUUID()
        check(repo.dao.document(id)==null)
        try {
            repo.setting("language","ar");repo.setting("theme","light")
            repo.dao.document(DocumentRow(id,"a11yGuard","{}"))
            val failure=runCatching { restoreAppearance() }.exceptionOrNull()
            assertTrue("Guard did not detect the independent mutation",failure is AssertionError)
            assertEquals("Guard failure rolled back appearance cleanup",settings.sortedBy { it.id },
                repo.dao.documents().filter { it.id in setOf("setting:language","setting:theme","setting:privacyScreen","setting:appLock") }.sortedBy { it.id })
        }finally { repo.dao.deleteDocument(id) }
    }

    private fun mode(ar:Boolean,theme:String) {
        runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme) }
        ui.waitUntil(30000) {
            var ready=false
            scenario.onActivity {
                val state=androidx.lifecycle.ViewModelProvider(it)[VaultModel::class.java].state.value
                ready=state?.setting("language","en")==if(ar)"ar"else"en"
                ready=ready&&state?.setting("theme","dark")==theme
            }
            ready
        }
    }

    private fun capture(name:String) {
        val image=ui.stableNativeScreenshot(InstrumentationRegistry.getInstrumentation().uiAutomation)
        val folder=java.io.File(context.filesDir,"qa-accessibility/$captureRun").apply { mkdirs() }
        val target=java.io.File(folder,"$name-${context.resources.configuration.fontScale}.png")
        try { check(!target.exists()) { "Use a fresh evaluationLabel for native originals" };target.outputStream().use {
            check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it))
        } }finally { image.recycle() }
    }

    @Test fun keyboardOpensAndCancelsNestedAccountChoicesInFourModes() {
        check(runBlocking { repo.snapshot().setting("currency","EGP") }=="EGP")
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        fun activate(label:String) {
            val target=hasText(label) and isFocused()
            var moves=0
            while(ui.onAllNodes(target).fetchSemanticsNodes().isEmpty()&&moves++<100) {
                instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_TAB)
                ui.waitForIdle()
            }
            ui.onNode(target).assertIsDisplayed()
            instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_ENTER)
            ui.waitForIdle()
        }
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(ar,theme)
            activate(if(ar)"الحسابات"else"Accounts")
            val add=if(ar)"إضافة حساب"else"Add account"
            activate(add)
            ui.onNode(hasText(if(ar)"حساب جديد"else"New account") and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertIsDisplayed()
            val currency=if(ar)"العملة"else"Currency"
            activate(currency)
            val radio=SemanticsMatcher.expectValue(SemanticsProperties.Role,androidx.compose.ui.semantics.Role.RadioButton)
            ui.onNode(hasText("EGP") and radio).assertIsSelected()
            activate("EUR")
            ui.onNode(hasText(currency) and hasText("EUR") and isFocused()).assertIsDisplayed()
            capture("keyboard-choice-$ar-$theme")
            activate(if(ar)"إلغاء"else"Cancel")
            ui.waitUntil(10000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()}
            ui.onNode(hasText(add) and isFocused()).assertIsDisplayed()
            capture("keyboard-return-$ar-$theme")
        }
    }

    @Test fun reportAndIconSelectionsExposeStateInFourModes() {
        val food=runBlocking { repo.snapshot().categoryRows().first { it.id=="food" } }
        val radio=SemanticsMatcher.expectValue(SemanticsProperties.Role,androidx.compose.ui.semantics.Role.RadioButton)
        val heading=SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        val wallet=categoryIcons.first { it.key=="lucide:wallet" }
        val target=categoryIcons.first { it.key=="lucide:shopping-cart" }
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(ar,theme)
            ui.onNodeWithTag("nav-stats").performClick()
            val filter=hasText(if(ar)food.arabic else food.english) and isToggleable()
            try { ui.waitUntil(30000){ui.onAllNodes(filter).fetchSemanticsNodes().size==1} }
            catch(failure:Throwable) {
                val folder=java.io.File(context.filesDir,"qa-accessibility/$captureRun").apply { mkdirs() }
                java.io.File(folder,"report-timeout-$ar-$theme.txt").writeText(ui.onAllNodes(isRoot(),useUnmergedTree=true).printToString(maxDepth=40))
                capture("report-timeout-$ar-$theme")
                throw failure
            }
            ui.onNode(filter).performScrollTo().assertIsOff().performClick()
            ui.onNode(filter).assertIsOn()
            capture("selected-report-$ar-$theme")
            ui.onNode(filter).performClick().assertIsOff()
            ui.onNodeWithTag("nav-more").performClick()
            ui.onNode(hasText(if(ar)"الفئات والأيقونات"else"Categories & icons") and hasClickAction()).performScrollTo().performClick()
            ui.onNodeWithText(if(ar)"فئة جديدة"else"New category").performScrollTo().performClick()
            ui.onNodeWithText(if(ar)"اختر أيقونة"else"Choose an icon").performScrollTo().performClick()
            ui.onNode(hasText(if(ar)"أيقونات الفئات"else"Category icons") and heading).assertIsDisplayed()
            val search=if(ar)"ابحث بالعربية أو الإنجليزية"else"Search in Arabic or English"
            ui.onNodeWithText(search).performTextReplacement(wallet.english)
            ui.onNode(hasText(if(ar)wallet.arabic else wallet.english) and radio).assertIsSelected()
            ui.onNodeWithText(search).performTextReplacement(target.english)
            ui.onNode(hasText(if(ar)target.arabic else target.english) and radio).assertIsNotSelected().performClick()
            ui.onNodeWithText(if(ar)"اختر أيقونة"else"Choose an icon").performScrollTo().performClick()
            ui.onNode(hasText(if(ar)target.arabic else target.english) and radio).assertIsSelected()
            capture("selected-icon-$ar-$theme")
            ui.onNodeWithText(if(ar)"إغلاق"else"Close").performClick()
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
        }
    }

    @Test fun invalidCategoryExposesTheActionableFieldReasonInFourModes() {
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(ar,theme)
            ui.onNodeWithTag("nav-more").performClick()
            ui.onNode(hasText(if(ar)"الفئات والأيقونات"else"Categories & icons") and hasClickAction()).performScrollTo().performClick()
            ui.onNodeWithText(if(ar)"فئة جديدة"else"New category").performScrollTo().performClick()
            val label=if(ar)"الاسم بالإنجليزية"else"English name"
            val field=hasText(label) and hasSetTextAction()
            assertEquals("Negative case entered an existing category","",ui.onNode(field).fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
            val arabic=hasText(if(ar)"الاسم بالعربية"else"Arabic name") and hasSetTextAction()
            assertEquals("Negative case entered an existing Arabic name","",ui.onNode(arabic).fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
            ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick()
            val reason=operationFailureMessage("Enter an English name of 1 to 60 characters.",ar)
            ui.waitUntil(30000){ui.onAllNodesWithText(reason).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText(reason).performScrollTo().assertIsDisplayed()
            ui.onNode(hasText(reason) and SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion,androidx.compose.ui.semantics.LiveRegionMode.Polite)).assertIsDisplayed()
            val root=InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow
            fun published(node:android.view.accessibility.AccessibilityNodeInfo?,error:Boolean):Boolean {
                if(node==null)return false
                if(if(error)node.isEditable&&node.error?.toString()==reason else node.text?.toString()==reason&&node.liveRegion==android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE)return true
                return (0 until node.childCount).any { published(node.getChild(it),error) }
            }
            assertTrue("Actionable native field error missing",published(root,true))
            assertTrue("Polite native error announcement region missing",published(root,false))
            capture("invalid-category-$ar-$theme")
            ui.onNode(field).assert(SemanticsMatcher.expectValue(SemanticsProperties.Error,reason))
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
        }
    }

    @Test fun budgetCurveHasEveryDailyValueInFourModes() {
        val state=runBlocking { repo.snapshot() }
        check(state.userAccounts().map { it.id }.toSet()==setOf("survey-egp","survey-eur"))
        val expense=state.entries.single { it.idempotencyKey=="survey-lunch-v1" }
        check(expense.postings.single { it.accountId=="survey-egp" }.signedMinor== -3500L)
        val today=java.time.LocalDate.now(state.homeZone())
        val posted=expense.occurredAt.atZone(state.homeZone()).toLocalDate()
        val id="a11y-budget:"+java.util.UUID.randomUUID()
        check(runBlocking { repo.dao.document(id) }==null)
        try {
            runBlocking { com.saldovault.app.integration.SavingsPlans(repo).budget(id,"Accessibility budget",
                com.saldovault.core.Money(100000,com.saldovault.core.Currency.EGP),"survey-egp","food") }
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                mode(ar,theme)
                ui.onNodeWithTag("nav-more").performClick()
                ui.onNode(hasText(if(ar)"الميزانيات"else"Budgets") and hasClickAction()).performScrollTo().performClick()
                ui.waitUntil(30000){ui.onAllNodesWithTag("budget-details:$id").fetchSemanticsNodes().isNotEmpty()}
                ui.onNodeWithTag("budget-details:$id").performScrollTo().performClick()
                val heading=hasText("Accessibility budget") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
                ui.onNode(heading).assertIsDisplayed()
                val values=if(ar)"قيم الإنفاق التراكمي اليومية"else"Daily cumulative spending values"
                ui.waitUntil(30000){ui.onAllNodesWithText(values).fetchSemanticsNodes().isNotEmpty()}
                ui.onNodeWithText(values).performScrollTo().performClick()
                var day=today.withDayOfMonth(1)
                while(day<=today) {
                    val expected=if(day<posted)0L else 3500L
                    ui.onNodeWithText(day.toString()+" · "+money(expected,com.saldovault.core.Currency.EGP)).performScrollTo().assertIsDisplayed()
                    day=day.plusDays(1)
                }
                capture("daily-budget-$ar-$theme")
                ui.onNode(hasText(if(ar)"التاريخ الشهري"else"Monthly history") and
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).performScrollTo().assertIsDisplayed()
                ui.onNodeWithText(if(ar)"تم"else"Done").performClick()
            }
        }finally { runBlocking { repo.dao.deleteDocument(id) } }
    }

    @Test fun pageAndSectionTitlesExposeHeadingSemantics() {
        for (ar in listOf(false, true)) for (theme in listOf("dark", "light")) {
            mode(ar,theme)
            ui.waitUntil(30000) { ui.onAllNodesWithText(if (ar) "المزيد" else "More").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("nav-more").performClick()
            val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
            ui.onNode(hasText(if (ar) "الإدخال" else "Capture") and heading).performScrollTo().assertIsDisplayed()
            for ((en, arabic) in listOf("Voice diary" to "اليومية الصوتية", "Review inbox" to "مراجعة المعاملات",
                "Read-only bank messages" to "رسائل البنك للقراءة فقط", "Recurring expenses" to "المصروفات المتكررة",
                "Categories & icons" to "الفئات والأيقونات", "Budgets" to "الميزانيات", "Savings goals" to "أهداف الادخار",
                "Currencies & rates" to "العملات وأسعار الصرف", "Backup & restore" to "النسخ والاستعادة",
                "Corrections & history" to "التصحيح والتاريخ", "Settings" to "الإعدادات")) {
                ui.onNode(hasText(if (ar) arabic else en) and hasClickAction()).performScrollTo().performClick()
                ui.onAllNodes(heading).onFirst().assertIsDisplayed()
                if(en=="Backup & restore")ui.onNode(hasText("Google Drive") and heading).performScrollTo().assertIsDisplayed()
                val back = ui.onNodeWithContentDescription(if (ar) "رجوع" else "Back")
                back.assertIsDisplayed().performClick()
                ui.onNodeWithTag("nav-more").assertIsSelected()
            }
        }
    }

    @Test fun returningToMoreFocusesTheSourceLinkForKeyboardUsers() {
        fun panes():List<String> {
            val values=mutableListOf<String>()
            fun visit(node:android.view.accessibility.AccessibilityNodeInfo?) {
                if(node==null)return
                node.paneTitle?.toString()?.let(values::add)
                for(i in 0 until node.childCount)visit(node.getChild(i))
            }
            visit(InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow)
            return values
        }
        fun pane(title:String) {
            ui.onNode(hasText(title) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertIsDisplayed()
            assertTrue("Page duplicates its native window title as a pane",panes().all { it.isEmpty() })
            ui.waitUntil(5000){InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow?.window?.title?.toString()==title}
        }
        ui.onNodeWithTag("nav-more").performClick()
        pane("More")
        val cases=org.json.JSONArray()
        for(label in listOf("Voice diary","Settings")) {
        val source=hasText(label) and hasClickAction()
        ui.onNode(source).performScrollTo()
        val beforeId=ui.onNode(source).fetchSemanticsNode().id
        ui.onNode(source).performClick()
        pane(label)
        ui.onNode(source).assertDoesNotExist()
        fun named(node:android.view.accessibility.AccessibilityNodeInfo?):Boolean {
            if(node==null)return false
            return node.text?.toString()==label||(0 until node.childCount).any { named(node.getChild(it)) }
        }
        fun hiddenAction(node:android.view.accessibility.AccessibilityNodeInfo?):Boolean {
            if(node==null)return false
            return node.isVisibleToUser&&node.isClickable&&named(node)||
                (0 until node.childCount).any { hiddenAction(node.getChild(it)) }
        }
        assertFalse("Inactive menu exposed a native action",hiddenAction(InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow))
        ui.onNodeWithContentDescription("Back").performClick()
        pane("More")
        ui.onNode(source).assertIsDisplayed().assertIsFocused()
        val node=ui.onNode(source).fetchSemanticsNode()
        cases.put(org.json.JSONObject().put("label",label).put("beforeId",beforeId).put("afterId",node.id)
            .put("sourceFocused",true).put("nativeHiddenActionAbsent",true).put("sourceBounds",node.boundsInRoot.toString()))
        }
        val folder=java.io.File(context.filesDir,"qa-accessibility").apply { mkdirs() }
        java.io.File(folder,"more-input-focus.json").writeText(org.json.JSONObject()
            .put("cases",cases).put("nativePanes",org.json.JSONArray(panes())).toString(2))
    }

    @Test fun primaryPagesHaveNamedActionsAndToggleStates() {
        val failures=mutableListOf<String>()
        fun inspect(page:String) {
            ui.waitForIdle()
            for(node in ui.onAllNodes(hasClickAction()).fetchSemanticsNodes()) {
                if(node.boundsInRoot.width<=0||node.boundsInRoot.height<=0)continue
                val text=node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { it.text }+
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()+
                    node.config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
                if(!text.any(Char::isLetterOrDigit))failures+="$page: unnamed action ${node.config}"
                if(node.config.contains(SemanticsProperties.ToggleableState)) {
                    val role=node.config.getOrNull(SemanticsProperties.Role)
                    if(role !in listOf(androidx.compose.ui.semantics.Role.Checkbox,androidx.compose.ui.semantics.Role.Switch))
                        failures+="$page: toggle role missing ${node.config}"
                }
            }
        }
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(ar,theme)
            for(tab in listOf("home","stats","accounts","more")) {
                ui.onNodeWithTag("nav-$tab").performClick();inspect("$ar/$theme/$tab")
            }
            for((en,arabic) in listOf("Voice diary" to "اليومية الصوتية","Review inbox" to "مراجعة المعاملات",
                "Read-only bank messages" to "رسائل البنك للقراءة فقط","Recurring expenses" to "المصروفات المتكررة",
                "Categories & icons" to "الفئات والأيقونات","Budgets" to "الميزانيات","Savings goals" to "أهداف الادخار",
                "Currencies & rates" to "العملات وأسعار الصرف","Backup & restore" to "النسخ والاستعادة",
                "Corrections & history" to "التصحيح والتاريخ","Settings" to "الإعدادات")) {
                ui.onNode(hasText(if(ar)arabic else en) and hasClickAction()).performScrollTo().performClick()
                inspect("$ar/$theme/$en")
                ui.onNodeWithContentDescription(if(ar)"رجوع"else"Back").performClick()
            }
        }
        assertTrue(failures.joinToString("\n"),failures.isEmpty())
    }

    @Test fun visiblePageTextAndTouchTargetsFit() {
        val rows = org.json.JSONArray()
        val failures = mutableListOf<String>()
        val pages = listOf("Voice diary" to "اليومية الصوتية", "Review inbox" to "مراجعة المعاملات",
            "Read-only bank messages" to "رسائل البنك للقراءة فقط", "Recurring expenses" to "المصروفات المتكررة",
            "Categories & icons" to "الفئات والأيقونات", "Budgets" to "الميزانيات", "Savings goals" to "أهداف الادخار",
            "Currencies & rates" to "العملات وأسعار الصرف", "Backup & restore" to "النسخ والاستعادة",
            "Corrections & history" to "التصحيح والتاريخ", "Settings" to "الإعدادات")
        fun reveal(id:Int,unmerged:Boolean):SemanticsNodeInteraction {
            val target=ui.onNode(SemanticsMatcher("node $id") { it.id==id },useUnmergedTree=unmerged)
            if(generateSequence(target.fetchSemanticsNode().parent){it.parent}.any { it.config.contains(SemanticsActions.ScrollBy) })target.performScrollTo()
            return target.assertIsDisplayed()
        }
        fun inspect(page: String) {
            ui.waitForIdle()
            capture("layout-"+page.lowercase().replace(Regex("[^a-z0-9]+"),"-"))
            for (node in ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()) {
                val layouts = mutableListOf<TextLayoutResult>()
                val shown=reveal(node.id,true)
                shown.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                val settled=shown.fetchSemanticsNode()
                val viewport=generateSequence(settled.parent){it.parent}.firstOrNull { it.config.contains(SemanticsActions.ScrollBy) }?.boundsInRoot?.height?:Float.MAX_VALUE
                check(layouts.isNotEmpty())
                for (raw in layouts) {
                    val input=raw.layoutInput
                    // shortcut: Compose 1.9.4 String semantics omit direction defaults; match paint until upstream fixes it.
                    val layout=if(node.config.contains(SemanticsProperties.EditableText))raw else TextLayoutResult(input,MultiParagraph(
                        MultiParagraphIntrinsics(input.text,resolveDefaults(input.style,input.layoutDirection),input.placeholders,input.density,input.fontFamilyResolver),
                        input.constraints,input.maxLines,input.overflow),raw.size)
                    val clippedContainer=layout.size.height<=viewport+1&&layout.size.height>settled.boundsInRoot.height+1
                    val clipped = clippedContainer||layout.didOverflowHeight||(0 until layout.lineCount).any {
                        layout.isLineEllipsized(it) || layout.getLineRight(it) - layout.getLineLeft(it) > layout.size.width + 0.5f||layout.getLineBottom(it)>layout.size.height+0.5f
                    }
                    rows.put(org.json.JSONObject().put("page", page).put("text", layout.layoutInput.text.text)
                        .put("clippedWidthOrEllipsis", clipped).put("overflowHeight", layout.didOverflowHeight)
                        .put("clippedContainer",clippedContainer).put("visibleBounds",settled.boundsInRoot.toString()).put("scrollViewportHeight",viewport)
                        .put("lines", org.json.JSONArray((0 until layout.lineCount).map { line ->
                            org.json.JSONObject().put("left", layout.getLineLeft(line)).put("right", layout.getLineRight(line))
                                .put("bottom", layout.getLineBottom(line)).put("ellipsized", layout.isLineEllipsized(line))
                        }))
                        .put("width", layout.size.width).put("height", layout.size.height).put("fontScale", context.resources.configuration.fontScale))
                    if (clipped) {
                        failures += "$page: ${layout.layoutInput.text.text}"
                        capture("clipped-$page-${node.id}".lowercase().replace(Regex("[^a-z0-9]+"),"-"))
                    }
                }
            }
            for (node in ui.onAllNodes(hasClickAction()).fetchSemanticsNodes()) {
                val touch = reveal(node.id,false).fetchSemanticsNode().touchBoundsInRoot
                val min = 48 * context.resources.displayMetrics.density
                rows.put(org.json.JSONObject().put("page",page).put("action",node.config.toString())
                    .put("touchWidth",touch.width).put("touchHeight",touch.height).put("minimumPixels",min))
                if (touch.height + 1 < min || touch.width + 1 < min) {
                    failures += "$page: undersized target ${node.config} (${touch.width} x ${touch.height}; minimum $min)"
                    capture("target-$page-${node.id}".lowercase().replace(Regex("[^a-z0-9]+"),"-"))
                }
            }
            val folder = java.io.File(context.filesDir, "qa-accessibility/$captureRun").apply { mkdirs() }
            java.io.File(folder, "page-layout.json").writeText(rows.toString(2))
        }
        for (ar in listOf(false, true)) for (theme in listOf("dark", "light")) {
            mode(ar,theme)
            ui.waitUntil(30000) { ui.onAllNodesWithText(if (ar) "المزيد" else "More").fetchSemanticsNodes().isNotEmpty() }
            for (tab in listOf("home", "stats", "accounts", "more")) {
                ui.onNodeWithTag("nav-$tab").performClick(); inspect("$ar-$theme-$tab")
            }
            for ((en, arabic) in pages) {
                ui.onNode(hasText(if (ar) arabic else en) and hasClickAction()).performScrollTo().performClick()
                inspect("$ar-$theme-$en")
                ui.onNodeWithContentDescription(if (ar) "رجوع" else "Back").performClick()
            }
        }
        assertTrue("Text or touch bounds failed: ${failures.joinToString()}", failures.isEmpty())
    }
}
