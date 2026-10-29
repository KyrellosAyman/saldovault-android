package com.saldovault.app

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Actual account dialog with in-memory state; no financial or settings fixture writes. */
class CardStatementPresentationTest {
    @get:Rule val ui=createEmptyComposeRule()
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<ComponentActivity>
    private lateinit var original:String
    private var state by mutableStateOf(VaultState())
    private var ar by mutableStateOf(false)
    private var dark by mutableStateOf(true)
    @Before fun setup()=runBlocking {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        repo.seed();original=repo.fingerprint();state=sample(-12345)
        scenario=ActivityScenario.launch(ComponentActivity::class.java)
        scenario.onActivity { activity->
            val model=ViewModelProvider(activity)[VaultModel::class.java]
            activity.setContent {
                CompositionLocalProvider(LocalArabic provides ar,LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    MaterialTheme(colorScheme=vaultColorScheme(dark),typography=compactTypography(ar)) { AccountDetails(state,model,"qa-card"){} }
                }
            }
        }
        ui.waitForIdle()
    }
    @After fun close()=runBlocking {
        if(::scenario.isInitialized)scenario.close()
        if(::original.isInitialized)assertEquals(original,repo.fingerprint())
    }
    private fun sample(balance:Long):VaultState {
        val accounts=listOf(AccountRow("qa-card","Synthetic statement card","EGP","LIABILITY"),AccountRow("qa-equity","Equity","EGP","EQUITY"),AccountRow("qa-extra","Boundary equity","EGP","EQUITY"))
        val offsets=if(balance==Long.MIN_VALUE)listOf(Posting("qa-equity",Long.MAX_VALUE,Currency.EGP),Posting("qa-extra",1,Currency.EGP))else listOf(Posting("qa-equity",-balance,Currency.EGP))
        val entry=JournalEntry("qa-opening","qa-opening",EntryKind.OPENING,Instant.parse("2026-10-24T12:00:00Z"),"Opening",listOf(Posting("qa-card",balance,Currency.EGP))+offsets)
        val card=DocumentRow("card:qa-card","card",JSONObject().put("account","qa-card").put("statementDay",31).put("dueDay",15).put("limit",JSONObject.NULL).toString())
        return VaultState(accounts,listOf(entry),listOf(card))
    }
    @Test fun unknownStatementIsExplicitInFourModes() {
        val failures=mutableListOf<String>()
        for(language in listOf(false,true))for(theme in listOf(true,false)) {
            ui.runOnUiThread { ar=language;dark=theme };ui.waitForIdle()
            val debt=(if(language)"الدين الحالي: "else"Current debt: ")+money(12345,Currency.EGP)
            ui.onNodeWithText(debt).performScrollTo().assertIsDisplayed()
            val unknown=if(language)"لم يُدخل كشف الحساب"else"Statement not provided"
            if(ui.onAllNodesWithText(unknown).fetchSemanticsNodes().size!=1)failures.add("$language/$theme missing unknown statement")
            else ui.onNodeWithText(unknown).performScrollTo().assertIsDisplayed()
            ui.onAllNodesWithText(if(language)"رصيد الكشف: "+money(0,Currency.EGP)else"Statement balance: "+money(0,Currency.EGP)).assertCountEquals(0)
        }
        assertTrue(failures.joinToString(),failures.isEmpty())
    }
    @Test fun minimumSupportedLiabilityDisplaysExactPositiveDebt() {
        ui.runOnUiThread { state=sample(Long.MIN_VALUE) };ui.waitForIdle()
        ui.onNodeWithText("Current debt: \u206692233720368547758.08 EGP\u2069").performScrollTo().assertIsDisplayed()
    }
    private fun allocationSample():VaultState {
        val today=LocalDate.now(ZoneId.of("Africa/Cairo"))
        val payment=JournalEntry("qa-repayment","qa-repayment",EntryKind.TRANSFER,Instant.parse("2026-10-24T12:00:00Z"),"Synthetic repayment",listOf(Posting("qa-bank",-5000,Currency.EGP),Posting("qa-card",5000,Currency.EGP)))
        val statement=DocumentRow("qa-statement","statement",JSONObject().put("account","qa-card").put("currency","EGP").put("date",today.minusDays(5)).put("due",today.plusDays(5)).put("total",1999).put("minimum",JSONObject.NULL).put("allocations",org.json.JSONArray()).toString())
        return sample(-17345).let { it.copy(accounts=it.accounts+AccountRow("qa-bank","Bank","EGP","ASSET"),entries=it.entries+payment,documents=it.documents+statement) }
    }
    private fun capture(name:String) {
        val folder=java.io.File(context.filesDir,"qa-credit").apply { mkdirs() }
        val shot=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        try { java.io.File(folder,"$name.png").outputStream().use { check(shot.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { shot.recycle() }
    }
    @Test fun allocationRequiresPreviewAndCancellationPreservesWalletInFourModes() {
        for(language in listOf(false,true))for(theme in listOf(true,false)) {
            ui.runOnUiThread { ar=language;dark=theme;state=allocationSample() };ui.waitForIdle()
            ui.onNodeWithText(if(language)"مطابقة سداد مسجل بالفعل"else"Match an already recorded repayment").performScrollTo().performClick()
            ui.onNode(hasText("Synthetic repayment",substring=true) and SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role,androidx.compose.ui.semantics.Role.RadioButton)).performScrollTo().performClick()
            ui.onNodeWithText(if(language)"تخصيص السداد المسجل"else"Allocate recorded payment").performScrollTo()
            capture("before-review-$language-$theme")
            ui.onNodeWithText(if(language)"تخصيص السداد المسجل"else"Allocate recorded payment").performClick()
            val preview=if(language)"مراجعة تخصيص السداد"else"Review payment allocation"
            try {
                ui.onNodeWithText(preview).assertIsDisplayed()
                for(text in listOf((if(language)"المبلغ المراد تخصيصه: "else"Amount to allocate: ")+money(1999,Currency.EGP),(if(language)"المتبقي في الكشف بعد التخصيص: "else"Statement remaining after allocation: ")+money(0,Currency.EGP),(if(language)"الدين الحالي دون تغيير: "else"Current debt unchanged: ")+money(12345,Currency.EGP)))ui.onNodeWithText(text).performScrollTo().assertIsDisplayed()
                capture("preview-$language-$theme")
                ui.onNodeWithText(if(language)"إلغاء"else"Cancel").performClick()
                ui.onNodeWithText(if(language)"تخصيص السداد المسجل"else"Allocate recorded payment").performScrollTo().assertIsDisplayed()
                assertEquals(original,runBlocking { repo.fingerprint() })
            }catch(t:Throwable){capture("preview-failure-$language-$theme");throw t}
        }
    }
    @Test fun invalidStatementShowsLocalizedErrorInsideEditorInFourModes() {
        for(language in listOf(false,true))for(theme in listOf(true,false)) {
            ui.runOnUiThread { ar=language;dark=theme };ui.waitForIdle()
            ui.onNodeWithText(if(language)"إضافة كشف البنك"else"Add bank statement").performScrollTo().performClick()
            ui.onNodeWithText(if(language)"حفظ"else"Save").performClick()
            val expected=if(language)"أدخل تاريخاً صحيحاً بصيغة سنة-شهر-يوم."else"Enter a valid date in YYYY-MM-DD format."
            try { ui.waitUntil(10000){ui.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty()};ui.onNodeWithText(expected).assertIsDisplayed();capture("validation-$language-$theme") }
            catch(t:Throwable){capture("validation-failure-$language-$theme");throw t}
            ui.onNodeWithText(if(language)"تاريخ الاستحقاق"else"Payment due date").performScrollTo().performTextReplacement(LocalDate.now().minusDays(1).toString())
            ui.onNodeWithText((if(language)"رصيد الكشف"else"Statement balance")+" · EGP").performScrollTo().performTextInput("19.99")
            ui.onNodeWithText(if(language)"حفظ"else"Save").performClick()
            val dueError=if(language)"يجب أن يكون تاريخ الاستحقاق بعد تاريخ الكشف."else"Due date must be after the statement date."
            ui.waitUntil(10000){ui.onAllNodesWithText(dueError).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText(dueError).assertIsDisplayed()
            ui.onNodeWithText(if(language)"تاريخ الاستحقاق"else"Payment due date").performScrollTo().performTextReplacement(LocalDate.now().plusDays(10).toString())
            ui.onNodeWithText(if(language)"الحد الأدنى من البنك"else"Bank minimum").performScrollTo().performTextInput("20")
            ui.onNodeWithText(if(language)"حفظ"else"Save").performClick()
            val minimumError=if(language)"أدخل رصيد كشف غير سالب وحداً أدنى لا يتجاوز هذا الرصيد."else"Use a non-negative statement balance and a minimum no greater than that balance."
            ui.waitUntil(10000){ui.onAllNodesWithText(minimumError).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText(minimumError).assertIsDisplayed()
            val minimumField=ui.onNode(hasText(if(language)"الحد الأدنى من البنك"else"Bank minimum") and hasSetTextAction()).performScrollTo().fetchSemanticsNode()
            capture("minimum-validation-$language-$theme")
            val density=context.resources.displayMetrics.density
            assertTrue("Focused statement field has no complete 48dp target: ${minimumField.boundsInRoot}, layout=${minimumField.size}",minimumField.boundsInRoot.height+0.5f>=48*density&&minimumField.boundsInRoot.width+0.5f>=48*density)
            val label=ui.onNode(hasText(if(language)"الحد الأدنى من البنك"else"Bank minimum") and !hasSetTextAction(),useUnmergedTree=true).fetchSemanticsNode()
            val layouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>();check(label.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
            val text=layouts.single()
            java.io.File(context.filesDir,"qa-credit/field-geometry-$language-$theme.txt").writeText("field=${minimumField.boundsInRoot},layout=${minimumField.size},density=$density,label=${label.boundsInRoot},text=${text.size},line=${text.getLineLeft(0)}/${text.getLineTop(0)}/${text.getLineRight(0)}/${text.getLineBottom(0)}")
            assertTrue("Focused statement label glyphs are incomplete",text.lineCount==1&&!text.isLineEllipsized(0)&&text.getLineEnd(0,visibleEnd=true)==text.layoutInput.text.length&&text.getLineRight(0)-text.getLineLeft(0)<=text.size.width+0.5f&&text.getLineTop(0)>=-0.5f&&text.getLineBottom(0)<=text.size.height+0.5f)
            ui.onNodeWithText(if(language)"إلغاء"else"Cancel").performClick()
        }
    }
    @Test fun statementDatesHaveExplicitLeftToRightIsolationInFourModes() {
        val today=LocalDate.now(ZoneId.of("Africa/Cairo"))
        for(language in listOf(false,true))for(theme in listOf(true,false)) {
            ui.runOnUiThread { ar=language;dark=theme;state=allocationSample() };ui.waitForIdle()
            val date="\u2066${today.minusDays(5)}\u2069 · "+(if(language)"الاستحقاق "else"due ")+"\u2066${today.plusDays(5)}\u2069"
            try {
                val node=ui.onNodeWithText(date).performScrollTo().assertIsDisplayed()
                val layouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                node.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                val text=layouts.single()
                for(token in listOf(today.minusDays(5).toString(),today.plusDays(5).toString())) {
                    val start=date.indexOf(token);val boxes=token.indices.map { text.getBoundingBox(start+it) }
                    assertTrue("Date reordered or split: $language/$theme/$token",boxes.zipWithNext().all { (a,b)->a.center.x<b.center.x&&kotlin.math.abs(a.top-b.top)<1 })
                }
                capture("dates-$language-$theme")
            }catch(t:Throwable){capture("dates-failure-$language-$theme");throw t}
        }
    }
    @Test fun changedRepaymentDisablesStalePreviewInFourModes() {
        for(language in listOf(false,true))for(theme in listOf(true,false)) {
            ui.runOnUiThread { ar=language;dark=theme;state=allocationSample() };ui.waitForIdle()
            ui.onNodeWithText(if(language)"مطابقة سداد مسجل بالفعل"else"Match an already recorded repayment").performScrollTo().performClick()
            ui.onNode(hasText("Synthetic repayment",substring=true) and SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role,androidx.compose.ui.semantics.Role.RadioButton)).performScrollTo().performClick()
            ui.onNodeWithText(if(language)"تخصيص السداد المسجل"else"Allocate recorded payment").performScrollTo().performClick()
            ui.runOnUiThread { state=state.copy(documents=state.documents.map { if(it.kind=="statement")it.copy(payload=JSONObject(it.payload).put("total",999).toString())else it }) };ui.waitForIdle()
            ui.onNodeWithText(if(language)"تأكيد التخصيص"else"Confirm allocation").assertIsNotEnabled()
            ui.onNodeWithText(if(language)"تغيرت بيانات السداد. ألغِ العملية وراجع التخصيص مجدداً."else"Repayment details changed. Cancel and review the allocation again.").performScrollTo().assertIsDisplayed()
            capture("stale-preview-$language-$theme")
            ui.onNodeWithText(if(language)"إلغاء"else"Cancel").performClick()
        }
    }
    @Test fun statementInformationPrecedesOptionalCardSettingsInFourModes() {
        for(language in listOf(false,true))for(theme in listOf(true,false)) {
            ui.runOnUiThread { ar=language;dark=theme;state=allocationSample() };ui.waitForIdle()
            val field=if(language)"حد الائتمان"else"Credit limit"
            try {
                ui.onAllNodesWithText(field).assertCountEquals(0)
                ui.onNodeWithText((if(language)"رصيد الكشف: "else"Statement balance: ")+money(1999,Currency.EGP)).performScrollTo().assertIsDisplayed()
                val settings=if(language)"مواعيد البطاقة وحد الائتمان"else"Card dates and limit"
                ui.onNodeWithText(settings).performScrollTo().performClick()
                ui.onNodeWithText(field).performScrollTo().assertIsDisplayed()
                val labels=if(language)listOf(field,"يوم الكشف","يوم الاستحقاق")else listOf(field,"Statement day","Payment due day")
                for(label in labels) {
                    ui.onNode(hasText(label) and hasSetTextAction()).performScrollTo()
                    val node=ui.onNode(hasText(label) and !hasSetTextAction(),useUnmergedTree=true).fetchSemanticsNode()
                    val layouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>();check(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
                    val text=layouts.single()
                    assertTrue("Card settings label wraps or clips: $label",text.lineCount==1&&node.boundsInRoot.height+0.5f>=text.size.height&&node.boundsInRoot.width+0.5f>=text.size.width&&!text.isLineEllipsized(0))
                }
                capture("card-settings-$language-$theme")
                ui.onNodeWithText(settings).performScrollTo().performClick()
                ui.onAllNodesWithText(field).assertCountEquals(0)
            }catch(t:Throwable){capture("hierarchy-failure-$language-$theme");throw t}
        }
    }
    @Test fun statementFieldLabelsStayOnOneLineAtSystemFontScaleInFourModes() {
        val failures=mutableListOf<String>()
        for(language in listOf(false,true))for(theme in listOf(true,false)) {
            ui.runOnUiThread { ar=language;dark=theme };ui.waitForIdle()
            ui.onNodeWithText(if(language)"إضافة كشف البنك"else"Add bank statement").performScrollTo().performClick()
            val labels=if(language)listOf("تاريخ الكشف","تاريخ الاستحقاق","الحد الأدنى من البنك")else listOf("Statement date","Payment due date","Bank minimum")
            for(label in labels) {
                ui.onNode(hasText(label) and hasSetTextAction()).performScrollTo()
                val node=ui.onNode(hasText(label) and !hasSetTextAction(),useUnmergedTree=true).fetchSemanticsNode()
                val layouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>();check(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
                val layout=layouts.single()
                val full=node.boundsInRoot.width+0.5f>=layout.size.width&&node.boundsInRoot.height+0.5f>=layout.size.height&&!layout.isLineEllipsized(0)
                if(layout.lineCount!=1||!full)failures+="$language/$theme: $label lines=${layout.lineCount} full=$full"
            }
            capture("field-labels-$language-$theme")
            ui.onNodeWithText(if(language)"إلغاء"else"Cancel").performClick()
        }
        assertTrue(failures.joinToString(),failures.isEmpty())
    }
    @Test fun voidedAndReversedAllocationHistoryIsExplicitInFourModes() {
        val today=LocalDate.now(ZoneId.of("Africa/Cairo"));val failures=mutableListOf<String>()
        val payment=JournalEntry("qa-repayment","qa-repayment",EntryKind.TRANSFER,Instant.parse("2026-10-24T12:00:00Z"),"Synthetic repayment",listOf(Posting("qa-bank",-50,Currency.EGP),Posting("qa-card",50,Currency.EGP)))
        for(language in listOf(false,true))for(theme in listOf(true,false))for(reversed in listOf(false,true)) {
            val history=org.json.JSONArray().put(JSONObject().put("id","undone").put("entry",payment.id).put("minor",50).put("at",1).put("voided",true).put("voidedAt",2)).put(JSONObject().put("id","live").put("entry",payment.id).put("minor",50).put("at",3).put("voided",false))
            val statement=DocumentRow("qa-statement","statement",JSONObject().put("account","qa-card").put("currency","EGP").put("date",today.minusDays(5)).put("due",today.plusDays(5)).put("total",1999).put("minimum",JSONObject.NULL).put("allocations",history).toString())
            val reversal=payment.copy(id="qa-reversal",idempotencyKey="qa-reversal",kind=EntryKind.REVERSAL,reversesId=payment.id,postings=payment.postings.map { it.copy(signedMinor=-it.signedMinor) })
            val next=sample(-12345).let { it.copy(accounts=it.accounts+AccountRow("qa-bank","Bank","EGP","ASSET"),entries=it.entries+payment+if(reversed)listOf(reversal)else emptyList(),documents=it.documents+statement) }
            com.saldovault.app.integration.CardStatements.validate(next);next.entries.forEach { it.validate(next.accounts.map { a->a.domain() }.associateBy { it.id }) }
            ui.runOnUiThread { ar=language;dark=theme;state=next };ui.waitForIdle()
            for(label in listOf(if(language)"تخصيص مُلغى: "else"Allocation undone: ",if(reversed){if(language)"سداد معكوس: "else"Payment reversed: "}else{if(language)"المخصص: "else"Allocated: "})) {
                val text=label+money(50,Currency.EGP)
                if(ui.onAllNodesWithText(text).fetchSemanticsNodes().size!=1)failures.add("$language/$theme/$reversed missing distinct $label")else ui.onNodeWithText(text).performScrollTo().assertIsDisplayed()
            }
            val undo=if(language)"إلغاء التخصيص · إبقاء السداد الفعلي"else"Undo allocation · keep actual payment"
            if(ui.onAllNodesWithText(undo).fetchSemanticsNodes().size!=if(reversed)0 else 1)failures.add("$language/$theme/$reversed incorrect undo availability")
        }
        assertTrue(failures.joinToString(),failures.isEmpty())
    }
    @Test fun knownZeroAndDueStatesKeepStatementSeparateFromDebtInFourModes() {
        val today=LocalDate.now(ZoneId.of("Africa/Cairo"))
        for(language in listOf(false,true))for(theme in listOf(true,false))for((total,offset) in listOf(0L to 0L,19999L to -1L,15000L to 0L,21000L to 1L)) {
            val statement=DocumentRow("qa-statement","statement",JSONObject().put("account","qa-card").put("currency","EGP").put("date",today.minusDays(5)).put("due",today.plusDays(offset)).put("total",total).put("minimum",JSONObject.NULL).put("allocations",org.json.JSONArray()).toString())
            ui.runOnUiThread { ar=language;dark=theme;state=sample(-12345).let { it.copy(documents=it.documents+statement) } };ui.waitForIdle()
            for((en,arabic,value) in listOf(Triple("Current debt: ","الدين الحالي: ",12345L),Triple("Statement balance: ","رصيد الكشف: ",total),Triple("Confirmed payments: ","المدفوعات المؤكدة: ",0L),Triple("Remaining: ","المتبقي: ",total)))ui.onNodeWithText((if(language)arabic else en)+money(value,Currency.EGP)).performScrollTo().assertIsDisplayed()
            ui.onNodeWithText(if(language)"لم يُدخل الحد الأدنى"else"Minimum payment not provided").performScrollTo().assertIsDisplayed()
            ui.onAllNodesWithText(if(language)"لم يُدخل كشف الحساب"else"Statement not provided").assertCountEquals(0)
            val overdue=if(language)"مرّ الاستحقاق · راجع كشف البنك"else"Due date passed · review bank statement"
            if(offset<0&&total>0)ui.onNodeWithText(overdue).performScrollTo().assertIsDisplayed()else ui.onAllNodesWithText(overdue).assertCountEquals(0)
        }
    }
}
