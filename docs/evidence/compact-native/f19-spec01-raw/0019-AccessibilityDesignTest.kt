package com.saldovault.app

import android.os.Build
import androidx.activity.compose.setContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
    @get:Rule val testName=org.junit.rules.TestName()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get() = (context.applicationContext as VaultApp).repository
    private lateinit var scenario: ActivityScenario<MainActivity>
    private lateinit var before: String
    private var settings = emptyList<DocumentRow>()
    private val captureRun=(InstrumentationRegistry.getArguments().getString("evaluationLabel")?:
        "a11y-"+java.util.UUID.randomUUID().toString().take(8)).also { check(it.matches(Regex("[a-z0-9-]{1,24}"))) }
    private val evidenceDir get()=java.io.File(context.filesDir,"qa-accessibility/$captureRun").apply { mkdirs() }
    private var restoreAttempts=0

    @Before fun prepare() = runBlocking {
        check(Build.HARDWARE in listOf("ranchu", "goldfish"))
        check(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0)
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.serviceInfo=automation.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        withTimeout(20000) { (context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() } }
        repo.seed()
        settings = repo.dao.documents().filter { it.id in setOf("setting:language", "setting:theme", "setting:privacyScreen", "setting:appLock") }
        before = repo.fingerprint()
        val preimage=java.io.File(evidenceDir,"preimage-${testName.methodName}.json")
        check(!preimage.exists()) { "Use a fresh evaluationLabel for native preimages" }
        preimage.writeText(org.json.JSONObject().put("fingerprint",before)
            .put("ownedSettings",org.json.JSONArray(listOf("language","theme","privacyScreen","appLock")))
            .put("rows",org.json.JSONArray(settings.map { row->org.json.JSONObject().put("id",row.id)
                .put("kind",row.kind).put("payload",row.payload).put("updatedAt",row.updatedAt) })).toString(2))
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
        val after=repo.fingerprint()
        java.io.File(evidenceDir,"guard-${testName.methodName}-${++restoreAttempts}.json").writeText(
            org.json.JSONObject().put("before",before).put("after",after).put("walletUnchanged",before==after).toString(2))
        assertEquals("Accessibility audit changed wallet data",before,after)
    }

    @After fun close() = runBlocking {
        val hideKeyboard=runCatching {
            val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
            if(automation.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD })
                android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input keyevent 4")).use { it.readBytes() }
        }
        try { if(::before.isInitialized)restoreAppearance() }
        finally { if(::scenario.isInitialized)scenario.close() }
        hideKeyboard.getOrThrow()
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
        val folder=evidenceDir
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
                val folder=evidenceDir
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
            val option=hasText(if(ar)target.arabic else target.english) and radio
            ui.onNode(option).assertIsNotSelected()
            focusByTab(option)
            capture("icon-before-activate-$ar-$theme")
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_ENTER)
            val pickerHeading=hasText(if(ar)"أيقونات الفئات"else"Category icons") and heading
            ui.waitUntil(10000) { ui.onAllNodes(pickerHeading).fetchSemanticsNodes().isEmpty() }
            capture("icon-after-activate-$ar-$theme")
            ui.onNodeWithText(if(ar)"اختر أيقونة"else"Choose an icon").performScrollTo().performClick()
            focusByTab(option)
            ui.onNode(option).assertIsSelected().assertIsDisplayed()
            capture("selected-icon-$ar-$theme")
            ui.onNodeWithText(search).performTextReplacement(wallet.english)
            val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
            val walletOption=hasText(if(ar)wallet.arabic else wallet.english) and radio
            ui.onNode(walletOption).assertIsNotSelected()
            focusByTab(walletOption)
            capture("icon-before-native-tap-$ar-$theme")
            check(Build.VERSION.SDK_INT>=34&&automation.clearCache())
            val row=ui.onNode(walletOption).assertIsDisplayed().fetchSemanticsNode()
            val raw=androidx.compose.ui.geometry.Rect(row.positionOnScreen,androidx.compose.ui.geometry.Size(row.size.width.toFloat(),row.size.height.toFloat()))
            assertTrue("Radio row is clipped",row.boundsInRoot.width+1>=row.size.width&&row.boundsInRoot.height+1>=row.size.height)
            val root=requireNotNull(automation.rootInActiveWindow)
            assertEquals(context.packageName,root.packageName.toString())
            assertEquals(if(ar)"أيقونات الفئات"else"Category icons",root.window.title.toString())
            assertTrue(root.window.isActive&&root.window.isFocused)
            val native=requireNotNull(nativeAction(root,if(ar)wallet.arabic else wallet.english))
            val bounds=android.graphics.Rect().also { native.getBoundsInScreen(it) }
            assertTrue("Native radio row clips painted bounds",bounds.left<=raw.left+1&&bounds.top<=raw.top+1&&bounds.right+1>=raw.right&&bounds.bottom+1>=raw.bottom)
            assertFalse("Native radio target is smaller than48dp",smallTouch(androidx.compose.ui.geometry.Rect(bounds.left.toFloat(),bounds.top.toFloat(),bounds.right.toFloat(),bounds.bottom.toFloat())))
            val ime=android.graphics.Rect().also { rect->automation.windows.firstOrNull { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.getBoundsInScreen(rect) }
            assertTrue("Radio target is under the actual keyboard",ime.isEmpty||bounds.bottom<=ime.top+1)
            osTap(ui.onNode(walletOption))
            ui.waitUntil(10000) { ui.onAllNodes(pickerHeading).fetchSemanticsNodes().isEmpty() }
            ui.onNodeWithText(if(ar)"اختر أيقونة"else"Choose an icon").performScrollTo().performClick()
            focusByTab(walletOption)
            ui.onNode(walletOption).assertIsSelected().assertIsDisplayed()
            capture("selected-native-icon-$ar-$theme")
            java.io.File(evidenceDir,"native-icon-touch-$ar-$theme.json").writeText(org.json.JSONObject()
                .put("arabic",ar).put("theme",theme).put("fontScale",context.resources.configuration.fontScale)
                .put("nativeBounds",bounds.flattenToString()).put("paintedBounds",raw.toString()).put("selectedIcon",wallet.key)
                .put("input","OS DOWN/UP after focused-row reveal, measured IME clearance and whole-row48dp checks").toString(2))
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

    private fun measuredLayout(raw:TextLayoutResult,editable:Boolean):TextLayoutResult {
        val input=raw.layoutInput
        // shortcut: Compose 1.9.4 String semantics omit direction defaults; match them until upstream fixes it.
        return if(editable)raw else TextLayoutResult(input,MultiParagraph(
            MultiParagraphIntrinsics(input.text,resolveDefaults(input.style,input.layoutDirection),input.placeholders,input.density,input.fontFamilyResolver),
            input.constraints,input.maxLines,input.overflow),raw.size)
    }
    private fun clippedText(layout:TextLayoutResult,containerClipped:Boolean):Boolean =
        containerClipped||layout.didOverflowHeight||(0 until layout.lineCount).any {
            // Semantic reconstruction differs by one physical pixel on current fonts; retain native clipping controls.
            layout.isLineEllipsized(it)||layout.getLineRight(it)-layout.getLineLeft(it)>layout.size.width+1f||layout.getLineBottom(it)>layout.size.height+0.5f
        }
    private fun smallTouch(bounds:androidx.compose.ui.geometry.Rect):Boolean {
        val min=48*context.resources.displayMetrics.density
        return bounds.width+1<min||bounds.height+1<min
    }

    @Test fun textAndTouchMeasurementsRejectBrokenControls() {
        val observations=org.json.JSONArray()
        fun verify(label:String,target:SemanticsNodeInteraction,expected:Boolean) {
            target.assertIsDisplayed()
            val node=target.fetchSemanticsNode();val layouts=mutableListOf<TextLayoutResult>()
            target.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
            val layout=measuredLayout(layouts.single(),node.config.contains(SemanticsProperties.EditableText))
            val clipped=clippedText(layout,(layout.size.height>node.boundsInRoot.height+1||layout.size.width>node.boundsInRoot.width+1))
            observations.put(org.json.JSONObject().put("control",label).put("expectedClipped",expected).put("observedClipped",clipped)
                .put("text",layout.layoutInput.text.text).put("size",layout.size.toString()).put("bounds",node.boundsInRoot.toString()))
            assertEquals(label,expected,clipped)
        }
        try {
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                mode(ar,theme);ui.onNodeWithTag("nav-home").performClick()
                val labels=if(ar)listOf("يومي","تقويم","أسبوعي","شهري","الإجمالي")else listOf("Daily","Calendar","Weekly","Monthly","Total")
                for(label in labels)verify("$ar-$theme-$label",ui.onNodeWithText(label,useUnmergedTree=true),false)
                capture("calibration-labels-$ar-$theme")
            }
            scenario.onActivity { activity->activity.setContent {
                MaterialTheme(colorScheme=vaultColorScheme(false),typography=compactTypography(false)) {
                    Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        Text("Wrapping text remains readable",modifier=Modifier.width(120.dp).testTag("wrap-control"))
                        Text("Deliberately clipped width control",modifier=Modifier.width(40.dp).testTag("width-control"),maxLines=1,overflow=TextOverflow.Ellipsis)
                        Text("Deliberately clipped height control",modifier=Modifier.height(8.dp).testTag("height-control"))
                        Box(Modifier.width(80.dp).clipToBounds()) { Text("A wider child clipped by its parent",Modifier.requiredWidth(200.dp).testTag("parent-width-control")) }
                        Box(Modifier.size(20.dp).clipToBounds()) { Box(Modifier.fillMaxSize().clickable {}.testTag("expanded-control")) }
                        val config=LocalViewConfiguration.current
                        CompositionLocalProvider(LocalViewConfiguration provides object:ViewConfiguration by config {
                            override val minimumTouchTargetSize=DpSize(20.dp,20.dp)
                        }) { Box(Modifier.size(20.dp).clickable {}.testTag("small-control")) }
                    }
                    }
                }
            } }
            ui.waitForIdle();capture("calibration-broken-controls")
            verify("wrapping",ui.onNodeWithTag("wrap-control"),false)
            verify("width clipping",ui.onNodeWithTag("width-control"),true)
            verify("height clipping",ui.onNodeWithTag("height-control"),true)
            verify("parent width clipping",ui.onNodeWithTag("parent-width-control"),true)
            val expanded=ui.onNodeWithTag("expanded-control").fetchSemanticsNode().touchBoundsInRoot
            observations.put(org.json.JSONObject().put("control","platform-expanded touch").put("bounds",expanded.toString()).put("rejected",smallTouch(expanded)))
            assertFalse("Probe rejected the platform expanded 48dp hit area",smallTouch(expanded))
            val bounds=ui.onNodeWithTag("small-control").fetchSemanticsNode().touchBoundsInRoot
            observations.put(org.json.JSONObject().put("control","undersized touch").put("bounds",bounds.toString()).put("rejected",smallTouch(bounds)))
            assertTrue("Probe accepted a 20dp touch area",smallTouch(bounds))
        }finally { java.io.File(evidenceDir,"calibration.json").writeText(observations.toString(2)) }
    }

    @Test fun navigationAndPeriodWordsStayWhole() {
        try {
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                mode(ar,theme);ui.onNodeWithTag("nav-home").performClick()
                capture("whole-labels-$ar-$theme")
                val labels=if(ar)listOf("السجل","الإحصائيات","الحسابات","المزيد","يومي","تقويم","أسبوعي","شهري","الإجمالي")
                    else listOf("Records","Statistics","Accounts","More","Daily","Calendar","Weekly","Monthly","Total")
                for(label in labels) {
                    val target=ui.onNodeWithText(label,useUnmergedTree=true)
                    val layouts=mutableListOf<TextLayoutResult>()
                    target.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                    val layout=measuredLayout(layouts.single(),false)
                    assertEquals("Word fragments in $ar/$theme/$label",1,layout.lineCount)
                    assertFalse("Clipped $label",clippedText(layout,layout.size.height>target.fetchSemanticsNode().boundsInRoot.height+1))
                }
            }
        }catch(failure:Throwable) { runCatching { capture("whole-labels-failure") }.exceptionOrNull()?.let(failure::addSuppressed);throw failure }
    }

    @Test fun calendarDatesHaveSeparate48dpTouchAreas() {
        val rows=org.json.JSONArray()
        val month=java.time.YearMonth.now(runBlocking { repo.snapshot().homeZone() })
        val start=month.atDay(1).with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.MONDAY)).dayOfMonth
        try {
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                mode(ar,theme);ui.onNodeWithTag("nav-home").performClick()
                ui.onNodeWithTag("records-period-calendar").performScrollTo().performClick()
                for(day in listOf(start,start+6)) {
                    var moves=0
                    val focused=hasTestTag("records-day-$day") and isFocused()
                    while(ui.onAllNodes(focused).fetchSemanticsNodes().isEmpty()&&moves++<150) {
                        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_TAB)
                        ui.waitForIdle()
                    }
                    ui.onNode(focused).assertIsDisplayed()
                    val nodes=(start..start+6).map { ui.onNodeWithTag("records-day-$it").fetchSemanticsNode() }
                    val visible=nodes.filter { it.boundsInRoot.width+1>=it.size.width&&it.boundsInRoot.height+1>=it.size.height }
                    for(node in visible)assertFalse("Calendar touch target is undersized",smallTouch(node.touchBoundsInRoot))
                    for((a,b)in visible.zipWithNext()) {
                        val overlap=a.touchBoundsInRoot.intersect(b.touchBoundsInRoot)
                        rows.put(org.json.JSONObject().put("arabic",ar).put("theme",theme).put("day",day).put("left",a.touchBoundsInRoot.toString()).put("right",b.touchBoundsInRoot.toString()).put("overlap",overlap.toString()))
                        assertTrue("Adjacent calendar dates have overlapping touch areas",overlap.width<=1||overlap.height<=1)
                    }
                }
                for(day in 1..7) {
                    val layouts=mutableListOf<TextLayoutResult>()
                    ui.onNodeWithTag("records-weekday-$day").performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                    assertEquals("Weekday label must not break into fragments",1,measuredLayout(layouts.single(),false).lineCount)
                }
                capture("calendar-$ar-$theme")
                ui.onNodeWithTag("records-day-${start+6}").performClick().assertIsSelected()
            }
        }catch(failure:Throwable) { runCatching { capture("calendar-failure") }.exceptionOrNull()?.let(failure::addSuppressed);throw failure }
        finally { java.io.File(evidenceDir,"calendar-touch.json").writeText(rows.toString(2)) }
    }

    @Test fun realEditorDraftFieldsAndActionsRemainReachableWithIme()=exerciseEditorDraftCases(
        listOf("entry","correction","split","account","transfer","capture","category","reconcile","recurring","budgets","goals","settle","transcript"))

    @Test fun auditReversalFieldAndActionsRemainReachableWithIme()=exerciseEditorDraftCases(listOf("audit-reversal"))

    @Test fun conditionalAndNestedEditorFieldsRemainReachableWithIme()=exerciseEditorDraftCases(
        listOf("split-correction","instrument","statement","rename","terms","icon-search","audit-reversal"))

    @Test fun inlineTransactionAndPaymentFieldsRemainReachableWithIme()=exerciseEditorDraftCases(
        listOf("detail-tags","detail-reverse","payment-correction","timezone","split-third"))

    private fun nativeAction(node:android.view.accessibility.AccessibilityNodeInfo?,label:String):android.view.accessibility.AccessibilityNodeInfo? {
            if(node==null)return null
            if(node.text?.toString()==label) {
                var action:android.view.accessibility.AccessibilityNodeInfo=node
                while(!action.isClickable)action=action.parent?:return null
                // Editable values can equal an action label, including a picker search query.
                if(!action.isEditable)return action
            }
            for(i in 0 until node.childCount)nativeAction(node.getChild(i),label)?.let { return it }
            return null
        }

    private fun osTap(target:SemanticsNodeInteraction) {
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        val node=target.assertIsDisplayed().fetchSemanticsNode()
        val point=node.positionOnScreen+androidx.compose.ui.geometry.Offset(node.size.width/2f,node.size.height/2f)
        val down=android.os.SystemClock.uptimeMillis()
        for(action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)) {
            val event=android.view.MotionEvent.obtain(down,android.os.SystemClock.uptimeMillis(),action,point.x,point.y,0)
            try { assertTrue("OS touch injection failed",automation.injectInputEvent(event,true)) }finally { event.recycle() }
        }
    }

    private fun exerciseEditorDraftCases(kinds:List<String>) {
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        val state=runBlocking { repo.snapshot() }
        check(state.entries.map { it.idempotencyKey }.toSet()==setOf("opening:survey-egp","opening:survey-eur","survey-lunch-v1"))
        check(state.docs("recurring").isEmpty()&&state.docs("occurrence").isEmpty())
        val records=org.json.JSONArray()
        var lastObservation=""
        try {
            for(ar in listOf(false,true))for(dark in listOf(true,false))for(kind in kinds) {
                var closed=false
                lateinit var model:VaultModel
                val lunch=state.entries.single { it.idempotencyKey=="survey-lunch-v1" }
                val food=lunch.postings.single { it.accountId=="food:EGP" }
                val memorySplit=lunch.copy(id="a11y-memory-split",idempotencyKey="a11y-memory-split",postings=lunch.postings.filter { it.accountId!=food.accountId }+
                    listOf(food.copy(signedMinor=2000),food.copy(accountId="transport:EGP",signedMinor=1500,categoryId="transport")))
                check(state.accounts.none { it.id=="a11y-memory-card" })
                val accountCase=kind in listOf("instrument","statement","rename","terms")
                val inMemory=state.copy(accounts=state.accounts+if(accountCase)listOf(AccountRow("a11y-memory-card","Accessibility card","EGP","LIABILITY"))else emptyList(),
                    entries=state.entries+if(kind=="split-correction")listOf(memorySplit)else emptyList(),documents=state.documents+listOf(
                    DocumentRow("a11y-memory-payment","occurrence",org.json.JSONObject().put("expectedMinor",3500).put("dueAt",System.currentTimeMillis()).put("localDate","2026-10-27").put("allocations",if(kind=="payment-correction")org.json.JSONArray().put(org.json.JSONObject().put("id","memory-allocation").put("principal",3500).put("interest",0).put("fees",0))else org.json.JSONArray()).put("currency","EGP").put("account","survey-egp").put("name","Draft payment").toString()),
                    DocumentRow("a11y-memory-voice","voice","{\"transcript\":\"English and عربي draft\"}")))
                scenario.onActivity { activity->
                    model=androidx.lifecycle.ViewModelProvider(activity)[VaultModel::class.java]
                    activity.setContent {
                        key(ar,dark,kind) {
                        CompositionLocalProvider(LocalArabic provides ar,LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                            MaterialTheme(colorScheme=vaultColorScheme(dark),typography=compactTypography(ar)) {
                                var open by remember(ar,dark,kind) { mutableStateOf(true) }
                                Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
                                    if(open) {
                                        val cancel={closed=true;open=false;Unit}
                                        when(kind) {
                                            "entry"->EntryEditor(inMemory,model,close=cancel)
                                            "correction"->EntryEditor(inMemory,model,inMemory.entries.single { it.idempotencyKey=="survey-lunch-v1" },cancel)
                                            "split","split-third"->SplitEditor(inMemory,model,close=cancel)
                                            "split-correction"->SplitEditor(inMemory,model,memorySplit,cancel)
                                            "instrument","statement","rename","terms"->AccountDetails(inMemory,model,"a11y-memory-card",cancel)
                                            "icon-search"->CategoryEditor(inMemory,model,null,cancel)
                                            "audit-reversal"->Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState())) { AuditPage(inMemory,model) }
                                            "detail-tags","detail-reverse"->EntryDetails(inMemory,model,lunch.id,cancel,{})
                                            "payment-correction"->Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState())) { BillsPage(inMemory,model,{},{}) }
                                            "timezone"->Column(Modifier.fillMaxSize()) { TimeZoneChoice(inMemory.homeZone()){} }
                                            "account"->AccountEditor(inMemory,model,cancel)
                                            "transfer"->TransferEditor(inMemory,model,cancel)
                                            "capture"->CaptureEditor(model,{},cancel)
                                            "category"->CategoryEditor(inMemory,model,null,cancel)
                                            "reconcile"->ReconcileEditor(inMemory,model,cancel)
                                            "recurring"->RecurringEditor(inMemory,model,cancel)
                                            "budgets","goals"->PlanEditor(inMemory,model,kind,null,cancel)
                                            "settle"->SettleEditor(inMemory,model,"a11y-memory-payment",cancel)
                                            "transcript"->DiaryTranscriptEditor(inMemory,model,"a11y-memory-voice",cancel)
                                        }
                                    }
                                }
                            }
                        }
                        }
                    }
                }
                ui.waitForIdle()
                automation.waitForIdle(500,5000)
                if(kind=="account") {
                    ui.onNode(hasText(if(ar)"نوع الحساب"else"Account type") and hasClickAction()).performScrollTo().performClick()
                    ui.onNode(hasText(if(ar)"بطاقة ائتمان / التزام"else"Credit card / liability") and SemanticsMatcher.expectValue(SemanticsProperties.Role,androidx.compose.ui.semantics.Role.RadioButton)).performScrollTo().assertIsDisplayed().performClick()
                    ui.onNode(hasText(if(ar)"الدين الافتتاحي"else"Opening amount owed") and hasSetTextAction()).assertExists()
                }
                val branch=when(kind) {
                    "split-third"->if(ar)"إضافة جزء لفئة"else"Add category part"
                    "detail-tags"->if(ar)"تفاصيل إضافية"else"More details"
                    "detail-reverse"->if(ar)"عكس القيد"else"Reverse record"
                    "payment-correction"->if(ar)"تصحيح هذا السداد"else"Correct this payment"
                    "timezone"->if(ar)"المنطقة الزمنية الأساسية"else"Home time zone"
                    "instrument"->if(ar)"إضافة طريقة دفع"else"Add payment method"
                    "statement"->if(ar)"إضافة كشف البنك"else"Add bank statement"
                    "rename"->if(ar)"تغيير اسم الحساب"else"Rename account"
                    "terms"->if(ar)"مواعيد البطاقة وحد الائتمان"else"Card dates and limit"
                    "icon-search"->if(ar)"اختر أيقونة"else"Choose an icon"
                    "audit-reversal"->if(ar)"عكس القيد"else"Reverse record"
                    else->null
                }
                branch?.let {
                    val target=ui.onAllNodes(hasText(it) and hasClickAction()).onFirst()
                    if(generateSequence(target.fetchSemanticsNode().parent){it.parent}.any { node->node.config.contains(SemanticsActions.ScrollBy) })target.performScrollTo()
                    target.assertIsDisplayed().performClick()
                }
                val rootTitle=when(kind) {
                    "detail-tags","detail-reverse"->if(ar)"تفاصيل المعاملة"else"Transaction details"
                    "payment-correction"->if(ar)"تصحيح السداد الفعلي"else"Correct actual payment"
                    "timezone"->if(ar)"المنطقة الزمنية الأساسية"else"Home time zone"
                    "instrument"->if(ar)"طريقة الدفع"else"Payment method"
                    "statement"->if(ar)"كشف حسب بيانات البنك"else"Bank-reported statement"
                    "rename","terms"->"Accessibility card"
                    "icon-search"->if(ar)"أيقونات الفئات"else"Category icons"
                    "audit-reversal"->if(ar)"عكس هذا القيد؟"else"Reverse this record?"
                    "entry"->if(ar)"إضافة معاملة"else"Add transaction"
                    "correction"->if(ar)"تصحيح المعاملة"else"Correct transaction"
                    "split","split-third"->if(ar)"تقسيم مصروف"else"Split purchase"
                    "split-correction"->if(ar)"تصحيح مصروف مقسم"else"Correct split purchase"
                    "account"->if(ar)"حساب جديد"else"New account"
                    "transfer"->if(ar)"تحويل / سداد بطاقة"else"Transfer / card repayment"
                    "capture"->if(ar)"احكِ يومك"else"Tell your day"
                    "category"->if(ar)"تصميم الفئة"else"Category studio"
                    "reconcile"->if(ar)"مطابقة كشف حساب"else"Reconcile a statement"
                    "recurring"->if(ar)"مصروف متكرر"else"Recurring expense"
                    "budgets"->if(ar)"ميزانية شهرية"else"Monthly budget"
                    "goals"->if(ar)"هدف ادخار"else"Savings goal"
                    "settle"->if(ar)"السداد الفعلي"else"Actual payment"
                    "transcript"->if(ar)"تعديل النص"else"Edit transcript"
                    else->error("Unmapped editor $kind")
                }
                val nativeTitle=if(kind in listOf("rename","terms"))if(ar)"تفاصيل الحساب"else"Account details"else rootTitle
                ui.waitUntil(10000){automation.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION&&it.isFocused&&it.title?.toString()==nativeTitle }}
                val rootId=rootTitle.let { ui.onNode(isRoot() and hasAnyDescendant(hasText(it) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)),useUnmergedTree=true).fetchSemanticsNode().id }
                val activeRoot=SemanticsMatcher("active editor root") { node->generateSequence(node.parent){it.parent}.any { it.id==rootId } }
                fun action(label:String)=ui.onNode(hasText(label) and hasClickAction() and activeRoot)
                val closeLabel=when(kind){"terms","detail-tags"->if(ar)"تم"else"Done";"icon-search","timezone"->if(ar)"إغلاق"else"Close";else->if(ar)"إلغاء"else"Cancel"}
                val actionLabels=if(kind in listOf("terms","icon-search","detail-tags","timezone"))listOf(closeLabel)else listOf(if(kind=="detail-reverse")if(ar)"تأكيد عكس القيد"else"Confirm reversal"else if(ar)"حفظ"else"Save",closeLabel)
                fun actionFrames(labels:List<String>):Pair<List<androidx.compose.ui.semantics.SemanticsNode>,List<android.graphics.Rect?>> {
                    // Android can retain pre-scroll bounds after Compose has moved the inline action.
                    check(Build.VERSION.SDK_INT>=34&&automation.clearCache())
                    val nodes=labels.map { action(it).assertIsEnabled().fetchSemanticsNode() }
                    val native=labels.map { label->automation.windows.filter { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION&&it.isFocused&&it.title?.toString()==nativeTitle&&it.root?.packageName?.toString()==context.packageName }
                        .mapNotNull { nativeAction(it.root,label) }.singleOrNull()?.let { android.graphics.Rect().also(it::getBoundsInScreen) } }
                    return nodes to native
                }
                fun actionsFit(actions:List<androidx.compose.ui.semantics.SemanticsNode>,native:List<android.graphics.Rect?>,keyboard:android.graphics.Rect):Boolean = actions.withIndex().all { (index,it)->
                            val p=it.positionOnScreen
                            val bounds=native[index]
                            bounds!=null&&bounds.left>=0&&bounds.right<=context.resources.displayMetrics.widthPixels&&bounds.top>=0&&bounds.bottom<=keyboard.top&&
                                bounds.width()+1>=48*context.resources.displayMetrics.density&&bounds.height()+1>=48*context.resources.displayMetrics.density&&
                                bounds.left<=p.x+1&&bounds.top<=p.y+1&&bounds.right>=p.x+it.size.width-1&&bounds.bottom>=p.y+it.size.height-1&&
                            p.x>=0&&p.x+it.size.width<=context.resources.displayMetrics.widthPixels+1&&
                                p.y>=0&&p.y+it.size.height<=keyboard.top+1&&
                                it.boundsInRoot.width+1>=it.size.width&&it.boundsInRoot.height+1>=it.size.height&&!smallTouch(it.touchBoundsInRoot)
                        }
                if(kind in listOf("entry","category"))ui.onNodeWithText(if(ar)"تفاصيل إضافية"else"More details").performScrollTo().performClick()
                val fields=ui.onAllNodes(hasSetTextAction() and activeRoot).fetchSemanticsNodes().map { it.id }
                val expected=mapOf("entry" to 4,"correction" to 5,"split" to 5,"account" to 3,"transfer" to 3,"capture" to 1,"category" to 5,"reconcile" to 2,"recurring" to 6,"budgets" to 2,"goals" to 3,"settle" to 4,"transcript" to 2,"split-correction" to 6,"instrument" to 2,"statement" to 4,"rename" to 1,"terms" to 3,"icon-search" to 1,"audit-reversal" to 1,"detail-tags" to 1,"detail-reverse" to 1,"payment-correction" to 1,"timezone" to 1,"split-third" to 6)
                assertEquals("Editable branch coverage for $kind",expected.getValue(kind),fields.size)
                for((index,id)in fields.withIndex()) {
                    val field=ui.onNode(SemanticsMatcher("field $id"){it.id==id})
                    fun revealField() {
                        if(generateSequence(field.fetchSemanticsNode().parent){it.parent}.any { it.config.contains(SemanticsActions.ScrollBy) })field.performScrollTo()
                    }
                    revealField()
                    field.performTouchInput { click() };field.assertIsFocused()
                    val longDraft="English and عربي draft\nSecond line 12.34 EUR\nThird line محفوظ\nLast line retained"
                    if(index==0&&kind in listOf("capture","transcript")) { field.performTextReplacement(longDraft);field.assertTextContains(longDraft) }
                    ui.waitUntil(10000){automation.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
                    automation.waitForIdle(500,5000)
                    fun revealState():String {
                        val node=field.fetchSemanticsNode()
                        val scroll=generateSequence(node.parent){it.parent}.firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) }?.value?.invoke()
                        return "${node.boundsInRoot};scroll=$scroll"
                    }
                    val beforeReveal=revealState()
                    revealField();ui.waitForIdle()
                    val afterReveal=revealState()
                    var geometry="";var previous:String?=null
                    ui.waitUntil(10000) {
                        val keyboard=android.graphics.Rect().also { automation.windows.singleOrNull { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.getBoundsInScreen(it) }
                        val node=field.fetchSemanticsNode();val at=node.positionOnScreen
                        val (actions,native)=actionFrames(actionLabels)
                        geometry="field=$at/${node.size};keyboard=$keyboard;actions=${actions.map { it.positionOnScreen to it.touchBoundsInRoot }}"
                        geometry+=";native=$native"
                        lastObservation="$kind/$ar/$dark/$index: beforeReveal=$beforeReveal;afterReveal=$afterReveal;$geometry;visible=${node.boundsInRoot};screen=${context.resources.displayMetrics.widthPixels};actionsVisual=${actions.map { it.positionOnScreen to (it.size to it.boundsInRoot) }}"
                        val fits=!keyboard.isEmpty&&at.y>=0&&at.y+node.size.height<=keyboard.top+1&&
                            node.boundsInRoot.width+1>=node.size.width&&node.boundsInRoot.height+1>=node.size.height&&actionsFit(actions,native,keyboard)
                        lastObservation+=";fieldChecks=${listOf(!keyboard.isEmpty,at.y>=0,at.y+node.size.height<=keyboard.top+1,node.boundsInRoot.width+1>=node.size.width,node.boundsInRoot.height+1>=node.size.height)};fits=$fits;stable=${geometry==previous}"
                        val settled=fits&&geometry==previous;previous=geometry;settled
                    }
                    records.put(org.json.JSONObject().put("kind",kind).put("arabic",ar).put("dark",dark).put("fieldIndex",index)
                        .put("fontScale",context.resources.configuration.fontScale).put("beforeImeReveal",beforeReveal).put("afterImeReveal",afterReveal).put("geometry",geometry))
                    if(index==fields.lastIndex)capture("editor-$kind-$ar-$dark")
                }
                assertTrue("Cancel must activate with the IME still open",automation.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD })
                if(kind in listOf("terms","detail-tags")) {
                    val saveLabel=if(kind=="detail-tags")if(ar)"حفظ الوسوم"else"Save tags"else if(ar)"حفظ مواعيد البطاقة والحد"else"Save card dates and limit"
                    action(saveLabel).performScrollTo();ui.waitForIdle()
                    automation.waitForIdle(500,5000)
                    var previous:String?=null;var geometry=""
                    ui.waitUntil(10000) {
                        val keyboard=android.graphics.Rect().also { automation.windows.singleOrNull { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.getBoundsInScreen(it) }
                        val (actions,native)=actionFrames(listOf(saveLabel,closeLabel))
                        geometry="keyboard=$keyboard;actions=${actions.map { it.positionOnScreen to (it.size to it.boundsInRoot) }};native=$native"
                        lastObservation="$kind/$ar/$dark/inline-save: $geometry"
                        val settled=!keyboard.isEmpty&&actionsFit(actions,native,keyboard)&&geometry==previous
                        previous=geometry;settled
                    }
                    records.put(org.json.JSONObject().put("kind",kind).put("arabic",ar).put("dark",dark).put("action","inline-save").put("geometry",geometry))
                }
                osTap(action(closeLabel))
                ui.waitForIdle()
                ui.waitUntil(10000){automation.windows.none { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
                automation.waitForIdle(500,5000)
                if(kind=="detail-reverse") {
                    ui.onAllNodes(hasSetTextAction() and activeRoot).assertCountEquals(0)
                    osTap(action(if(ar)"تم"else"Done"))
                }
                if(accountCase&&kind!="terms"||kind=="icon-search") {
                    if(kind in listOf("instrument","statement","icon-search"))ui.waitUntil(10000) { ui.onAllNodes(isRoot(),useUnmergedTree=true).fetchSemanticsNodes().none { it.id==rootId } }
                    val parentTitle=if(accountCase)"Accessibility card"else if(ar)"تصميم الفئة"else"Category studio"
                    val parentWindow=if(accountCase)if(ar)"تفاصيل الحساب"else"Account details"else parentTitle
                    ui.waitUntil(10000) { automation.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION&&it.isFocused&&it.title?.toString()==parentWindow } }
                    val parentId=ui.onNode(isRoot() and hasAnyDescendant(hasText(parentTitle) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)),useUnmergedTree=true).fetchSemanticsNode().id
                    val parentScope=SemanticsMatcher("returned parent") { node->generateSequence(node.parent){it.parent}.any { it.id==parentId } }
                    if(kind=="rename") {
                        ui.onAllNodes(hasSetTextAction() and parentScope).assertCountEquals(0)
                        ui.onAllNodes(hasText(if(ar)"حفظ"else"Save") and hasClickAction() and parentScope).assertCountEquals(0)
                    }
                    osTap(ui.onNode(hasText(if(accountCase)if(ar)"تم"else"Done"else if(ar)"إلغاء"else"Cancel") and hasClickAction() and parentScope))
                }
                ui.waitForIdle()
                assertTrue("Cancel did not exit $kind",closed||kind in listOf("audit-reversal","payment-correction","timezone")&&ui.onAllNodes(hasText(rootTitle) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).fetchSemanticsNodes().isEmpty())
                ui.runOnIdle { model.diaryEdits.remove("a11y-memory-voice") }
            }
        }catch(failure:Throwable) {
            java.io.File(evidenceDir,"editor-failure-cause.txt").writeText(failure.stackTraceToString())
            runCatching {
                val native=org.json.JSONArray()
                fun record(node:android.view.accessibility.AccessibilityNodeInfo?,window:CharSequence?) {
                    if(node==null||native.length()>=1500)return
                    val bounds=android.graphics.Rect().also(node::getBoundsInScreen)
                    native.put(org.json.JSONObject().put("window",window).put("text",node.text).put("description",node.contentDescription).put("clickable",node.isClickable).put("enabled",node.isEnabled).put("visible",node.isVisibleToUser).put("bounds",bounds.flattenToString()))
                    for(index in 0 until node.childCount)record(node.getChild(index),window)
                }
                automation.windows.forEach {record(it.root,it.title)}
                java.io.File(evidenceDir,"editor-failure-native.json").writeText(native.toString(2))
            }.exceptionOrNull()?.let(failure::addSuppressed)
            runCatching { capture("editor-failure");if(failure !is java.util.concurrent.TimeoutException)java.io.File(evidenceDir,"editor-failure.txt").writeText(ui.onAllNodes(isRoot(),useUnmergedTree=true).printToString(maxDepth=40)) }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }finally {
            java.io.File(evidenceDir,"editor-layout.json").writeText(records.toString(2))
            java.io.File(evidenceDir,"editor-last-observation.txt").writeText(lastObservation)
        }
    }

    @Test fun primaryAndExpandedPageFieldsRemainReachableWithIme() {
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        val prefix="a11y-ime:"+java.util.UUID.randomUUID()
        val source=prefix+":source";val candidate=prefix+":candidate"
        val records=org.json.JSONArray()
        runBlocking {
            check(repo.dao.document(source)==null&&repo.dao.document(candidate)==null)
            repo.db.withTransaction {
                repo.dao.document(DocumentRow(source,"evidence",org.json.JSONObject().put("text","Accessibility draft 12.34 EGP").put("sourceId",prefix).toString()))
                repo.dao.document(DocumentRow(candidate,"candidate",org.json.JSONObject().put("evidence",source).put("text","Accessibility draft 12.34 EGP").put("account","survey-egp").put("category","food").put("kind","EXPENSE").put("minor",1234).put("occurredAt",System.currentTimeMillis()).put("issues",org.json.JSONArray()).toString()))
            }
        }
        try {
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                mode(ar,theme)
                for(page in listOf("home","stats","rules","backup","voice","review")) {
                    ui.onNodeWithTag("nav-"+if(page in listOf("home","stats"))page else "more").performClick()
                    if(page !in listOf("home","stats")) {
                        val label=when(page){"rules"->if(ar)"رسائل البنك للقراءة فقط"else"Read-only bank messages";"backup"->if(ar)"النسخ والاستعادة"else"Backup & restore";"voice"->if(ar)"اليومية الصوتية"else"Voice diary";else->if(ar)"مراجعة المعاملات"else"Review inbox"}
                        ui.onNode(hasText(label) and hasClickAction()).performScrollTo().performClick()
                    }
                    if(page=="backup") {
                        ui.onNodeWithText(if(ar)"النسخ التلقائي والخيارات"else"Automatic backup & options").performScrollTo().performClick()
                        ui.onNode(hasText(if(ar)"تكرار النسخ"else"Backup frequency") and hasClickAction()).performScrollTo().performClick()
                        ui.onNode(hasText(if(ar)"شهري"else"Monthly") and SemanticsMatcher.expectValue(SemanticsProperties.Role,androidx.compose.ui.semantics.Role.RadioButton)).performScrollTo().performClick()
                    }
                    if(page=="voice")ui.onNodeWithText(if(ar)"تخزين الصوت"else"Audio storage").performScrollTo().performClick()
                    ui.waitForIdle()
                    val fields=ui.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().map { it.id }
                    assertEquals("Expanded field coverage $page",mapOf("home" to 1,"stats" to 2,"rules" to 1,"backup" to 4,"voice" to 1,"review" to 2).getValue(page),fields.size)
                    for((index,id)in fields.withIndex()) {
                        val field=ui.onNode(SemanticsMatcher("page field $id"){it.id==id})
                        field.performScrollTo().performTouchInput { click() };field.assertIsFocused()
                        ui.waitUntil(10000){automation.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
                        automation.waitForIdle(500,5000);field.performScrollTo();ui.waitForIdle()
                        var previous="";var observation=""
                        ui.waitUntil(10000) {
                            val node=field.fetchSemanticsNode();val pos=node.positionOnScreen
                            val keyboard=android.graphics.Rect().also { automation.windows.singleOrNull { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.getBoundsInScreen(it) }
                            observation="$page/$ar/$theme/$index: field=$pos/${node.size};visible=${node.boundsInRoot};keyboard=$keyboard"
                            java.io.File(evidenceDir,"page-ime-last.txt").writeText(observation)
                            val fits=node.size.height>0&&!keyboard.isEmpty&&pos.x>=0&&pos.x+node.size.width<=context.resources.displayMetrics.widthPixels+1&&pos.y>=0&&pos.y+node.size.height<=keyboard.top+1&&node.boundsInRoot.width+1>=node.size.width&&node.boundsInRoot.height+1>=node.size.height&&!smallTouch(node.touchBoundsInRoot)
                            val stable=fits&&previous==observation;previous=observation;stable
                        }
                        records.put(org.json.JSONObject().put("page",page).put("arabic",ar).put("theme",theme).put("field",index).put("fontScale",context.resources.configuration.fontScale).put("geometry",observation))
                    }
                    val actionLabel=when(page) {
                        "rules"->if(ar)"تفعيل المصدر"else"Enable sender"
                        "backup"->if(ar)"تفعيل النسخ المجدول"else"Enable scheduled backup"
                        "voice"->if(ar)"حفظ مدة الاحتفاظ بالصوت"else"Save audio retention"
                        "review"->if(ar)"تأكيد المعاملة الفعلية"else"Confirm actual entry"
                        else->null
                    }
                    actionLabel?.let { label->
                        val target=ui.onNode(hasText(label) and hasClickAction()).performScrollTo().assertIsEnabled()
                        automation.waitForIdle(500,5000)
                        ui.waitUntil(10000) {
                            check(Build.VERSION.SDK_INT>=34&&automation.clearCache())
                            val node=target.fetchSemanticsNode();val pos=node.positionOnScreen
                            val keyboard=android.graphics.Rect().also { automation.windows.singleOrNull { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.getBoundsInScreen(it) }
                            val native=automation.windows.filter { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION&&it.isFocused }.mapNotNull {nativeAction(it.root,label)}.singleOrNull()?.let {android.graphics.Rect().also(it::getBoundsInScreen)}
                            native!=null&&!keyboard.isEmpty&&node.size.height>0&&pos.x>=0&&pos.x+node.size.width<=context.resources.displayMetrics.widthPixels+1&&native.left>=0&&native.right<=context.resources.displayMetrics.widthPixels&&pos.y>=0&&pos.y+node.size.height<=keyboard.top+1&&node.boundsInRoot.width+1>=node.size.width&&node.boundsInRoot.height+1>=node.size.height&&!smallTouch(node.touchBoundsInRoot)&&native.top>=0&&native.bottom<=keyboard.top&&native.height()+1>=48*context.resources.displayMetrics.density&&native.width()+1>=48*context.resources.displayMetrics.density
                        }
                        records.put(org.json.JSONObject().put("page",page).put("arabic",ar).put("theme",theme).put("reachableAction",label).put("activated",false))
                    }
                    capture("page-ime-$page-$ar-$theme")
                    assertTrue(automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
                    ui.waitUntil(10000){automation.windows.none { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
                    automation.waitForIdle(500,5000)
                    for(tab in listOf("home","stats","accounts","more"))ui.onNodeWithTag("nav-$tab").assertIsDisplayed().assertIsEnabled()
                }
            }
        }catch(failure:Throwable) {
            runCatching {capture("page-ime-failure");java.io.File(evidenceDir,"page-ime-failure.txt").writeText(ui.onAllNodes(isRoot(),useUnmergedTree=true).printToString(maxDepth=40))}.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }finally {
            runBlocking {repo.db.withTransaction {repo.dao.deleteDocument(candidate);repo.dao.deleteDocument(source)}}
            java.io.File(evidenceDir,"page-ime.json").writeText(records.toString(2))
        }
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
            val node=target.fetchSemanticsNode()
            val categoryItem=generateSequence(node){it.parent}.mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }
                .firstOrNull { it.startsWith("category-row-") }
            if(categoryItem!=null) {
                // Lazy prefetch nodes have semantics before their row is placed.
                val index=ui.onNodeWithTag("category-list").fetchSemanticsNode()
                    .config[SemanticsProperties.IndexForKey](categoryItem.removePrefix("category-row-"))
                check(index>=0)
                ui.onNodeWithTag("category-list").performScrollToIndex(index)
                target.performScrollTo()
            }
            if((node.boundsInRoot.isEmpty||node.boundsInRoot.width+1<node.size.width||node.boundsInRoot.height+1<node.size.height)&&
                generateSequence(node.parent){it.parent}.any { it.config.contains(SemanticsActions.ScrollBy) })target.performScrollTo()
            return target.assertIsDisplayed()
        }
        fun inspect(page: String) {
            ui.waitForIdle()
            capture("layout-"+page.lowercase().replace(Regex("[^a-z0-9]+"),"-"))
            try {
            for (node in ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()) {
                val layouts = mutableListOf<TextLayoutResult>()
                val shown=reveal(node.id,true)
                shown.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                val settled=shown.fetchSemanticsNode()
                val ancestors=generateSequence(settled.parent){it.parent}.toList()
                val viewport=ancestors.firstOrNull { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }?.boundsInRoot?.height?:Float.MAX_VALUE
                val horizontalViewport=ancestors.firstOrNull { it.config.contains(SemanticsProperties.HorizontalScrollAxisRange) }?.boundsInRoot?.width?:Float.MAX_VALUE
                check(layouts.isNotEmpty())
                for (raw in layouts) {
                    assertEquals("Text must retain the real system font scale",context.resources.configuration.fontScale,raw.layoutInput.density.fontScale,0.001f)
                    val layout=measuredLayout(raw,node.config.contains(SemanticsProperties.EditableText))
                    val clippedContainer=(layout.size.height<=viewport+1&&layout.size.height>settled.boundsInRoot.height+1)||
                        (layout.size.width<=horizontalViewport+1&&layout.size.width>settled.boundsInRoot.width+1)
                    val clipped = clippedText(layout,clippedContainer)
                    rows.put(org.json.JSONObject().put("page", page).put("text", layout.layoutInput.text.text)
                        .put("clippedWidthOrEllipsis", clipped).put("overflowHeight", layout.didOverflowHeight)
                        .put("clippedContainer",clippedContainer).put("visibleBounds",settled.boundsInRoot.toString()).put("scrollViewportHeight",viewport)
                        .put("lines", org.json.JSONArray((0 until layout.lineCount).map { line ->
                            org.json.JSONObject().put("left", layout.getLineLeft(line)).put("right", layout.getLineRight(line))
                                .put("bottom", layout.getLineBottom(line)).put("ellipsized", layout.isLineEllipsized(line))
                        }))
                        .put("width", layout.size.width).put("height", layout.size.height).put("fontScale", context.resources.configuration.fontScale).put("appliedFontScale",raw.layoutInput.density.fontScale))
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
                if (smallTouch(touch)) {
                    failures += "$page: undersized target ${node.config} (${touch.width} x ${touch.height}; minimum $min)"
                    capture("target-$page-${node.id}".lowercase().replace(Regex("[^a-z0-9]+"),"-"))
                }
            }
            }catch(failure:Throwable) {
                runCatching {
                    java.io.File(evidenceDir,"layout-failure-${page.lowercase().replace(Regex("[^a-z0-9]+"),"-")}.txt").writeText(ui.onAllNodes(isRoot(),useUnmergedTree=true).printToString(maxDepth=40))
                    capture("layout-failure-"+page.lowercase().replace(Regex("[^a-z0-9]+"),"-"))
                }.exceptionOrNull()?.let(failure::addSuppressed)
                throw failure
            }finally { java.io.File(evidenceDir,"page-layout.json").writeText(rows.toString(2)) }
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
    @Test fun headerEditorCancelRestoresInputFocusAfterIme() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val automation=instrumentation.uiAutomation
        val records=org.json.JSONArray()
        fun tabTo(target:SemanticsMatcher) {
            var moves=0
            while(ui.onAllNodes(target and isFocused()).fetchSemanticsNodes().isEmpty()&&moves++<100) {
                instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_TAB);ui.waitForIdle()
            }
            ui.onNode(target and isFocused()).assertIsDisplayed()
        }
        try {
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(ar,theme)
            val record=org.json.JSONObject().put("arabic",ar).put("theme",theme).put("scope","Ordinary OS keyboard source/Cancel; semantics IME setup; not reader focus")
            records.put(record)
            val source=hasContentDescription(if(ar)"إضافة معاملة"else"Add entry") and hasClickAction()
            ui.onNodeWithTag("nav-home").performClick()
            tabTo(source)
            record.put("beforeId",ui.onNode(source).fetchSemanticsNode().id)
            instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_ENTER);ui.waitForIdle()
            val root=ui.onNode(isRoot() and hasAnyDescendant(hasText(if(ar)"إضافة معاملة"else"Add transaction") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)),useUnmergedTree=true).fetchSemanticsNode().id
            val activeRoot=SemanticsMatcher("opened entry dialog"){node->generateSequence(node.parent){it.parent}.any {it.id==root}}
            val editable=hasSetTextAction() and activeRoot
            tabTo(editable)
            ui.onNode(editable and isFocused()).performSemanticsAction(SemanticsActions.OnClick){it()}
            ui.waitUntil(10000){automation.windows.any {it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD}}
            automation.waitForIdle(500,5000)
            record.put("duringImeId",ui.onAllNodes(source).fetchSemanticsNodes().singleOrNull()?.id?:org.json.JSONObject.NULL)
            capture("header-opener-ime-$ar-$theme")
            val cancel=hasText(if(ar)"إلغاء"else"Cancel") and hasClickAction() and activeRoot
            tabTo(cancel)
            instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_ENTER);ui.waitForIdle()
            ui.waitUntil(10000){automation.windows.none {it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD}}
            automation.waitForIdle(500,5000)
            check(Build.VERSION.SDK_INT>=34&&automation.clearCache())
            ui.waitUntil(10000){automation.windows.any {it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION&&it.isFocused&&it.title?.toString()=="SaldoVault"}}
            val returned=ui.onNode(source).assertIsDisplayed().assertIsEnabled().fetchSemanticsNode()
            record.put("afterId",returned.id).put("inputFocused",returned.config.getOrNull(SemanticsProperties.Focused)==true)
            capture("header-opener-return-$ar-$theme")
            ui.onNode(source).assertIsFocused()
            }
        }catch(failure:Throwable) {
            runCatching {capture("header-opener-failure")}.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }finally {java.io.File(evidenceDir,"header-opener.json").writeText(records.toString(2))}
    }


    @Test fun customChartTonesContrastWithTheirActualPaintedBackground() {
        val fixture=runBlocking { repo.snapshot() }
        check(fixture.entries.map { it.idempotencyKey }.toSet()==setOf("opening:survey-egp","opening:survey-eur","survey-lunch-v1"))
        val positive=fixture.categoryRows().map { category->
            val ids=fixture.accounts.filter { it.id=="${category.id}:${it.currency}" }.map { it.id }.toSet()
            category.id to report(fixture,fixture.entries.map { it.copy(postings=it.postings.filter { posting->posting.accountId in ids }) },"EXPENSE",com.saldovault.core.Currency.EGP).first
        }.filter { it.second>0 }
        check(positive==listOf("food" to 3500L)) { "Arc sample requires exactly one positive food slice: $positive" }
        val lunch=fixture.entries.single { it.idempotencyKey=="survey-lunch-v1" }.occurredAt.atZone(fixture.homeZone()).toLocalDate()
        check(java.time.YearMonth.from(lunch)==java.time.YearMonth.now(fixture.homeZone())&&lunch<=java.time.LocalDate.now(fixture.homeZone()))
        val original=runBlocking { requireNotNull(repo.dao.document("food")) }
        java.io.File(evidenceDir,"category-preimage.json").writeText(org.json.JSONObject()
            .put("id",original.id).put("kind",original.kind).put("payload",original.payload).put("updatedAt",original.updatedAt).toString(2))
        val records=org.json.JSONArray()
        val failures=mutableListOf<String>()
        try {
            for(ar in listOf(false,true))for(theme in listOf("light","dark"))for(raw in listOf("#FFFFFF","#000000")) {
                mode(ar,theme)
                runBlocking { repo.dao.document(original.copy(payload=org.json.JSONObject(original.payload).put("accent",raw).toString())) }
                ui.waitUntil(30000) {
                    var ready=false
                    scenario.onActivity { ready=androidx.lifecycle.ViewModelProvider(it)[VaultModel::class.java].state.value?.categoryRows()?.first { it.id=="food" }?.accent==raw }
                    ready
                }
                for(surface in listOf("monthly","reports")) {
                    ui.onNodeWithTag(if(surface=="monthly")"nav-home"else"nav-stats").performClick()
                    if(surface=="monthly")ui.onNode(hasText(if(ar)"شهري"else"Monthly") and hasClickAction()).performScrollTo().performClick()
                    val chart=ui.onNodeWithTag("category-chart-$surface")
                    chart.performScrollTo().assertIsDisplayed()
                    val chartNode=chart.fetchSemanticsNode()
                    val bounds=androidx.compose.ui.geometry.Rect(chartNode.positionOnScreen,androidx.compose.ui.geometry.Size(chartNode.size.width.toFloat(),chartNode.size.height.toFloat()))
                    val bitmap=ui.stableNativeScreenshot(InstrumentationRegistry.getInstrumentation().uiAutomation)
                    val cx=bounds.center.x.toInt();val cy=bounds.center.y.toInt()
                    val stroke=if(surface=="monthly")36f else 32f
                    val radius=(minOf(bounds.width,bounds.height)-stroke)/2f
                    val background=bitmap.getPixel(cx,cy)
                    val mark=bitmap.getPixel((cx+radius).toInt(),cy)
                    val contrast=com.saldovault.core.ChartColors.contrast(mark,background)
                    val row=org.json.JSONObject().put("arabic",ar).put("theme",theme).put("rawAccent",raw).put("surface",surface)
                        .put("background",String.format("#%08X",background)).put("mark",String.format("#%08X",mark)).put("contrast",contrast).put("bounds",bounds.toString())
                    records.put(row)
                    try {
                        val target=java.io.File(evidenceDir,"chart-$surface-$ar-$theme-${raw.drop(1)}.png")
                        check(!target.exists());target.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) }
                    }finally { bitmap.recycle() }
                    val expected=vaultColorScheme(theme=="dark").background
                    val expectedArgb=expected.toArgb()
                    assertEquals("The chart hole is not the app background: $row",expectedArgb,background)
                    assertEquals("Presentation changed the saved custom color",raw,runBlocking { org.json.JSONObject(requireNotNull(repo.dao.document("food")).payload).getString("accent") })
                    if(contrast<3.0)failures.add(row.toString())
                    ui.onNodeWithText(org.json.JSONObject(original.payload).getString(if(ar)"ar"else"en")).performScrollTo().assertIsDisplayed()
                    assertTrue("Missing textual chart amount",ui.onAllNodesWithText(money(3500,com.saldovault.core.Currency.EGP)).fetchSemanticsNodes().isNotEmpty())
                }
            }
        }finally {
            runBlocking { repo.dao.document(original) }
            java.io.File(evidenceDir,"chart-contrast.json").writeText(records.toString(2))
        }
        assertTrue("Chart contrast below 3:1: $failures",failures.isEmpty())
        assertEquals(16,records.length())
    }

    @Test fun systemThemeRetainsEditorDraftAndExpandedChoice() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val automation=instrumentation.uiAutomation
        fun shell(command:String)=android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }
        val initialNight=shell("cmd uimode night")
        check(initialNight=="Night mode: no") { "Requires authoritative original system night mode: $initialNight" }
        val records=org.json.JSONArray()
        fun switch(dark:Boolean) {
            shell("cmd uimode night "+if(dark)"yes"else"no")
            assertEquals("Requested system night mode",if(dark)"Night mode: yes"else"Night mode: no",shell("cmd uimode night"))
            ui.waitUntil(30000) {
                var ready=false
                scenario.onActivity { activity->
                    val night=activity.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
                    ready=night==if(dark)android.content.res.Configuration.UI_MODE_NIGHT_YES else android.content.res.Configuration.UI_MODE_NIGHT_NO
                }
                ready
            }
            ui.waitForIdle()
        }
        try {
            for(ar in listOf(false,true)) {
                switch(false);mode(ar,"system")
                ui.onNodeWithTag("nav-accounts").performClick()
                ui.onNodeWithText(if(ar)"إضافة حساب"else"Add account").performScrollTo().performClick()
                val name=hasText(if(ar)"اسم الحساب"else"Account name") and hasSetTextAction()
                val draft=if(ar)"مسودة المظهر ١٢٣"else"Theme draft 123"
                ui.onNode(name).performTextReplacement(draft)
                ui.onNode(name).performClick()
                ui.waitUntil(10000) { automation.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD } }
                capture("system-light-editor-$ar")
                switch(true)
                ui.waitUntil(30000) { ui.onAllNodes(name).fetchSemanticsNodes().size==1 }
                ui.onNode(name).assertTextContains(draft)
                ui.onNode(name).performClick()
                ui.waitUntil(10000) { automation.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD } }
                val fieldNode=ui.onNode(name).fetchSemanticsNode()
                val field=androidx.compose.ui.geometry.Rect(fieldNode.positionOnScreen,androidx.compose.ui.geometry.Size(fieldNode.size.width.toFloat(),fieldNode.size.height.toFloat()))
                val keyboard=android.graphics.Rect().also { rect->requireNotNull(automation.windows.firstOrNull { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }).getBoundsInScreen(rect) }
                assertTrue("Theme editor field beneath keyboard: $field/$keyboard",field.bottom<=keyboard.top)
                for(label in listOf(if(ar)"حفظ"else"Save",if(ar)"إلغاء"else"Cancel")) {
                    check(Build.VERSION.SDK_INT>=34&&automation.clearCache())
                    val node=requireNotNull(nativeAction(automation.rootInActiveWindow,label))
                    val rect=android.graphics.Rect().also(node::getBoundsInScreen)
                    assertTrue("Theme editor action beneath keyboard: $label/$rect/$keyboard",rect.bottom<=keyboard.top)
                    val minimum=48*context.resources.displayMetrics.density
                    assertTrue("Small native theme action: $label/$rect",rect.width()+1>=minimum&&rect.height()+1>=minimum)
                }
                capture("system-dark-editor-$ar")
                instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                ui.waitUntil(10000) { automation.windows.none { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD } }
                val currency=if(ar)"العملة"else"Currency"
                ui.onNode(hasText(currency) and hasClickAction()).performScrollTo().performClick()
                val radio=SemanticsMatcher.expectValue(SemanticsProperties.Role,androidx.compose.ui.semantics.Role.RadioButton)
                ui.onNode(hasText("EGP") and radio).assertIsSelected()
                capture("system-dark-expanded-$ar")
                switch(false)
                ui.waitUntil(30000) { ui.onAllNodesWithTag("nav-accounts").fetchSemanticsNodes().isNotEmpty() }
                capture("system-light-after-switch-$ar")
                ui.onNode(hasText(currency) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertIsDisplayed()
                ui.onNode(hasText("EGP") and radio).assertIsSelected()
                capture("system-light-expanded-$ar")
                ui.onNodeWithText(if(ar)"إغلاق"else"Close").performClick()
                ui.onNode(name).assertTextContains(draft)
                ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
                for(dark in listOf(true,false)) {
                    switch(dark)
                    var appearance=0
                    scenario.onActivity { appearance=it.window.insetsController!!.systemBarsAppearance }
                    val lightBars=android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                    assertEquals("System bar icon contrast",if(dark)0 else lightBars,appearance and lightBars)
                    ui.onNodeWithTag("nav-stats").performClick()
                    val chart=ui.onNodeWithTag("category-chart-reports")
                    chart.performScrollTo().assertIsDisplayed()
                    val chartNode=chart.fetchSemanticsNode()
                    val bounds=androidx.compose.ui.geometry.Rect(chartNode.positionOnScreen,androidx.compose.ui.geometry.Size(chartNode.size.width.toFloat(),chartNode.size.height.toFloat()))
                    val bitmap=ui.stableNativeScreenshot(automation)
                    val cx=bounds.center.x.toInt();val cy=bounds.center.y.toInt()
                    val radius=(minOf(bounds.width,bounds.height)-32f)/2f
                    val background=bitmap.getPixel(cx,cy)
                    val contrast=com.saldovault.core.ChartColors.contrast(bitmap.getPixel((cx+radius).toInt(),cy),background)
                    bitmap.recycle()
                    assertEquals("System-theme chart background",vaultColorScheme(dark).background.toArgb(),background)
                    assertTrue("System-theme chart contrast $contrast",contrast>=3.0)
                    capture("system-chart-$ar-$dark")
                    records.put(org.json.JSONObject().put("arabic",ar).put("dark",dark).put("barAppearance",appearance).put("draftRetained",true).put("expandedChoiceRetained",true).put("chartContrast",contrast))
                }
            }
        }finally {
            try { switch(false) }finally {
                val restoredNight=shell("cmd uimode night")
                java.io.File(evidenceDir,"system-theme.json").writeText(org.json.JSONObject().put("originalNight",initialNight).put("restoredNight",restoredNight).put("observations",records).toString(2))
                assertEquals("System night mode restoration",initialNight,restoredNight)
            }
        }
        assertEquals(4,records.length())
    }


    @Test fun focusedControlTextHasReadableContrast() = inspectKeyboardControlStates(false)

    @Test fun keyboardFocusHasGeometricChoiceAndEditorActionCues() = inspectKeyboardControlStates(true)

    private fun focusByTab(target:SemanticsMatcher) {
        var moves=0
        while(ui.onAllNodes(target and isFocused()).fetchSemanticsNodes().isEmpty()&&moves++<100) {
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_TAB);ui.waitForIdle()
        }
        ui.onNode(target and isFocused()).assertIsDisplayed()
    }

    private fun inspectKeyboardControlStates(requireFocusCue:Boolean) {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val records=org.json.JSONArray();val failures=mutableListOf<String>()
        try {
            for(ar in listOf(false,true))for(dark in listOf(false,true)) {
                mode(ar,if(dark)"dark"else"light")
                ui.onNodeWithTag("nav-accounts").performClick()
                ui.onNodeWithText(if(ar)"إضافة حساب"else"Add account").performScrollTo().performClick()
                for((kind,label)in listOf("choice" to if(ar)"العملة"else"Currency","save" to if(ar)"حفظ"else"Save","cancel" to if(ar)"إلغاء"else"Cancel")) {
                    val matcher=hasText(label) and hasClickAction()
                    val target=ui.onNode(matcher)
                    if(generateSequence(target.fetchSemanticsNode().parent){it.parent}.any { it.config.contains(SemanticsActions.ScrollBy) })target.performScrollTo()
                    val other=hasText(if(kind=="cancel")if(ar)"حفظ"else"Save"else if(ar)"إلغاء"else"Cancel") and hasClickAction()
                    focusByTab(other)
                    target.assertIsNotFocused()
                    capture("focus-before-$kind-$ar-$dark")
                    val tone=when(kind){"save"->vaultColorScheme(dark).onPrimary;"cancel"->vaultColorScheme(dark).primary;else->vaultColorScheme(dark).onSurface}
                    val textLayouts=mutableListOf<TextLayoutResult>()
                    if(kind!="choice")target.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(textLayouts)}
                    val foreground=if(kind=="choice")tone else textLayouts.single().layoutInput.style.color
                    check(foreground!=androidx.compose.ui.graphics.Color.Unspecified)
                    val expected=foreground.toArgb()
                    val beforeNode=target.fetchSemanticsNode()
                    val beforeBounds=androidx.compose.ui.geometry.Rect(beforeNode.positionOnScreen,androidx.compose.ui.geometry.Size(beforeNode.size.width.toFloat(),beforeNode.size.height.toFloat()))
                    val beforeImage=requireNotNull(android.graphics.BitmapFactory.decodeFile(java.io.File(evidenceDir,"focus-before-$kind-$ar-$dark-${context.resources.configuration.fontScale}.png").path))
                    val beforeBackground=beforeImage.getPixel(beforeBounds.left.toInt()+(8*context.resources.displayMetrics.density).toInt(),beforeBounds.center.y.toInt())
                    val beforePixels=try { (1..3).sumOf { dx->(-5..5).count { dy->beforeImage.getPixel(beforeBounds.left.toInt()+dx,beforeBounds.center.y.toInt()+dy)==expected } } }finally { beforeImage.recycle() }
                    focusByTab(matcher)
                    val bitmap=ui.stableNativeScreenshot(instrumentation.uiAutomation)
                    ui.waitForIdle()
                    val focusedNode=target.fetchSemanticsNode()
                    val bounds=androidx.compose.ui.geometry.Rect(focusedNode.positionOnScreen,androidx.compose.ui.geometry.Size(focusedNode.size.width.toFloat(),focusedNode.size.height.toFloat()))
                    val y=bounds.center.y.toInt()
                    val pixels=(1..3).sumOf { dx->(-5..5).count { dy->bitmap.getPixel(bounds.left.toInt()+dx,y+dy)==expected } }
                    val background=bitmap.getPixel(bounds.left.toInt()+(8*context.resources.displayMetrics.density).toInt(),y)
                    val beforeContrast=com.saldovault.core.ChartColors.contrast(expected,beforeBackground)
                    val focusedContrast=com.saldovault.core.ChartColors.contrast(expected,background)
                    val row=org.json.JSONObject().put("foreground",String.format("#%08X",expected)).put("beforeBackground",String.format("#%08X",beforeBackground)).put("focusedBackground",String.format("#%08X",background)).put("beforeContrast",beforeContrast).put("focusedContrast",focusedContrast).put("arabic",ar).put("dark",dark).put("kind",kind).put("bounds",bounds.toString()).put("beforeBorderPixels",beforePixels).put("expectedBorderPixels",pixels).put("beforeBounds",beforeBounds.toString())
                    records.put(row)
                    try {
                        val output=java.io.File(evidenceDir,"focus-after-$kind-$ar-$dark.png")
                        check(!output.exists());output.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) }
                    }finally { bitmap.recycle() }
                    if(beforeContrast<4.5||focusedContrast<4.5||(kind=="choice"&&(com.saldovault.core.ChartColors.contrast(vaultColorScheme(dark).onSurfaceVariant.toArgb(),beforeBackground)<4.5||com.saldovault.core.ChartColors.contrast(vaultColorScheme(dark).onSurfaceVariant.toArgb(),background)<4.5))||(requireFocusCue&&(beforePixels>=10||pixels<10)))failures.add(row.toString())
                }
                instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_ENTER)
                ui.waitUntil(10000) { ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
            }
        }finally { java.io.File(evidenceDir,"focus-cues.json").writeText(records.toString(2)) }
        assertTrue("Unreadable control text or missing requested geometric keyboard-focus cues: $failures",failures.isEmpty())
        assertEquals(12,records.length())
    }


    @Test fun unavailableActionsHaveVisibleReasonsAndRejectTouch() {
        val original=runBlocking { repo.snapshot() }
        val one=original.userAccounts().first().id
        val fixture=original.copy(accounts=original.accounts.filter { it.id==one||it.type !in listOf("ASSET","LIABILITY") })
        check(fixture.userAccounts().size==1)
        val records=org.json.JSONArray()
        var invoked=0
        try {
            for(ar in listOf(false,true))for(dark in listOf(false,true)) {
                scenario.onActivity { activity->activity.setContent {
                    CompositionLocalProvider(LocalArabic provides ar,LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                        MaterialTheme(colorScheme=vaultColorScheme(dark),typography=compactTypography(ar)) {
                            Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
                                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(16.dp)) {
                                    AccountsPage(fixture,onAdd={},onRates={},onTransfer={invoked++})
                                }
                            }
                        }
                    }
                } }
                val transfer=ui.onNodeWithText(if(ar)"تحويل بين الحسابات"else"Transfer between accounts")
                transfer.performScrollTo().assertIsNotEnabled().performTouchInput { click() }
                assertEquals("Disabled transfer accepted touch",0,invoked)
                val reason=if(ar)"يتطلب التحويل حسابين على الأقل."else"Transfers need at least two accounts."
                val explanation=ui.onNodeWithText(reason).performScrollTo().assertIsDisplayed()
                val layouts=mutableListOf<TextLayoutResult>()
                explanation.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                assertTrue("Unavailable reason clipped",layouts.isNotEmpty()&&layouts.none { clippedText(measuredLayout(it,false),false) })
                assertTrue("Reason does not use the actual system font scale",layouts.all { kotlin.math.abs(it.layoutInput.density.fontScale-context.resources.configuration.fontScale)<0.001f })
                capture("unavailable-transfer-$ar-$dark")
                scenario.onActivity { activity->activity.setContent {
                    CompositionLocalProvider(LocalArabic provides ar,LocalBusy provides true,LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                        MaterialTheme(colorScheme=vaultColorScheme(dark),typography=compactTypography(ar)) {
                            Editor(if(ar)"مسودة"else"Draft",onClose={},onSave={invoked++}) { Field(if(ar)"الاسم"else"Name","Read-only fixture",{}) }
                        }
                    }
                } }
                val busy=ui.onNodeWithText(if(ar)"جارٍ العمل…"else"Working…").assertIsNotEnabled()
                val busyLayouts=mutableListOf<TextLayoutResult>()
                busy.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(busyLayouts)}
                assertTrue("Busy label clipped",busyLayouts.isNotEmpty()&&busyLayouts.none { clippedText(measuredLayout(it,false),false) })
                busy.performTouchInput { click() }
                ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").assertIsEnabled()
                assertEquals("Busy save accepted touch",0,invoked)
                capture("unavailable-save-$ar-$dark")
                records.put(org.json.JSONObject().put("arabic",ar).put("dark",dark).put("transferReasonVisible",true).put("busySaveLabelVisible",true).put("disabledActivations",invoked).put("scope","Copied one-account state and busy shared Editor; no financial writes"))
            }
        }finally { java.io.File(evidenceDir,"unavailable-actions.json").writeText(records.toString(2)) }
        assertEquals(4,records.length())
    }


    @Test fun disabledTextActionsRemainReadableAndRejectTouch() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val records=org.json.JSONArray();var activations=0
        try {
            for(ar in listOf(false,true))for(dark in listOf(false,true)) {
                val label=if(ar)"إجراء نصي غير متاح"else"Unavailable text action"
                scenario.onActivity { activity->activity.setContent {
                    CompositionLocalProvider(LocalArabic provides ar,LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                        MaterialTheme(colorScheme=vaultColorScheme(dark),typography=compactTypography(ar)) {
                            Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.surface) {
                                Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
                                    val readable=readableTextButtonColors()
                                    val defaults=androidx.compose.material3.ButtonDefaults.textButtonColors()
                                    assertEquals("Enabled text color must stay unchanged",defaults.contentColor,readable.contentColor)
                                    assertEquals("Enabled container must stay unchanged",defaults.containerColor,readable.containerColor)
                                    androidx.compose.material3.TextButton(colors=readable,enabled=false,onClick={activations++}) { Text(label) }
                                }
                            }
                        }
                    }
                } }
                val action=ui.onNodeWithText(label).assertIsDisplayed().assertIsNotEnabled()
                val layouts=mutableListOf<TextLayoutResult>()
                action.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                val layout=layouts.single()
                assertFalse("Disabled text action clipped",clippedText(measuredLayout(layout,false),false))
                assertEquals(context.resources.configuration.fontScale,layout.layoutInput.density.fontScale,.001f)
                val foreground=layout.layoutInput.style.color
                assertEquals("Disabled text must retain full readable opacity",1f,foreground.alpha,.001f)
                val bitmap=ui.stableNativeScreenshot(instrumentation.uiAutomation)
                ui.waitForIdle()
                val node=action.fetchSemanticsNode()
                val bounds=androidx.compose.ui.geometry.Rect(node.positionOnScreen,androidx.compose.ui.geometry.Size(node.size.width.toFloat(),node.size.height.toFloat()))
                val background=bitmap.getPixel((bounds.left+4*context.resources.displayMetrics.density).toInt(),bounds.center.y.toInt())
                val contrast=com.saldovault.core.ChartColors.contrast(foreground.toArgb(),background)
                try {
                    val target=java.io.File(evidenceDir,"disabled-text-$ar-$dark.png")
                    check(!target.exists());target.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) }
                }finally { bitmap.recycle() }
                assertEquals(vaultColorScheme(dark).surface.toArgb(),background)
                assertTrue("Disabled text contrast $contrast",contrast>=4.5)
                action.performTouchInput { click() }
                assertEquals("Disabled text action activated",0,activations)
                records.put(org.json.JSONObject().put("arabic",ar).put("dark",dark).put("fontScale",layout.layoutInput.density.fontScale)
                    .put("foreground",String.format("#%08X",foreground.toArgb())).put("background",String.format("#%08X",background)).put("contrast",contrast).put("activations",activations)
                    .put("scope","Shared readable TextButton family; three existing callers change only their disabled foreground"))
            }
        }finally { java.io.File(evidenceDir,"disabled-text-actions.json").writeText(records.toString(2)) }
        assertEquals(4,records.length())
    }


    @Test fun expandedChoiceCloseRetainsReadableKeyboardFocus() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val records=org.json.JSONArray();val failures=mutableListOf<String>()
        try {
            for(ar in listOf(false,true))for(dark in listOf(false,true)) {
                mode(ar,if(dark)"dark"else"light")
                ui.onNodeWithTag("nav-accounts").performClick()
                ui.onNodeWithText(if(ar)"إضافة حساب"else"Add account").performScrollTo().performClick()
                ui.onNode(hasText(if(ar)"العملة"else"Currency")and hasClickAction()).performScrollTo().performClick()
                val matcher=hasText(if(ar)"إغلاق"else"Close")and hasClickAction()
                var moves=0
                while(ui.onAllNodes(matcher and isFocused()).fetchSemanticsNodes().isEmpty()&&moves++<80) {
                    instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_TAB);ui.waitForIdle()
                }
                val action=ui.onNode(matcher and isFocused()).assertIsDisplayed()
                val bitmap=ui.stableNativeScreenshot(instrumentation.uiAutomation);ui.waitForIdle()
                val node=action.fetchSemanticsNode()
                val bounds=androidx.compose.ui.geometry.Rect(node.positionOnScreen,androidx.compose.ui.geometry.Size(node.size.width.toFloat(),node.size.height.toFloat()))
                val layouts=mutableListOf<TextLayoutResult>();action.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                val foreground=layouts.single().layoutInput.style.color.toArgb()
                val background=bitmap.getPixel((bounds.left+8*context.resources.displayMetrics.density).toInt(),bounds.center.y.toInt())
                val contrast=com.saldovault.core.ChartColors.contrast(foreground,background)
                val row=org.json.JSONObject().put("arabic",ar).put("dark",dark).put("foreground",String.format("#%08X",foreground)).put("background",String.format("#%08X",background)).put("contrast",contrast)
                records.put(row)
                try {
                    val target=java.io.File(evidenceDir,"focused-choice-close-$ar-$dark.png")
                    check(!target.exists());target.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) }
                }finally { bitmap.recycle() }
                if(contrast<4.5)failures.add(row.toString())
                instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_ENTER);ui.waitForIdle()
                ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
            }
        }finally { java.io.File(evidenceDir,"focused-choice-close.json").writeText(records.toString(2)) }
        assertTrue("Focused expanded-choice Close contrast: $failures",failures.isEmpty())
        assertEquals(4,records.length())
    }

}
