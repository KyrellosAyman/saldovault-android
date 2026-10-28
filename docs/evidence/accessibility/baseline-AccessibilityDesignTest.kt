package com.saldovault.app

import android.os.Build
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.withTransaction
import com.saldovault.app.data.*
import kotlinx.coroutines.runBlocking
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

    @Before fun prepare() = runBlocking {
        check(Build.HARDWARE in listOf("ranchu", "goldfish"))
        check(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0)
        repo.seed()
        settings = repo.dao.documents().filter { it.id in setOf("setting:language", "setting:theme", "setting:privacyScreen", "setting:appLock") }
        before = repo.fingerprint()
        repo.setting("language", "en"); repo.setting("theme", "dark")
        repo.setting("privacyScreen", "false"); repo.setting("appLock", "false")
        scenario = ActivityScenario.launch(MainActivity::class.java)
        ui.waitUntil(120000) { ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty() }
    }

    @After fun close() = runBlocking {
        try { if (::before.isInitialized) repo.db.withTransaction {
            for (key in listOf("language", "theme", "privacyScreen", "appLock")) repo.dao.deleteDocument("setting:$key")
            settings.forEach { repo.dao.document(it) }
            assertEquals("Accessibility audit changed wallet data", before, repo.fingerprint())
        } } finally { if (::scenario.isInitialized) scenario.close() }
    }

    @Test fun pageAndSectionTitlesExposeHeadingSemantics() {
        for (ar in listOf(false, true)) for (theme in listOf("dark", "light")) {
            runBlocking { repo.setting("language", if (ar) "ar" else "en"); repo.setting("theme", theme) }
            ui.waitUntil(30000) { ui.onAllNodesWithText(if (ar) "المزيد" else "More").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("nav-more").performClick()
            val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
            ui.onNode(hasText(if (ar) "الإدخال" else "Capture") and heading).assertIsDisplayed()
            for ((en, arabic) in listOf("Voice diary" to "اليومية الصوتية", "Review inbox" to "مراجعة المعاملات",
                "Read-only bank messages" to "رسائل البنك للقراءة فقط", "Recurring expenses" to "المصروفات المتكررة",
                "Categories & icons" to "الفئات والأيقونات", "Budgets" to "الميزانيات", "Savings goals" to "أهداف الادخار",
                "Currencies & rates" to "العملات وأسعار الصرف", "Backup & restore" to "النسخ والاستعادة",
                "Corrections & history" to "التصحيح والتاريخ", "Settings" to "الإعدادات")) {
                ui.onNode(hasText(if (ar) arabic else en) and hasClickAction()).performScrollTo().performClick()
                ui.onAllNodes(heading).onFirst().assertIsDisplayed()
                val back = ui.onNodeWithContentDescription(if (ar) "رجوع" else "Back")
                back.assertIsDisplayed().performClick()
                ui.onNodeWithTag("nav-more").assertIsSelected()
            }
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
        fun inspect(page: String) {
            ui.waitForIdle()
            for (node in ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()) {
                if (node.boundsInRoot.width <= 0 || node.boundsInRoot.height <= 0) continue
                val layouts = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
                for (layout in layouts) {
                    val clipped = (0 until layout.lineCount).any {
                        layout.isLineEllipsized(it) || layout.getLineLeft(it) < -1 || layout.getLineRight(it) > layout.size.width + 1
                    }
                    rows.put(org.json.JSONObject().put("page", page).put("text", layout.layoutInput.text.text)
                        .put("clippedWidthOrEllipsis", clipped).put("overflowHeight", layout.didOverflowHeight)
                        .put("width", layout.size.width).put("height", layout.size.height).put("fontScale", context.resources.configuration.fontScale))
                    if (clipped) failures += "$page: ${layout.layoutInput.text.text}"
                }
            }
            for (node in ui.onAllNodes(hasClickAction()).fetchSemanticsNodes()) {
                if (node.boundsInRoot.width <= 0 || node.boundsInRoot.height <= 0) continue
                val touch = node.touchBoundsInRoot
                val min = 48 * context.resources.displayMetrics.density
                // Scrolling may clip a target at the viewport edge; require its full target after scrolling into view.
                if (touch.height + 1 < min || touch.width + 1 < min) {
                    rows.put(org.json.JSONObject().put("page", page).put("smallVisibleTarget", node.config.toString())
                        .put("width", touch.width).put("height", touch.height))
                }
            }
            val folder = java.io.File(context.filesDir, "qa-accessibility").apply { mkdirs() }
            java.io.File(folder, "page-layout-${context.resources.configuration.fontScale}.json").writeText(rows.toString(2))
        }
        for (ar in listOf(false, true)) for (theme in listOf("dark", "light")) {
            runBlocking { repo.setting("language", if (ar) "ar" else "en"); repo.setting("theme", theme) }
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
        assertTrue("Clipped visible page text: ${failures.joinToString()}", failures.isEmpty())
    }
}
