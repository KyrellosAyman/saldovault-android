package com.saldovault.app

import android.graphics.Bitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Explicit F02 wallet check; the outer rule retains a private, durable recovery preimage. */
class SettingsLanguageTest {
    @get:Rule(order=0) val preimage=BackupFixturePreimage()
    @get:Rule(order=1) val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val keys=setOf("setting:language","setting:theme","setting:appLock","setting:privacyScreen")
    private lateinit var scenario:ActivityScenario<MainActivity>
    private lateinit var model:VaultModel
    private lateinit var documents:List<DocumentRow>
    private lateinit var original:String
    private lateinit var financial:String
    private lateinit var folder:File
    private val results=JSONArray()

    private fun financialRows():String=JSONArray().apply {
        for(table in listOf("accounts","entries","postings"))repo.db.openHelper.readableDatabase.query("SELECT * FROM $table ORDER BY id").use { cursor->
            put(JSONObject().put("table",table).put("columns",JSONArray(cursor.columnNames.toList())).put("rows",JSONArray().apply {
                while(cursor.moveToNext())put(JSONArray().apply { for(column in 0 until cursor.columnCount)put(if(cursor.isNull(column))JSONObject.NULL else cursor.getString(column)) })
            }))
        }
    }.toString()

    @Before fun setup()=runBlocking {
        val state=repo.snapshot()
        check(state.userAccounts().map { it.id }.toSet()==setOf("f02-egp","f02-eur","f02-usd","f02-card")&&state.entries.size==8)
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
        require(Regex("[a-z0-9-]{1,24}").matches(label))
        folder=File(context.filesDir,"qa-f02/$label/settings-language");check(!folder.exists());check(folder.mkdirs())
        repo.db.withTransaction { documents=repo.dao.documents().sortedBy { it.id };original=repo.fingerprint();financial=financialRows() }
        repo.setting("appLock","false");repo.setting("privacyScreen","false");repo.setting("language","en");repo.setting("theme","dark")
        scenario=ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
        ui.waitUntil(30000){model.state.value!=null&&!model.busy.value&&ui.onAllNodesWithContentDescription("Settings").fetchSemanticsNodes().isNotEmpty()}
        ui.stableNativeScreenshot(instrumentation.uiAutomation).recycle()
        ui.onNodeWithContentDescription("Settings").assertIsDisplayed().performClick()
        awaitSettings("en","dark")
    }

    @After fun close()=runBlocking { withContext(NonCancellable) {
        try { if(::scenario.isInitialized)scenario.close() }
        finally { if(::documents.isInitialized&&::original.isInitialized&&::financial.isInitialized) {
            repo.db.withTransaction {
                for(id in keys)documents.singleOrNull { it.id==id }?.let { repo.dao.document(it) }?:repo.dao.deleteDocument(id)
                assertEquals("Language choices changed raw financial rows",financial,financialRows())
                assertEquals("Language choices did not restore exact original rows",original,repo.fingerprint())
            }
            File(folder,"preservation.json").writeText(JSONObject().put("fingerprintBefore",original).put("fingerprintAfter",repo.fingerprint()).put("rawFinancialRowsUnchanged",true).put("exactOriginalRowsRestored",true).toString(2))
        } }
    } }

    private fun awaitSettings(language:String,theme:String) {
        scenario.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
        ui.waitUntil(30000){
            model.state.value?.let { it.setting("language","en")==language&&it.setting("theme","dark")==theme }==true&&!model.busy.value&&
                ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()&&
                ui.onAllNodesWithText(if(language=="ar")"المظهر"else"Appearance").fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithText(if(language=="ar")"اللغة"else"Language").performScrollTo().assertIsDisplayed()
        ui.stableNativeScreenshot(instrumentation.uiAutomation).recycle()
        assertEquals(language,runBlocking { repo.dao.document("setting:language")?.payload })
        assertEquals(theme,runBlocking { repo.dao.document("setting:theme")?.payload })
    }

    private fun openLanguage(language:String) {
        ui.onNodeWithText(if(language=="ar")"اللغة"else"Language").performScrollTo().assertIsDisplayed()
        ui.stableNativeScreenshot(instrumentation.uiAutomation).recycle()
        ui.onNodeWithText(if(language=="ar")"اللغة"else"Language").performClick()
        ui.waitUntil(10000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty()}
    }

    private fun option(language:String)=ui.onNode(hasText(if(language=="ar")"العربية"else"English") and hasAnyAncestor(isDialog()) and
        SemanticsMatcher.expectValue(SemanticsProperties.Role,Role.RadioButton))

    private fun capture(name:String) {
        val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        try { File(folder,"$name.png").outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
        File(folder,"$name.txt").writeText(ui.onAllNodes(isRoot(),useUnmergedTree=true).printToString(maxDepth=40))
    }

    @Test fun settingsLanguageChoiceSurvivesRecreationInBothThemes() {
        try {
            for(theme in listOf("dark","light")) {
                runBlocking { repo.setting("theme",theme) }
                awaitSettings("en",theme)
                for(language in listOf("ar","en")) {
                    val previous=if(language=="ar")"en"else"ar"
                    openLanguage(previous)
                    option(language).performScrollTo().assertIsDisplayed().assertIsNotSelected()
                    ui.stableNativeScreenshot(instrumentation.uiAutomation).recycle()
                    option(language).performClick()
                    awaitSettings(language,theme)
                    capture("$theme-$language-before-recreation")
                    scenario.recreate()
                    awaitSettings(language,theme)
                    openLanguage(language)
                    option(language).assertIsDisplayed().assertIsSelected()
                    option(previous).assertIsDisplayed().assertIsNotSelected()
                    capture("$theme-$language-after-recreation")
                    ui.onNode(hasText(if(language=="ar")"إغلاق"else"Close") and hasAnyAncestor(isDialog()) and hasClickAction()).assertIsDisplayed().performClick()
                    awaitSettings(language,theme)
                    runBlocking { repo.db.withTransaction {
                        assertEquals("Language selection changed raw financial rows",financial,financialRows())
                        assertEquals("Language selection changed unrelated documents",documents.filter { it.id !in keys },repo.dao.documents().filter { it.id !in keys }.sortedBy { it.id })
                    } }
                    results.put(JSONObject().put("language",language).put("theme",theme).put("selectedThroughSettings",true).put("recreated",true).put("selectedOptionRetained",true).put("rawFinancialRowsUnchanged",true))
                    File(folder,"results.json").writeText(results.toString(2))
                }
            }
        }finally { File(folder,"results.json").writeText(results.toString(2)) }
    }
}
