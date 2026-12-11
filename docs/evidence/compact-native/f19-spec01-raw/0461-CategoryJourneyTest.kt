package com.saldovault.app

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.withTransaction
import androidx.compose.ui.semantics.SemanticsProperties
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TestName
import java.io.File
import java.util.UUID

internal fun SemanticsNodeInteraction.revealCategoryControl():SemanticsNodeInteraction {
    val target=fetchSemanticsNode()
    if(isDisplayed()&&target.boundsInRoot.width+1>=target.size.width&&target.boundsInRoot.height+1>=target.size.height) {
        assertIsDisplayed()
        return this
    }
    var ancestor=target.parent
    while(ancestor!=null&&!ancestor.config.contains(SemanticsProperties.VerticalScrollAxisRange))ancestor=ancestor.parent
    val viewport=requireNotNull(ancestor) { "No vertical scroll container" }.boundsInRoot.height
    assertTrue("Scroll viewport is empty",viewport>0)
    assertTrue("Control cannot fit the scroll viewport: ${target.size.height}/$viewport",target.size.height<=viewport+1)
    return performScrollTo().assertIsDisplayed()
}

/** Dedicated synthetic emulator only; every journey restores its complete starting wallet. */
class CategoryJourneyTest {
    @get:Rule val ui=createEmptyComposeRule()
    @get:Rule val testName=TestName()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<MainActivity>
    private lateinit var before:VaultState
    private lateinit var fingerprint:String
    private lateinit var postingPreimage:List<PostingRow>
    private val prefix="f14-${UUID.randomUUID()}"
    private fun findNative(node:android.view.accessibility.AccessibilityNodeInfo?,predicate:(android.view.accessibility.AccessibilityNodeInfo)->Boolean):android.view.accessibility.AccessibilityNodeInfo? {
        if(node==null)return null
        if(predicate(node))return node
        for(i in 0 until node.childCount)findNative(node.getChild(i),predicate)?.let { return it }
        return null
    }
    private fun search():SemanticsNodeInteraction {
        ui.onNodeWithTag("category-list").performScrollToIndex(1)
        return ui.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("category-search")))
    }
    private fun categoryRow(id:String):SemanticsNodeInteraction {
        val list=ui.onNodeWithTag("category-list")
        assertTrue("Category list has no viewport",list.fetchSemanticsNode().size.height>0)
        list.performScrollToKey(id)
        return ui.onNodeWithTag("category-row-$id")
    }
    private fun finishSearch() {
        search().performImeAction()
        ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
        ui.waitForIdle()
    }
    private fun evidenceFolder():File {
        val run=InstrumentationRegistry.getArguments().getString("evaluationLabel")?:"category"
        require(Regex("[a-z0-9-]{1,24}").matches(run))
        return File(context.filesDir,"qa-f14/$run/${testName.methodName}/${context.resources.configuration.fontScale}").apply { mkdirs() }
    }
    private fun capture(label:String) {
        val folder=evidenceFolder()
        val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        File(folder,"$label.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) };image.recycle()
    }
    private fun keepFailure(action:()->Unit) {
        try { action() }catch(failure:Throwable) {
            runCatching { File(evidenceFolder(),"failure-cause.txt").writeText(failure.stackTraceToString()) }.exceptionOrNull()?.let(failure::addSuppressed)
            runCatching {
                File(evidenceFolder(),"failure-owned-categories.json").writeText(org.json.JSONArray(runBlocking { repo.snapshot().categoryRows() }.filter { it.id.startsWith(prefix)||it.english.startsWith(prefix) }.map { org.json.JSONObject().put("id",it.id).put("english",it.english).put("arabic",it.arabic).put("icon",it.icon) }).toString(2))
                val image=instrumentation.uiAutomation.takeScreenshot()
                image?.let { bitmap->try { File(evidenceFolder(),"failure-raw.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) } }finally { bitmap.recycle() } }
                if(failure !is java.util.concurrent.TimeoutException)File(evidenceFolder(),"failure-semantics.txt").writeText(ui.onAllNodes(isRoot(),useUnmergedTree=true).printToString())
                File(evidenceFolder(),"failure-windows.json").writeText(org.json.JSONArray(instrumentation.uiAutomation.windows.map {
                    org.json.JSONObject().put("type",it.type).put("active",it.isActive).put("focused",it.isFocused).put("package",it.root?.packageName)
                }).toString(2))
            }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }
    }
    @Before fun setup()=runBlocking {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
        check(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val owned=InstrumentationRegistry.getArguments().getString("f14OwnedAvd")
        check(owned in setOf("SaldoVault_Categories_API36","SaldoVault_Accessibility_API36","SaldoVault_CompactEntry_API36"))
        val actual=android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("getprop ro.boot.qemu.avd_name")).bufferedReader().use { it.readText().trim() }
        check(actual==owned) { "Category audit device identity mismatch" }
        kotlinx.coroutines.withTimeout(20000) { (context.applicationContext as VaultApp).scope.coroutineContext[kotlinx.coroutines.Job]!!.children.toList().forEach { it.join() } }
        instrumentation.uiAutomation.serviceInfo=instrumentation.uiAutomation.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        if(owned=="SaldoVault_CompactEntry_API36")check(repo.fingerprint()=="09d83781d4e1f6adbee8f4099d2ab38f10b44848034a791e75dc1f2a7bb37a4d")
        repo.seed();before=repo.snapshot();fingerprint=repo.fingerprint()
        postingPreimage=repo.dao.entries().flatMap { it.postings }.sortedBy { it.id }
        val run=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
        require(Regex("[a-z0-9-]{1,24}").matches(run))
        val checkpoint=File(context.filesDir,"qa-f14/$run/${testName.methodName}/baseline.json")
        check(!checkpoint.exists());check(checkpoint.parentFile!!.mkdirs())
        val original=org.json.JSONObject().put("ownerPrefix",prefix).put("fingerprint",fingerprint).put("rawPostings",postingJson(postingPreimage)).put("documents",org.json.JSONArray(before.documents.map {
            org.json.JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt)
        })).put("financialPreimage",org.json.JSONObject(String(repo.exportJson(),Charsets.UTF_8)).let { org.json.JSONObject().put("accounts",it.getJSONArray("accounts")).put("entries",it.getJSONArray("entries")) }).toString()
        java.io.FileOutputStream(checkpoint).use { it.write(original.toByteArray(Charsets.UTF_8));it.fd.sync() }
        check(checkpoint.readText(Charsets.UTF_8)==original)
        repo.setting("appLock","false");repo.setting("privacyScreen","false")
        scenario=ActivityScenario.launch(MainActivity::class.java)
    }
    @After fun cleanup()=runBlocking {
        if(!::before.isInitialized||!::fingerprint.isInitialized) {
            if(::scenario.isInitialized)scenario.close()
            return@runBlocking
        }
        val cleanup=runCatching {
            try { repo.db.withTransaction {
            val current=repo.snapshot()
            assertEquals("Category journey changed raw posting rows",postingPreimage,repo.dao.entries().flatMap { it.postings }.sortedBy { it.id })
            assertEquals("Category journey changed journals",before.entries,current.entries)
            before.accounts.forEach { row->assertEquals(row,current.accounts.single { it.id==row.id }) }
            val added=current.categoryRows().filter { c->before.categoryRows().none { it.id==c.id } }.map { it.id }.toSet()
            check(current.categoryRows().filter { it.id in added }.all { it.id.startsWith("$prefix-")||it.english.startsWith("$prefix-") })
            val appearance=setOf("setting:language","setting:theme","setting:appLock","setting:privacyScreen")
            assertEquals("Category journey changed unrelated documents",before.documents.filterNot { it.id in appearance }.toSet(),current.documents.filterNot { it.id in appearance||it.id in added }.toSet())
            current.accounts.filter { row->before.accounts.none { it.id==row.id } }.forEach { row->
                check(row.type=="EXPENSE"&&Currency.entries.any { cur->row.currency==cur.name&&added.any { id->row.id=="$id:$cur" } })
                check(current.entries.none { entry->entry.postings.any { it.accountId==row.id } })
                repo.db.openHelper.writableDatabase.execSQL("DELETE FROM accounts WHERE id = ?",arrayOf(row.id))
            }
            repo.dao.clearDocuments();before.documents.forEach { repo.dao.document(it) }
            } }finally { repo.db.withTransaction {
                for(key in listOf("language","theme","appLock","privacyScreen")) {
                    repo.dao.deleteDocument("setting:$key")
                    before.documents.firstOrNull { it.id=="setting:$key" }?.let { repo.dao.document(it) }
                }
            } }
            val after=repo.fingerprint()
            val afterPostings=repo.dao.entries().flatMap { it.postings }.sortedBy { it.id }
            File(evidenceFolder(),"guard.json").writeText(org.json.JSONObject().put("before",fingerprint).put("after",after).put("rawPostingRowsUnchanged",postingPreimage==afterPostings).put("rawPostings",postingJson(afterPostings)).toString(2),Charsets.UTF_8)
            val run=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
            File(context.filesDir,"qa-f14/$run/${testName.methodName}/cleanup.json").writeText(org.json.JSONObject().put("before",fingerprint).put("after",after).put("exactWalletRestored",fingerprint==after).toString())
            assertEquals(postingPreimage,afterPostings)
            assertEquals(fingerprint,after)
        }
        val closing=runCatching {
            val automation=instrumentation.uiAutomation
            if(automation.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD })
                android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input keyevent 4")).use { it.readBytes() }
            if(::scenario.isInitialized)scenario.close()
        }
        cleanup.exceptionOrNull()?.let { failure->closing.exceptionOrNull()?.let(failure::addSuppressed);throw failure }
        closing.getOrThrow()
    }
    private fun postingJson(rows:List<PostingRow>)=org.json.JSONArray(rows.map { p->org.json.JSONObject().put("id",p.id).put("entryId",p.entryId).put("accountId",p.accountId).put("signedMinor",p.signedMinor).put("currency",p.currency).put("categoryId",p.categoryId?:org.json.JSONObject.NULL) })
    private fun categories(ar:Boolean,dark:Boolean) {
        runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",if(dark)"dark"else"light") }
        scenario.recreate()
        ui.waitUntil(120000){ui.onAllNodesWithTag("nav-more").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("nav-more").performClick()
        ui.onNodeWithText(if(ar)"الفئات والأيقونات"else"Categories & icons").revealCategoryControl().performClick()
        ui.onNodeWithText(if(ar)"الفئات"else"Categories",substring=false).assertIsDisplayed()
        ui.waitUntil(10000){instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString()==context.packageName}
    }
    @Test fun captureExistingCategoryPageInFourModes() {
        for(ar in listOf(false,true))for(dark in listOf(true,false)) {
            categories(ar,dark)
            val mode="${if(ar)"ar"else"en"}-${if(dark)"dark"else"light"}"
            capture("$mode-page")
            ui.onNodeWithText(if(ar)"فئة جديدة"else"New category").revealCategoryControl().performClick()
            ui.onNodeWithText(if(ar)"تصميم الفئة"else"Category studio").assertIsDisplayed();capture("$mode-editor")
            assertEquals("",ui.onNode(hasText(if(ar)"الاسم بالإنجليزية"else"English name") and hasSetTextAction() and hasAnyAncestor(isDialog())).fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
            ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick()
            val error=if(ar)"اكتب اسماً بالإنجليزية من حرف إلى ٦٠ حرفاً."else"Enter an English name of 1 to 60 characters."
            ui.waitUntil(10000){ui.onAllNodesWithText(error,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText(error,useUnmergedTree=true).assertIsDisplayed();capture("$mode-error")
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
            ui.waitUntil(10000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()}
        }
    }
    @Test fun searchableTreeKeepsParentContextAndEmptyStateInFourModes()=keepFailure {
        runBlocking {
            repo.saveCategory(Category("$prefix-root","Journey tree","شجرة الرحلات","lucide:plane","#12AB34",emptyList()))
            repo.saveCategory(Category("$prefix-child","Rail journey","رحلة القطار","🚆","#12AB34",listOf("railway","سكة حديد"),"$prefix-root"))
        }
        for(ar in listOf(false,true))for(dark in listOf(true,false)) {
            categories(ar,dark);val mode="${if(ar)"ar"else"en"}-${if(dark)"dark"else"light"}"
            capture("$mode-before-search")
            search().assertExists().performTextReplacement(if(ar)"سكة حديد"else"railway")
            finishSearch()
            categoryRow("$prefix-child").assertIsDisplayed()
            ui.onNodeWithText(if(ar)"شجرة الرحلات"else"Journey tree",substring=true).assertIsDisplayed()
            capture("$mode-tree")
            search().performTextReplacement("no-matching-category-xyz")
            finishSearch()
            ui.onNodeWithTag("category-list").performScrollToIndex(3)
            ui.onNodeWithText(if(ar)"لا توجد فئات مطابقة"else"No matching categories").assertIsDisplayed();capture("$mode-empty")
            search().performTextClearance()
        }
    }
    @Test fun categoryEditorValidatesSavesAndReopensAcrossFourModes()=keepFailure {
        for(ar in listOf(false,true))for(dark in listOf(true,false)) {
            categories(ar,dark)
            ui.onNodeWithText(if(ar)"فئة جديدة"else"New category").revealCategoryControl().performClick()
            val name="$prefix-${if(ar)"ar"else"en"}-${if(dark)"dark"else"light"}"
            val en=if(ar)"الاسم بالإنجليزية"else"English name"
            assertEquals("",ui.onNodeWithText(en).fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
            ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick()
            val error=if(ar)"اكتب اسماً بالإنجليزية من حرف إلى ٦٠ حرفاً."else"Enter an English name of 1 to 60 characters."
            ui.waitUntil(10000){ui.onAllNodesWithText(error,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText(error,useUnmergedTree=true).assertIsDisplayed()
            ui.onNodeWithText(en).performTextInput(name)
            ui.onNodeWithText(if(ar)"الاسم بالعربية"else"Arabic name").performTextInput("رحلة ${if(ar)"عربية"else"إنجليزية"} ${if(dark)"داكنة"else"فاتحة"}")
            ui.onNodeWithText(if(ar)"اختر أيقونة"else"Choose an icon").revealCategoryControl().performClick()
            val expectedIcon=if(dark)"lucide:coffee"else"☕"
            if(dark) {
                ui.onNodeWithText(if(ar)"ابحث بالعربية أو الإنجليزية"else"Search in Arabic or English").performTextInput(if(ar)"قهوة"else"Coffee")
                ui.onNode(hasText(if(ar)"قهوة"else"Coffee") and hasClickAction() and !hasSetTextAction()).revealCategoryControl().assertIsDisplayed().performClick()
            }else {
                ui.onNode(hasText(if(ar)"أو اختر رمزاً تعبيرياً"else"Or choose an emoji") and hasClickAction()).revealCategoryControl().assertIsDisplayed().performClick()
                ui.onNode(hasText(if(ar)"☕ · قهوة"else"☕ · Coffee") and isSelectable()).revealCategoryControl().performClick()
            }
            ui.onNodeWithText(if(ar)"اختر أيقونة"else"Choose an icon").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,if(ar)"قهوة"else"Coffee"))
            ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick()
            ui.waitUntil(20000){runBlocking { repo.snapshot().categoryRows().any { it.english==name&&it.icon==expectedIcon } }}
            ui.waitUntil(10000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()}
            val saved=runBlocking { repo.snapshot().categoryRows().single { it.english==name } }
            search().performTextReplacement(name)
            finishSearch()
            categoryRow(saved.id).assertIsDisplayed()
            ui.onNodeWithText(if(ar)"تعديل"else"Edit").performClick()
            ui.onNodeWithText(en).assertTextContains(name)
            if(!dark)ui.onNode(hasText("☕") and hasAnyAncestor(isDialog())).assertIsDisplayed()
            capture("saved-${saved.id}")
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
            ui.waitUntil(10000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()}
        }
    }
    @Test fun vocabularyDisclosureKeepsDraftAcrossCollapseAndRecreationInFourModes()=keepFailure {
        for(ar in listOf(false,true))for(dark in listOf(true,false)) {
            categories(ar,dark)
            ui.onNodeWithText(if(ar)"فئة جديدة"else"New category").revealCategoryControl().performClick()
            fun field(label:String)=ui.onNode(hasText(label) and hasSetTextAction() and hasAnyAncestor(isDialog()))
            val aliases=if(ar)"كلمات بنفس المعنى · اختياري"else"Also understand · optional synonyms"
            val notes=if(ar)"ملاحظات شخصية"else"Personal notes"
            val more=if(ar)"تفاصيل إضافية"else"More details"
            val less=if(ar)"إخفاء التفاصيل"else"Hide details"
            field(aliases).assertDoesNotExist();field(notes).assertDoesNotExist()
            val mode="${if(ar)"ar"else"en"}-${if(dark)"dark"else"light"}"
            capture("$mode-basics")
            field(if(ar)"الاسم بالإنجليزية"else"English name").performTextReplacement("F14 draft")
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            ui.stableNativeScreenshot(instrumentation.uiAutomation).recycle()
            check(instrumentation.uiAutomation.windows.none { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD })
            ui.onNodeWithText(more).revealCategoryControl().performClick()
            ui.waitUntil(10000){ui.onAllNodes(hasText(aliases) and hasSetTextAction() and hasAnyAncestor(isDialog())).fetchSemanticsNodes().isNotEmpty()}
            field(aliases).revealCategoryControl().performTextReplacement("coffee, قهوة")
            field(notes).revealCategoryControl().performTextReplacement("English and عربي")
            scenario.recreate()
            ui.waitUntil(10000){ui.onAllNodes(hasText(aliases) and hasSetTextAction() and hasAnyAncestor(isDialog())).fetchSemanticsNodes().isNotEmpty()}
            field(aliases).revealCategoryControl().assertTextContains("coffee, قهوة")
            field(notes).revealCategoryControl().assertTextContains("English and عربي");capture("$mode-details-restored")
            ui.onNodeWithText(less).revealCategoryControl().performClick()
            field(aliases).assertDoesNotExist();field(notes).assertDoesNotExist()
            ui.onNodeWithText(more).revealCategoryControl().performClick()
            ui.waitUntil(10000){ui.onAllNodes(hasText(aliases) and hasSetTextAction() and hasAnyAncestor(isDialog())).fetchSemanticsNodes().isNotEmpty()}
            field(aliases).revealCategoryControl().assertTextContains("coffee, قهوة")
            field(notes).revealCategoryControl().assertTextContains("English and عربي")
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
            ui.waitUntil(10000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()}
        }
    }
    @Test fun changedCategoryControlsExposeNative48dpTargetsInFourModes()=keepFailure {
        val measurements=org.json.JSONArray();var mode=""
        fun target(label:String,node:SemanticsNodeInteraction) {
            node.assertIsDisplayed();instrumentation.uiAutomation.waitForIdle(300,5000)
            var bounds=android.graphics.Rect()
            ui.waitUntil(10000) {
                instrumentation.uiAutomation.clearCache()
                val native=findNative(instrumentation.uiAutomation.rootInActiveWindow){candidate->candidate.isClickable&&findNative(candidate){it.text?.toString()==label||it.contentDescription?.toString()==label}!=null}?:return@waitUntil false
                native.getBoundsInScreen(bounds);!bounds.isEmpty
            }
            val minimum=48*context.resources.displayMetrics.density
            val screen=context.resources.displayMetrics
            measurements.put(org.json.JSONObject().put("mode",mode).put("label",label).put("bounds",bounds.toShortString()).put("minimumPixels",minimum).put("fontScale",context.resources.configuration.fontScale))
            File(evidenceFolder(),"targets.json").writeText(measurements.toString(2))
            assertTrue("Native target smaller than48dp: $label $bounds/$minimum",bounds.width()+1>=minimum&&bounds.height()+1>=minimum)
            assertTrue("Native target outside the screen: $label $bounds",bounds.left>=0&&bounds.top>=0&&bounds.right<=screen.widthPixels&&bounds.bottom<=screen.heightPixels)
        }
        for(ar in listOf(false,true))for(dark in listOf(true,false)) {
            categories(ar,dark);mode="${if(ar)"ar"else"en"}-${if(dark)"dark"else"light"}"
            val new=if(ar)"فئة جديدة"else"New category"
            val create=ui.onNodeWithText(new).revealCategoryControl();target(new,create)
            val searchLabel=if(ar)"ابحث في الفئات"else"Search categories"
            target(searchLabel,search())
            val archived=if(ar)"عرض الفئات المؤرشفة"else"Show archived categories"
            target(archived,ui.onNode(hasText(archived) and isToggleable()).revealCategoryControl())
            ui.onNodeWithTag("category-list").performScrollToIndex(0)
            ui.onNodeWithText(new).revealCategoryControl().performClick()
            val choose=if(ar)"اختر أيقونة"else"Choose an icon"
            target(choose,ui.onNodeWithText(choose).revealCategoryControl());ui.onNodeWithText(choose).performClick()
            val iconSearch=ui.onNode(hasText(if(ar)"ابحث بالعربية أو الإنجليزية"else"Search in Arabic or English") and hasSetTextAction())
            iconSearch.performTextReplacement(if(ar)"قهوة"else"Coffee");iconSearch.performImeAction()
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            val coffee=if(ar)"قهوة"else"Coffee"
            val icon=ui.onNode(hasText(coffee) and hasClickAction() and !hasSetTextAction()).revealCategoryControl()
            target(coffee,icon);capture("${if(ar)"ar"else"en"}-${if(dark)"dark"else"light"}-icon-target")
            icon.performClick()
            val more=if(ar)"تفاصيل إضافية"else"More details"
            target(more,ui.onNodeWithText(more).revealCategoryControl())
            for(label in listOf(if(ar)"حفظ"else"Save",if(ar)"إلغاء"else"Cancel"))target(label,ui.onNodeWithText(label))
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
            ui.waitUntil(10000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()}
        }
    }
    @Test fun actualKeyboardKeepsCategorySearchVisibleInFourModes()=keepFailure {
        val automation=instrumentation.uiAutomation
        for(ar in listOf(false,true))for(dark in listOf(true,false)) {
            categories(ar,dark)
            val field=search();val label=if(ar)"ابحث في الفئات"else"Search categories"
            automation.clearCache()
            val native=requireNotNull(findNative(automation.rootInActiveWindow){it.isEditable&&findNative(it){child->child.text?.toString()==label||child.contentDescription?.toString()==label}!=null})
            val box=android.graphics.Rect().also(native::getBoundsInScreen);assertFalse(box.isEmpty)
            android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input tap ${box.centerX()} ${box.centerY()}")).use { check(it.readBytes().isEmpty()) }
            ui.waitUntil(10000){automation.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            capture("${if(ar)"ar"else"en"}-${if(dark)"dark"else"light"}-search-keyboard")
            val current=field.fetchSemanticsNode()
            var ancestor:androidx.compose.ui.semantics.SemanticsNode?=current
            while(ancestor!=null){File(evidenceFolder(),"search-geometry.txt").appendText("$ar/$dark/${ancestor.id}: size=${ancestor.size},clipped=${ancestor.boundsInRoot},screen=${ancestor.positionOnScreen}\n");ancestor=ancestor.parent}
            assertTrue("Search field clipped by navigation chrome",current.boundsInRoot.height+1>=current.size.height)
            val ime=android.graphics.Rect().also { rect->automation.windows.single { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }.getBoundsInScreen(rect) }
            assertTrue("Search field is behind the real IME",current.positionOnScreen.y+current.size.height<=ime.top+1)
            android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input keyevent 4")).use { check(it.readBytes().isEmpty()) }
            ui.waitUntil(10000){automation.windows.none { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
        }
    }
    @Test fun actualKeyboardKeepsBlankEditorAndActionsVisibleInFourModes()=keepFailure {
        val automation=instrumentation.uiAutomation;val observed=org.json.JSONArray()
        fun bounds(label:String):android.graphics.Rect {
            var selected:android.view.accessibility.AccessibilityNodeInfo?=null
            ui.waitUntil(10000) {
                automation.clearCache()
                selected=findNative(automation.rootInActiveWindow){it.isClickable&&it.isEnabled&&it.isVisibleToUser&&findNative(it){child->child.text?.toString()==label||child.contentDescription?.toString()==label}!=null}
                selected!=null
            }
            return android.graphics.Rect().also(requireNotNull(selected)::getBoundsInScreen)
        }
        fun tap(rect:android.graphics.Rect) {
            assertFalse(rect.isEmpty)
            android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input tap ${rect.centerX()} ${rect.centerY()}" )).use { check(it.readBytes().isEmpty()) }
        }
        for(ar in listOf(false,true))for(dark in listOf(true,false)) {
            categories(ar,dark);val mode="${if(ar)"ar"else"en"}-${if(dark)"dark"else"light"}"
            ui.onNodeWithText(if(ar)"فئة جديدة"else"New category").revealCategoryControl().performClick()
            val label=if(ar)"الاسم بالإنجليزية"else"English name"
            val field=ui.onNode(hasText(label) and hasSetTextAction() and hasAnyAncestor(isDialog())).revealCategoryControl()
            assertEquals("",field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
            tap(bounds(label))
            ui.waitUntil(10000){automation.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            capture("$mode-keyboard")
            val ime=android.graphics.Rect().also { rect->automation.windows.single { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }.getBoundsInScreen(rect) }
            val visible=field.fetchSemanticsNode()
            assertTrue("Focused field clipped by editor chrome",visible.boundsInRoot.height+1>=visible.size.height)
            val save=if(ar)"حفظ"else"Save";val cancel=if(ar)"إلغاء"else"Cancel"
            for(action in listOf(save,cancel)) {
                val box=bounds(action);val min=48*context.resources.displayMetrics.density
                observed.put(org.json.JSONObject().put("mode",mode).put("action",action).put("bounds",box.toShortString()).put("keyboard",ime.toShortString()))
                File(evidenceFolder(),"keyboard-actions.json").writeText(observed.toString(2))
                assertTrue("Action is clipped or behind the real IME",box.height()+1>=min&&box.width()+1>=min&&box.bottom<=ime.top)
            }
            tap(bounds(save))
            val error=if(ar)"اكتب اسماً بالإنجليزية من حرف إلى ٦٠ حرفاً."else"Enter an English name of 1 to 60 characters."
            ui.waitUntil(10000){ui.onAllNodesWithText(error,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
            val text=ui.onNodeWithText(error,useUnmergedTree=true).assertIsDisplayed().fetchSemanticsNode()
            assertTrue("Inline error text clipped",text.boundsInRoot.height+1>=text.size.height)
            capture("$mode-keyboard-error")
            tap(bounds(cancel))
            ui.waitUntil(10000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()&&automation.windows.none { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
        }
    }
    @Test fun largeTreeCanFindItsLastCategoryWithoutACategoryLimit() {
        runBlocking { repo.db.withTransaction {
            repeat(256) { n->repo.saveCategory(Category("$prefix-$n","Library $n","مكتبة $n","lucide:book-open","#12AB34",emptyList(),if(n==0)null else"$prefix-0")) }
        } }
        categories(false,true)
        search().performTextReplacement("Library 255")
        finishSearch()
        categoryRow("$prefix-255").assertIsDisplayed();capture("large-last-category")
        assertEquals(256,runBlocking { repo.snapshot().categoryRows().count { it.id.startsWith(prefix) } })
    }
}
