package com.saldovault.app

import android.graphics.Bitmap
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
                layouts.forEach { result->assertEquals("Wrapped period label: $label",1,result.lineCount);assertFalse("Clipped period label: $label",result.hasVisualOverflow) }
            }
            val navigation=if(language=="ar")listOf("السجل","الإحصائيات","الحسابات","المزيد")else listOf("Records","Statistics","Accounts","More")
            navigation.forEach { label->
                val node=ui.onNodeWithText(label);node.assertIsDisplayed()
                val layouts=mutableListOf<TextLayoutResult>();node.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                assertTrue(layouts.isNotEmpty());layouts.forEach { result->assertEquals("Wrapped navigation: $label",1,result.lineCount);assertFalse("Clipped navigation: $label",result.hasVisualOverflow) }
            }
            ui.waitUntil(20000){val active=instrumentation.uiAutomation.rootInActiveWindow;val own=active?.packageName?.toString()=="com.saldovault.app";active?.recycle();own}
            val shot=instrumentation.uiAutomation.takeScreenshot();assertNotNull(shot)
            val file=File(instrumentation.targetContext.filesDir,"qa-screenshots/large-home-$theme-$language.png");file.parentFile!!.mkdirs();file.outputStream().use { shot.compress(Bitmap.CompressFormat.PNG,100,it) };shot.recycle()
        }
    }
}
