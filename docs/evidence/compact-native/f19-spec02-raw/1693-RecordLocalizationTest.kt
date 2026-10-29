package com.saldovault.app

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.ViewModelProvider
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File

class RecordLocalizationTest {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private var arabic by mutableStateOf(false)
    private var dark by mutableStateOf(true)
    private var selected by mutableStateOf(0)
    private var details by mutableStateOf(false)
    @Test fun generatedLabelsFollowLanguageWhileOriginalNotesStayIntact()=runBlocking {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
        val original=repo.fingerprint();val state=repo.snapshot()
        check(state.userAccounts().map { it.id }.toSet()==setOf("f02-egp","f02-eur","f02-usd","f02-card"))
        val entries=listOf(state.entries.first { it.kind==EntryKind.OPENING },state.entries.single { it.kind==EntryKind.TRANSFER },state.entries.single { it.kind==EntryKind.REVERSAL })
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,24}").matches(label))
        val folder=File(context.filesDir,"qa-f02/$label/records");check(!folder.exists());check(folder.mkdirs())
        val scenario=ActivityScenario.launch(ComponentActivity::class.java)
        val failures=mutableListOf<String>()
        try {
            scenario.onActivity { activity->val model=ViewModelProvider(activity)[VaultModel::class.java];activity.setContent {
                CompositionLocalProvider(LocalArabic provides arabic,LocalLayoutDirection provides if(arabic)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    MaterialTheme(colorScheme=vaultColorScheme(dark),typography=compactTypography(arabic)) {
                        Surface(Modifier.fillMaxSize()) {
                            if(details)EntryDetails(state,model,state.entries.single { it.kind==EntryKind.EXPENSE }.id,{},{})
                            else Column(Modifier.padding(16.dp)) { EntryCard(state,entries[selected]) }
                        }
                    }
                }
            } }
            for(ar in listOf(false,true))for(theme in listOf(true,false)) {
              for(index in entries.indices) {
                ui.runOnUiThread { details=false }
                ui.runOnUiThread { arabic=ar;dark=theme;selected=index };ui.waitForIdle()
                val prefix=if(ar)listOf("الرصيد الافتتاحي","تحويل","عكس القيد")[index]else listOf("Opening balance","Transfer","Reversed")[index]
                if(ui.onAllNodesWithText(prefix,substring=true).fetchSemanticsNodes().isEmpty())failures+="$ar/$theme/$index"
                val bitmap=ui.stableNativeScreenshot(instrumentation.uiAutomation)
                try { File(folder,"${if(ar)"ar"else"en"}-${if(theme)"dark"else"light"}-$index.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) } }finally { bitmap.recycle() }
                File(folder,"${if(ar)"ar"else"en"}-${if(theme)"dark"else"light"}-$index.txt").writeText(ui.onAllNodes(isRoot(),useUnmergedTree=true).printToString(maxDepth=30))
              }
              ui.runOnUiThread { details=true };ui.waitForIdle()
              ui.onNodeWithText(if(ar)"تفاصيل إضافية"else"More details").performScrollTo().performClick()
              ui.onNodeWithText("Cafe القاهرة 123 / A-7").performScrollTo().assertIsDisplayed()
              ui.onNodeWithText((if(ar)"الطعام والمطاعم"else"Food & dining")+" · "+money(1250,Currency.EGP,signed=true)).performScrollTo().assertIsDisplayed()
              val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
              try { File(folder,"${if(ar)"ar"else"en"}-${if(theme)"dark"else"light"}-details.png").outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
            }
        }finally { assertEquals(original,repo.fingerprint());scenario.close() }
        assertTrue("Generated labels ignored current language: $failures",failures.isEmpty())
    }
}
