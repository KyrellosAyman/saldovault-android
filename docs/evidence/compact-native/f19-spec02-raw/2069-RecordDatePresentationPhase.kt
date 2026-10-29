package com.saldovault.app

import android.graphics.Bitmap
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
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
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Explicit read-only date presentation on the dedicated synthetic UX survey fixture. */
class RecordDatePresentationPhase {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<ComponentActivity>
    private lateinit var original:String
    private lateinit var folder:File
    private var arabic by mutableStateOf(false)
    private var dark by mutableStateOf(true)
    private var details by mutableStateOf(false)
    private val at=Instant.parse("2026-01-02T00:05:06Z")
    private val zone=ZoneId.of("America/New_York")
    @Before fun setup():Unit=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
        require(Regex("[a-z0-9-]{1,24}").matches(label))
        folder=File(context.filesDir,"qa-ux01-dates/$label/${context.resources.configuration.fontScale}")
        check(!folder.exists());check(folder.mkdirs())
        original=repo.fingerprint()
        val wallet=repo.snapshot()
        check(wallet.userAccounts().map { it.id }.toSet()==setOf("survey-egp","survey-eur")&&wallet.entries.size==3)
        val entry=wallet.entries.single { it.idempotencyKey=="survey-lunch-v1" }.copy(occurredAt=at)
        val state=wallet.copy(entries=listOf(entry),documents=wallet.documents.filter { it.id!="setting:homeTimezone" }+DocumentRow("setting:homeTimezone","setting",zone.id))
        scenario=ActivityScenario.launch(ComponentActivity::class.java)
        scenario.onActivity { activity->
            val model=ViewModelProvider(activity)[VaultModel::class.java]
            activity.setContent {
                CompositionLocalProvider(LocalArabic provides arabic,LocalLayoutDirection provides if(arabic)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    MaterialTheme(colorScheme=vaultColorScheme(dark),typography=compactTypography(arabic)) {
                        Surface(Modifier.fillMaxSize()) {
                            if(details)EntryDetails(state,model,entry.id,{},{})
                            else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) { AuditPage(state,model) }
                        }
                    }
                }
            }
        }
    }
    @After fun close()=runBlocking {
        if(::scenario.isInitialized)scenario.close()
        if(::original.isInitialized)assertEquals("Read-only date presentation changed the wallet",original,repo.fingerprint())
    }
    @Test fun historyAndDetailsUseLocalizedHomeTimeInFourModes() {
        for(ar in listOf(false,true))for(theme in listOf(true,false))for(detail in listOf(false,true)) {
            ui.runOnUiThread { arabic=ar;dark=theme;details=detail };ui.waitForIdle()
            val expected=DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM,FormatStyle.SHORT)
                .withLocale(Locale.forLanguageTag(if(ar)"ar"else"en")).withZone(zone).format(at)
            ui.onNodeWithText(expected).performScrollTo().assertIsDisplayed()
            ui.onNodeWithText(at.toString()).assertDoesNotExist()
            ui.onNodeWithText(at.atZone(zone).toString()).assertDoesNotExist()
            val bitmap=ui.stableNativeScreenshot(instrumentation.uiAutomation)
            val name="${if(ar)"ar"else"en"}-${if(theme)"dark"else"light"}-${if(detail)"details"else"history"}.png"
            try { File(folder,name).outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) } }finally { bitmap.recycle() }
        }
    }
}
