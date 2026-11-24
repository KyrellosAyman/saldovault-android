package com.saldovault.core

import com.saldovault.core.LanguageRouter.Branch
import org.junit.Assert.*
import org.junit.Test

class LanguageRouterTest {
    @Test fun allowedOrderIsArabicThenEnglish() = assertEquals(listOf("ar", "en"), LanguageRouter.ALLOWED)

    @Test fun pureEnglishRoutesEnglishAndIsClear() {
        val r = LanguageRouter.decide(0.01f, 0.95f)
        assertEquals(Branch.ENGLISH, r.branch); assertFalse(r.ambiguous); assertEquals("clear", r.reason)
    }

    @Test fun pureArabicRoutesArabicAndIsClear() {
        val r = LanguageRouter.decide(0.93f, 0.02f)
        assertEquals(Branch.ARABIC, r.branch); assertFalse(r.ambiguous)
    }

    @Test fun otherOverallTopLanguageStillPicksTheLikelierOfTheTwo() {
        // e.g. most mass on a third language: only the ar/en relationship decides.
        assertEquals(Branch.ARABIC, LanguageRouter.decide(0.30f, 0.05f).branch)
        assertEquals(Branch.ENGLISH, LanguageRouter.decide(0.04f, 0.31f).branch)
    }

    @Test fun lowMarginIsRoutedToTheLargerButFlaggedAmbiguous() {
        val r = LanguageRouter.decide(0.40f, 0.45f)
        assertEquals(Branch.ENGLISH, r.branch); assertTrue(r.ambiguous); assertEquals("low-margin", r.reason)
        assertEquals(0.05f / 0.85f, r.margin, 1e-5f)
    }

    @Test fun littleCombinedMassIsFlaggedAmbiguous() {
        val r = LanguageRouter.decide(0.02f, 0.01f)
        assertEquals(Branch.ARABIC, r.branch); assertTrue(r.ambiguous); assertTrue(r.reason.contains("low-ar-en-mass"))
    }

    @Test fun exactTieIsAFailureNotADefault() {
        val r = LanguageRouter.decide(0.25f, 0.25f)
        assertEquals(Branch.FAILURE, r.branch); assertEquals("tie", r.reason)
    }

    @Test fun noMassIsAFailure() = assertEquals("no-probability-mass", LanguageRouter.decide(0f, 0f).reason)

    @Test fun invalidProbabilitiesAreFailures() {
        listOf(Float.NaN to 0.5f, 0.5f to Float.NaN, -0.1f to 0.5f, 0.5f to 2f, Float.POSITIVE_INFINITY to 0.1f).forEach { (a, e) ->
            val r = LanguageRouter.decide(a, e)
            assertEquals("$a/$e", Branch.FAILURE, r.branch); assertEquals("invalid-probabilities", r.reason)
        }
    }

    @Test fun swappingInputsSwapsTheBranch() {
        val a = LanguageRouter.decide(0.7f, 0.2f); val b = LanguageRouter.decide(0.2f, 0.7f)
        assertEquals(Branch.ARABIC, a.branch); assertEquals(Branch.ENGLISH, b.branch); assertEquals(a.margin, b.margin, 1e-6f)
    }

    @Test fun matchesTheUnconstrainedChoiceWheneverTheGlobalTopIsArabicOrEnglish() {
        // Global top in {ar,en} means constrained argmax equals global argmax.
        val cases = listOf(Triple(0.8f, 0.1f, "ar"), Triple(0.1f, 0.8f, "en"), Triple(0.55f, 0.40f, "ar"), Triple(0.35f, 0.5f, "en"))
        cases.forEach { (ar, en, top) ->
            val expected = if (top == "ar") Branch.ARABIC else Branch.ENGLISH
            assertEquals(expected, LanguageRouter.decide(ar, en).branch)
        }
    }

    @Test fun failureRouteCarriesOnlyACodeAndIsAFailure() {
        val r = LanguageRouter.failure("detect-null")
        assertEquals(Branch.FAILURE, r.branch); assertEquals("detect-null", r.reason); assertTrue(r.ambiguous)
        assertEquals(0f, r.arProb, 0f); assertEquals(0f, r.enProb, 0f)
    }
}
