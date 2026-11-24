package com.saldovault.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.util.UUID

/**
 * LAB-ONLY screenshot and RTL coverage of the review inbox states for multi-entry captures, own-account transfer
 * (including cross-currency and the duplicate-transfer suggestion) and the raw-amount prefill. It runs on a throwaway
 * lab database only: it is skipped unless instrumentation argument `qaLabOnly=true` is passed, and it refuses to run if
 * the database already holds any account that is not a "qa-" fixture. It never confirms, ignores or deletes anything,
 * it only opens cards, picks options and ticks the separate-transfer box. Never run it on a real user's installation.
 */
@RunWith(AndroidJUnit4::class)
class ReviewStatesScreenshotTest {
    @get:Rule val ui=createEmptyComposeRule()
    private var scenario:ActivityScenario<MainActivity>?=null
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val run=UUID.randomUUID().toString().take(8)
    private val outDir get()=File(context.getExternalFilesDir(null),"qa-review-states/$run").apply { mkdirs() }

    @Before fun labGuard()=runBlocking<Unit> {
        org.junit.Assume.assumeTrue("LAB-ONLY: pass -e qaLabOnly true on a disposable test device",InstrumentationRegistry.getArguments().getString("qaLabOnly")=="true")
        // Same prerequisite VaultTestRunner.onStart sets; repeated here so the first-run access sheet can never cover nav-home.
        check(context.getSharedPreferences(AccessPlan.preferences,0).edit().putInt("completed",AccessPlan.version).commit())
        val foreign=repo.snapshot().userAccounts().filter { !it.id.startsWith("qa-") }
        assertTrue("Refusing to run: database holds non-fixture accounts (possible real user data)",foreign.isEmpty())
    }
    @After fun close(){scenario?.close()}

    private fun fixtures()=runBlocking<Unit> {
        val s=repo.snapshot()
        if(s.accounts.none { it.id=="qa-main" }) {
            repo.createAccount("QA main",Currency.EGP,AccountType.ASSET,500000,null,null,"qa-main")
            repo.createAccount("QA wallet",Currency.EGP,AccountType.ASSET,0,null,null,"qa-wallet")
            repo.createAccount("QA dollars",Currency.USD,AccountType.ASSET,0,null,null,"qa-usd")
            // An existing transfer main -> wallet of 300 EGP now, so the 300 EGP candidate below gets the duplicate suggestion.
            val accounts=repo.snapshot().accounts.associateBy { it.id }
            repo.post(CaptureTransfer.build(UUID.randomUUID().toString(),"qa-existing-transfer",null,accounts.getValue("qa-main").domain(),accounts.getValue("qa-wallet").domain(),Money(30000,Currency.EGP),null,Instant.now().minusSeconds(3600),"QA existing transfer",null))
            val evidence="source:qa-review-multi"
            repo.dao.document(DocumentRow(evidence,"source",JSONObject().put("text","I paid 500 for gas, 300 for groceries and deposited 1000 from bank account").put("sourceId","voice:qa-review").put("seenAt",System.currentTimeMillis()).toString()))
            suspend fun candidate(id:String,ev:String,text:String,raw:String?,kind:String?,issues:List<String>)=repo.dao.document(DocumentRow(id,"candidate",JSONObject().put("evidence",ev).put("provisional",false).put("occurredAt",System.currentTimeMillis()).put("text",text).put("rawAmount",raw).put("kind",kind).put("category","food").put("issues",JSONArray(issues)).toString()))
            candidate("candidate:qa-review-multi:0",evidence,"I paid 500 for gas",  "500","EXPENSE",listOf("currency_not_stated","amount_or_currency_unknown","account_ambiguous","multiple_amounts_require_review"))
            candidate("candidate:qa-review-multi:1",evidence,"300 for groceries","300","EXPENSE",listOf("currency_not_stated","amount_or_currency_unknown","account_ambiguous","multiple_amounts_require_review"))
            candidate("candidate:qa-review-multi:2",evidence,"and deposited 1000 from bank account","1000",null,listOf("deposit_direction_review","currency_not_stated","amount_or_currency_unknown","account_ambiguous","multiple_amounts_require_review"))
            val ev2="source:qa-review-transfer"
            repo.dao.document(DocumentRow(ev2,"source",JSONObject().put("text","moved 300 from main to wallet").put("sourceId","voice:qa-review-2").put("seenAt",System.currentTimeMillis()).toString()))
            // The parser never sets TRANSFER; seeding it here only exercises the review-card transfer state.
            repo.dao.document(DocumentRow("candidate:qa-review-transfer:0","candidate",JSONObject().put("evidence",ev2).put("provisional",false).put("occurredAt",System.currentTimeMillis()).put("text","moved 300 from main to wallet").put("rawAmount","300").put("kind","TRANSFER").put("account","qa-main").put("issues",JSONArray(listOf("transfer_requires_source_and_destination","currency_not_stated"))).toString()))
        }
    }

    private fun shBytes(cmd:String):ByteArray {
        val pfd=instrumentation.uiAutomation.executeShellCommand(cmd)
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
    }
    private fun sh(cmd:String)=shBytes(cmd).toString(Charsets.UTF_8)
    /** Stable frame check first, then a shell screencap into /sdcard/Download so `--directories-to-pull /sdcard/Download` returns it. */
    private fun shot(name:String) {
        ui.waitForIdle()
        val bitmap=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        val frameW=bitmap.width;val frameH=bitmap.height
        try { File(outDir,"$name.png").outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } } finally { bitmap.recycle() }
        val dir="/sdcard/Download/qa-review-states/$run"
        sh("mkdir -p $dir")
        sh("screencap -p $dir/$name.png")
        // Read the pulled-from file back through the shell and prove it is a real, non-blank PNG of screen size.
        val bytes=shBytes("cat $dir/$name.png")
        val magic=byteArrayOf(0x89.toByte(),0x50,0x4E,0x47,0x0D,0x0A,0x1A,0x0A)
        assertTrue("$name.png is not a PNG (${bytes.size} bytes)",bytes.size>5000&&bytes.copyOfRange(0,8).contentEquals(magic))
        val decoded=requireNotNull(android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size)) { "$name.png does not decode" }
        try {
            assertTrue("$name.png size ${decoded.width}x${decoded.height} differs from the stable native frame ${frameW}x${frameH}",decoded.width==frameW&&decoded.height==frameH)
            val px=IntArray(decoded.width*decoded.height/97+1){decoded.getPixel((it*97)%decoded.width,((it*97)/decoded.width*97)%decoded.height)}
            assertTrue("$name.png looks blank",px.toSet().size>8)
        } finally { decoded.recycle() }
        android.util.Log.i("ReviewStates","shot $name ok bytes=${bytes.size} sha=${java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}}")
    }
    private fun ModeText(ar:Boolean,en:String,arabic:String)=if(ar)arabic else en

    private fun openReview(ar:Boolean,theme:String) {
        runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme);repo.setting("appLock","false");repo.setting("privacyScreen","false") }
        scenario=ActivityScenario.launch(MainActivity::class.java)
        scenario!!.onActivity { assertFalse("first-run access setup is showing; fixture precondition failed",it.needsAccessSetup) }
        ui.waitUntil(120000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("nav-more").performClick()
        ui.onNode(hasText(ModeText(ar,"Review inbox","مراجعة المعاملات")) and hasClickAction()).performScrollTo().performClick()
        ui.waitUntil(30000){ui.onAllNodesWithText(ModeText(ar,"Not posted yet","لم يُسجل بعد"),substring=true).fetchSemanticsNodes().isNotEmpty()}
    }

    private fun pick(label:String,option:String) {
        ui.onNode(hasText(label) and hasClickAction()).performScrollTo().performClick()
        val radio=SemanticsMatcher.expectValue(SemanticsProperties.Role,androidx.compose.ui.semantics.Role.RadioButton)
        ui.onNode(hasText(option) and radio).performClick()
        ui.waitUntil(10000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()}
        ui.waitForIdle()
    }

    private fun states(ar:Boolean,theme:String) {
        fixtures()
        openReview(ar,theme)
        val tag="${if(ar)"ar"else"en"}-$theme"
        // 1. Multi-entry: three cards from one recording, each marked not posted, with its own position.
        for(n in 1..3)ui.onAllNodesWithText(ModeText(ar,"Not posted yet · Entry $n of 3","لم يُسجل بعد · المعاملة $n من 3"),substring=true).assertCountEquals(1)
        ui.onAllNodesWithText(ModeText(ar,"Each entry is confirmed or ignored on its own","كل معاملة تُؤكد أو تُتجاهل على حدة"),substring=true).assertCountEquals(3)
        // 2. Raw-amount prefill, labeled not confirmed, still needing an account.
        ui.onAllNodesWithText(ModeText(ar,"Amount heard: 500","المبلغ المسموع: 500"),substring=true).assertCountEquals(1)
        ui.onAllNodesWithText(ModeText(ar,"Pre-filled, not confirmed","معبأ مسبقاً وغير مؤكد"),substring=true).assertCountEquals(4)
        shot("$tag-1-multi-entry")
        // The deposit card must not pick a direction by itself: no kind chosen, so the Confirm button stays disabled.
        ui.onAllNodesWithText(ModeText(ar,"Confirm actual entry","تأكيد المعاملة الفعلية")).assertAll(isNotEnabled())
        // 3. Transfer card: To account not chosen yet, so confirm is disabled.
        val confirm=ModeText(ar,"Confirm transfer","تأكيد التحويل")
        ui.onNode(hasText(confirm)).performScrollTo().assertIsNotEnabled()
        ui.onNodeWithText(ModeText(ar,"Direction is never guessed","لا يُخمَّن الاتجاه"),substring=true).assertExists()
        shot("$tag-2-transfer-start")
        // 4. Same-currency destination with an existing similar transfer: suggestion shown, confirm needs the separate-transfer tick.
        pick(ModeText(ar,"To account","الحساب المستلِم"),"QA wallet · EGP")
        ui.onNodeWithText(ModeText(ar,"A similar transfer already exists","يوجد تحويل مشابه"),substring=true).performScrollTo().assertExists()
        ui.onNode(hasText(confirm)).performScrollTo().assertIsNotEnabled()
        shot("$tag-3-transfer-duplicate")
        ui.onNodeWithText(ModeText(ar,"This was a separate transfer","هذا تحويل آخر مستقل")).performScrollTo().performClick()
        ui.waitForIdle()
        ui.onNode(hasText(confirm) and hasClickAction()).performScrollTo().assertIsEnabled()
        shot("$tag-4-transfer-separate-ticked")
        // 5. Cross-currency: explicit received amount is required, nothing is fabricated.
        pick(ModeText(ar,"To account","الحساب المستلِم"),"QA dollars · USD")
        ui.onNodeWithText(ModeText(ar,"Amount received · destination currency","المبلغ المستلم · بعملة الحساب الوجهة")).performScrollTo().assertExists()
        ui.onNode(hasText(confirm)).performScrollTo().assertIsNotEnabled()
        shot("$tag-5-transfer-cross-currency")
        // Nothing was posted or removed by this test.
        runBlocking {
            assertEquals(1,repo.snapshot().entries.count { it.kind==EntryKind.TRANSFER })
            assertEquals(4,repo.snapshot().docs("candidate").size)
        }
        // RTL: the layout direction really is RTL in Arabic, LTR in English.
        // Compose's own resolved direction on a real composed node (not the system configuration).
        val composed=ui.onAllNodesWithText(ModeText(ar,"Not posted yet","لم يُسجل بعد"),substring=true).onFirst().fetchSemanticsNode().layoutInfo.layoutDirection
        assertEquals(if(ar)androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr,composed)
        File(outDir,"$tag-layout.txt").writeText("arabic=$ar composeDirection=$composed systemConfigDirection=${context.resources.configuration.layoutDirection} fontScale=${context.resources.configuration.fontScale}")
    }
    @Test fun englishLight()=states(false,"light")
    @Test fun englishDark()=states(false,"dark")
    @Test fun arabicLight()=states(true,"light")
    @Test fun arabicDark()=states(true,"dark")
}
