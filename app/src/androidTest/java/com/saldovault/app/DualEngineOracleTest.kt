package com.saldovault.app

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.core.LanguageRouter
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.util.concurrent.atomic.AtomicReference

/**
 * LAB-ONLY DIAGNOSTIC, no production change. For each of the same 20 SYNTHETIC fixtures (sha-verified, unchanged), run
 * production-style language detection, then BOTH engines on the whole window, and score each engine's raw output with the
 * UNCHANGED CodeSwitchScorer.
 *
 * "either engine passes" (ORACLE_BEST) is an UPPER BOUND on what choosing between the two outputs could give. It is NOT product
 * performance: the product cannot know which output is right, and this test never merges fields across candidates. The English
 * engine is forced to "en" and the Arabic engine always runs, so on audio in the other language one engine is expected to produce
 * poor text; those lines are observations, not defects. Synthetic TTS only; CPU path; no real voice.
 *
 * No accuracy assertion: this test records. A failed call for one fixture or engine is logged and the other fixtures continue;
 * all evidence is logged first, then ONE aggregate assertion at the end (engine failures, fixtures not run for budget).
 *
 * NATIVE REGISTRY: Moonshine's native handle registry is process-wide, so this class and MultiEntryProductionPathTest must run
 * SEQUENTIALLY (one instrumentation run does that) and each must close in c99. DualHarness.claim/release turns a violation into a
 * clear failure. Time: shared global deadlines in DualHarness.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class DualEngineOracleTest {
    companion object {
        const val WHO = "DualEngineOracleTest"
        val engines = AtomicReference<DiagnosticEngines?>()
    }

    @Test fun c01_construct() {
        assertTrue("global work budget already spent before construct (elapsed ${DualHarness.elapsedS()} s)", DualHarness.canStartWork())
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        DualHarness.claim(WHO)
        try { engines.set(DualHarness.timed("oracle-construct", DualHarness.CONSTRUCT_TIMEOUT_S) { DiagnosticEngines(ctx) }) }
        catch (t: Throwable) { DualHarness.release(WHO); throw t }
    }

    @Test fun c02_allFixturesBothEngines() {
        val e = engines.get() ?: throw AssertionError("c01 did not complete")
        var routedPass = 0; var arPass = 0; var enPass = 0; var either = 0; var n = 0
        val failures = ArrayList<String>(); val notRun = ArrayList<String>()
        for ((i, fx) in CodeSwitchAcceptanceTest.FIXTURES.withIndex()) {
            if (!DualHarness.canStartWork()) { notRun += fx.id; continue }
            val expect = CodeSwitchExpectations.ALL[i]
            assertEquals(fx.id, expect.id)
            val samples = DualHarness.toFloats(DualHarness.fixtureShorts(fx.id)) // integrity failure = invalid setup, aborts
            val th = DualHarness.threads()
            val route = DualHarness.attempt("route ${fx.id}", onTimeout = { e.cancel() }) { e.route(samples, th) }
            val ar = DualHarness.attempt("arabic ${fx.id}", onTimeout = { e.cancel() }) { e.arabicRaw(samples) }
            val en = DualHarness.attempt("english ${fx.id}", onTimeout = { e.cancel() }) { e.englishRaw(samples, th) }
            val r = route.first
            Log.i(DualHarness.TAG, "ORACLE_ROUTE ${fx.id} branch=${r?.branch} ar=${r?.arProb} en=${r?.enProb} margin=${r?.margin} ambiguous=${r?.ambiguous} reason=${r?.reason ?: route.second}")
            Log.i(DualHarness.TAG, "ORACLE_ARABIC ${fx.id} ms=${ar.first?.ms} failure=${ar.first?.failure ?: ar.second} text=${DualHarness.esc(ar.first?.text)}")
            Log.i(DualHarness.TAG, "ORACLE_ENGLISH ${fx.id} ms=${en.first?.ms} failure=${en.first?.failure ?: en.second} text=${DualHarness.esc(en.first?.text)}")
            route.second?.let { failures += "${fx.id} route: $it" }
            (ar.first?.failure ?: ar.second)?.let { failures += "${fx.id} arabic engine: $it" }
            (en.first?.failure ?: en.second)?.let { failures += "${fx.id} english engine: $it" }
            fun scored(name: String, o: DiagnosticEngines.Out?): Boolean {
                val t = o?.text ?: return false
                return try {
                    val s = CodeSwitchScorer.score(expect, t)
                    Log.i(DualHarness.TAG, "ORACLE_SCORE ${fx.id} engine=$name pass=${s.pass} missingEnglish=${s.missingEnglish} missingArabic=${s.missingArabic} amountOk=${s.amountOk}")
                    // Parser view of this ONE candidate alone; nothing is merged between candidates.
                    Log.i(DualHarness.TAG, "ORACLE_PARSE ${fx.id} engine=$name candidates=${MultiEntrySpec.parse(t).map { "${it.kind}/${it.amount?.minor}/${it.amount?.currency}/raw=${it.rawAmount}/issues=${it.issues.sorted()}" }}")
                    s.pass
                } catch (x: Exception) { failures += "${fx.id} $name scoring/parse threw ${x.javaClass.simpleName}"; false }
            }
            val pa = scored("ARABIC", ar.first); val pe = scored("ENGLISH", en.first)
            val routed = when (r?.branch) { LanguageRouter.Branch.ARABIC -> pa; LanguageRouter.Branch.ENGLISH -> pe; else -> false }
            Log.i(DualHarness.TAG, "ORACLE_BEST ${fx.id} routed=$routed arabic=$pa english=$pe either=${pa || pe} (upper bound only; no field merge)")
            n++; if (routed) routedPass++; if (pa) arPass++; if (pe) enPass++; if (pa || pe) either++
        }
        Log.i(DualHarness.TAG, "ORACLE_SUMMARY fixtures=$n routedPass=$routedPass arabicEnginePass=$arPass englishEnginePass=$enPass eitherPass=$either notRunBudget=$notRun failures=$failures elapsedS=${DualHarness.elapsedS()}")
        assertTrue("oracle recorded failures=$failures notRunForBudget=$notRun", failures.isEmpty() && notRun.isEmpty())
    }

    @Test fun c99_cleanup() {
        val e = engines.get() ?: throw AssertionError("c01 did not complete")
        try { DualHarness.timed("oracle-cleanup", DualHarness.CLEANUP_TIMEOUT_S) { e.close(); true } } finally { DualHarness.release(WHO) }
    }
}
