package com.saldovault.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Explicit large-font phase: set system font_scale to1.4 before launching this class. */
@RunWith(AndroidJUnit4::class)
class LargeTextScreensTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val repo get()=(instrumentation.targetContext.applicationContext as VaultApp).repository
    @Before fun prepare()=runBlocking {
        assertTrue("Run this phase at140% system text size",ui.activity.resources.configuration.fontScale>=1.35f)
        repo.seed();repo.setting("language","en");repo.setting("theme","dark");repo.setting("appLock","false");repo.setting("privacyScreen","false")
    }
    @Test fun periodAndNavigationLabelsFitInAllFourModes() {
        for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
            runBlocking { repo.setting("theme",theme);repo.setting("language",language) }
            val labels=if(language=="ar")listOf("يومي","تقويم","أسبوعي","شهري","الإجمالي")else listOf("Daily","Calendar","Weekly","Monthly","Total")
            ui.waitUntil(120000){ui.onAllNodesWithText(labels.first()).fetchSemanticsNodes().isNotEmpty()}
            labels.forEach { label->
                val node=ui.onNodeWithText(label);node.performScrollTo().assertIsDisplayed()
                val layouts=mutableListOf<TextLayoutResult>()
                node.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                assertTrue("Missing text layout for $label",layouts.isNotEmpty())
                layouts.forEach { result->assertEquals("Wrapped period label: $label",1,result.lineCount);assertFalse("Clipped period label: $label size=${result.size} width=${result.didOverflowWidth} height=${result.didOverflowHeight} line=${result.getLineLeft(0)}..${result.getLineRight(0)}",result.hasVisualOverflow) }
            }
            val navigation=if(language=="ar")listOf("السجل","الإحصائيات","الحسابات","المزيد")else listOf("Records","Statistics","Accounts","More")
            navigation.forEach { label->
                val node=ui.onNodeWithText(label);node.assertIsDisplayed()
                val layouts=mutableListOf<TextLayoutResult>();node.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                assertTrue(layouts.isNotEmpty());layouts.forEach { result->assertEquals("Wrapped navigation: $label",1,result.lineCount);assertFalse("Clipped navigation: $label size=${result.size} width=${result.didOverflowWidth} height=${result.didOverflowHeight} line=${result.getLineLeft(0)}..${result.getLineRight(0)} intrinsic=${result.multiParagraph.intrinsics.maxIntrinsicWidth}",result.hasVisualOverflow) }
            }
            requestHostCapture("large-home-$theme-$language")
        }
    }
    @Test fun currencySelectorsRemainReadableInAllFourModes() {
        ui.waitUntil(120000){ui.onAllNodesWithText("More").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("More").performClick();ui.onNodeWithText("Currencies & rates").performScrollTo().performClick()
        for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
            runBlocking { repo.setting("theme",theme);repo.setting("language",language) }
            val label=if(language=="ar")"العملة الرئيسية"else"Main currency"
            ui.waitUntil(20000){ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()};ui.waitForIdle()
            ui.onNodeWithText(label).performClick()
            listOf("EGP","EUR","USD").forEach { code->ui.onNode(hasText(code) and hasAnyAncestor(isDialog())).assertIsDisplayed() }
            requestHostCapture("large-rates-$theme-$language")
            ui.onNodeWithText(if(language=="ar")"إغلاق"else"Close").performClick()
        }
    }
    private fun requestHostCapture(mode:String) {
        // Keep layout assertions independent of a second accessibility client. On the
        // software API30 emulator that client can coincide with focus dispatch ANRs.
        // Captures are an explicit separate phase, never implied by a layout pass.
        if(InstrumentationRegistry.getArguments().getString("hostCapture")!="true")return
        // Shell-side capture avoids initializing screenshot EGL/accessibility inside the target process.
        // The external watcher verifies the actual root-window owner and PNG before acknowledging.
        val folder=File(instrumentation.targetContext.filesDir,"qa-screenshots").apply { mkdirs() }
        val token=UUID.randomUUID().toString()+"_"+mode
        File(folder,"host-capture-request").writeText(token)
        ui.waitUntil(180000){File(folder,"$token.ack").isFile}
        File(folder,"host-capture-request").delete()
    }

}
