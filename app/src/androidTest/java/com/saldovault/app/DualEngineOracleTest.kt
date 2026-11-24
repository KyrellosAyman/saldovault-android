package com.saldovault.app

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
 * No accuracy assertion: this test records. It asserts fixture integrity, engine completion, and the time budget.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class DualEngineOracleTest {
    companion object {
        val engines = AtomicReference<DiagnosticEngines?>()
        val started = System.nanoTime()
    }
    private fun spent() = (System.nanoTime() - started) / 1e9

    @Test fun c01_construct() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        engines.set(DualHarness.timed("oracle-construct", DualHarness.CONSTRUCT_TIMEOUT_S) { DiagnosticEngines(ctx) })
    }

    @Test fun c02_allFixturesBothEngines() {
        val e = engines.get() ?: throw AssertionError("c01 did not complete")
        var routedPass = 0; var arPass = 0; var enPass = 0; var either = 0; var n = 0
        val incomplete = ArrayList<String>()
        for ((i, fx) in CodeSwitchAcceptanceTest.FIXTURES.withIndex()) {
            if (spent() > DualHarness.CLASS_BUDGET_S) { incomplete += fx.id; continue }
            val expect = CodeSwitchExpectations.ALL[i]
            assertEquals(fx.id, expect.id)
            val samples = DualHarness.toFloats(DualHarness.fixtureShorts(fx.id))
            val th = DualHarness.threads()
            val route = DualHarness.timed("route ${fx.id}", onTimeout = { e.cancel() }) { e.route(samples, th) }
            val ar = DualHarness.timed("arabic ${fx.id}", onTimeout = { e.cancel() }) { e.arabicRaw(samples) }
            val en = DualHarness.timed("english ${fx.id}", onTimeout = { e.cancel() }) { e.englishRaw(samples, th) }
            Log.i(DualHarness.TAG, "ORACLE_ROUTE ${fx.id} branch=${route.branch} ar=${route.arProb} en=${route.enProb} margin=${route.margin} ambiguous=${route.ambiguous} reason=${route.reason}")
            Log.i(DualHarness.TAG, "ORACLE_ARABIC ${fx.id} ms=${ar.ms} failure=${ar.failure} text=${ar.text}")
            Log.i(DualHarness.TAG, "ORACLE_ENGLISH ${fx.id} ms=${en.ms} failure=${en.failure} text=${en.text}")
            fun scored(name: String, o: DiagnosticEngines.Out): Boolean {
                val t = o.text ?: return false
                val s = CodeSwitchScorer.score(expect, t)
                Log.i(DualHarness.TAG, "ORACLE_SCORE ${fx.id} engine=$name pass=${s.pass} missingEnglish=${s.missingEnglish} missingArabic=${s.missingArabic} amountOk=${s.amountOk}")
                // Parser view of this ONE candidate alone; nothing is merged between candidates.
                Log.i(DualHarness.TAG, "ORACLE_PARSE ${fx.id} engine=$name candidates=${MultiEntrySpec.parse(t).map { "${it.kind}/${it.amount?.minor}/${it.amount?.currency}/raw=${it.rawAmount}/issues=${it.issues.sorted()}" }}")
                return s.pass
            }
            val pa = scored("ARABIC", ar); val pe = scored("ENGLISH", en)
            val routed = if (route.branch == com.saldovault.core.LanguageRouter.Branch.ARABIC) pa else if (route.branch == com.saldovault.core.LanguageRouter.Branch.ENGLISH) pe else false
            Log.i(DualHarness.TAG, "ORACLE_BEST ${fx.id} routed=$routed arabic=$pa english=$pe either=${pa || pe} (upper bound only; no field merge)")
            n++; if (routed) routedPass++; if (pa) arPass++; if (pe) enPass++; if (pa || pe) either++
            assertNull("${fx.id} arabic engine failure", ar.failure)
            assertNull("${fx.id} english engine failure", en.failure)
        }
        Log.i(DualHarness.TAG, "ORACLE_SUMMARY fixtures=$n routedPass=$routedPass arabicEnginePass=$arPass englishEnginePass=$enPass eitherPass=$either notRunBudget=$incomplete elapsedS=${spent()}")
        assertTrue("budget spent before these fixtures ran: $incomplete", incomplete.isEmpty())
    }

    @Test fun c99_cleanup() {
        val e = engines.get() ?: throw AssertionError("c01 did not complete")
        DualHarness.timed("oracle-cleanup", DualHarness.CLEANUP_TIMEOUT_S) { e.close(); true }
    }
}
