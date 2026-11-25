package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

/**
 * Regression tests on REAL transcripts observed in the run15 segmentation matrix (matrix-sx18g7kxhq31a, synthetic TTS, one device).
 * Account setup mirrors MultiEntrySpec: one EGP and one USD asset account, no instruments, so a currency can only come from the words heard.
 * Expected = exact ordered (kind, minor amount, currency) list; any extra candidate with an amount fails. Parser and joiner are unchanged.
 */
class MultiWindowTranscriptRegressionTest {
    private val accounts = listOf(Account("egp", "EGP account", Currency.EGP, AccountType.ASSET), Account("usd", "USD account", Currency.USD, AccountType.ASSET))
    private fun parse(t: String) = FinancialParser.parse(t, accounts, emptyList(), emptyList(), emptyMap(), true)
    private fun shape(c: List<CaptureCandidate>) = c.map { Triple(it.kind, it.amount?.minor, it.amount?.currency) }
    private val USD40 = Triple(EntryKind.EXPENSE as EntryKind?, 4000L as Long?, Currency.USD as Currency?)
    private val USD50 = Triple(EntryKind.EXPENSE as EntryKind?, 5000L as Long?, Currency.USD as Currency?)
    private val EGP50 = Triple(EntryKind.EXPENSE as EntryKind?, 5000L as Long?, Currency.EGP as Currency?)
    private val AR = "دفعت خمسين جنيه النهاردة"

    @Test fun me3EnglishTailWithRepeatedMorningWordYieldsExactlyFortyAndFiftyUsd() {
        val observedRun15 = "I spent \$40 on gases shallow this morning. I spent \$50 today."
        assertEquals("run15 ME3-C English part: exactly 4000 USD and 5000 USD", listOf(USD40, USD50), shape(parse(observedRun15)))
        val observedRun14Repeat = "I spent \$40 on gases shallow this morning. morning. I spent \$50 today."
        assertEquals("run14 ME3-C repeated 'morning.' tail: still exactly two candidates", listOf(USD40, USD50), shape(parse(observedRun14Repeat)))
    }
    @Test fun joinerDropsTwoWordOverlapButKeepsASingleRepeatedWordAndParserStillGetsNoExtraCandidate() {
        val w0 = "I spent \$40 on gases shallow this morning."
        val two = TranscriptJoiner.append(w0, "this morning. I spent \$50 today.")
        assertEquals("two-word overlap 'this morning.' is dropped exactly once", "I spent \$40 on gases shallow this morning. I spent \$50 today.", two)
        val one = TranscriptJoiner.append(w0, "morning. I spent \$50 today.")
        assertEquals("a single repeated word is NOT dropped (joiner needs 2+ words): documented limitation", "I spent \$40 on gases shallow this morning. morning. I spent \$50 today.", one)
        assertEquals("parser: the duplicated word does not create a candidate", listOf(USD40, USD50), shape(parse(one)))
    }
    @Test fun me3FullObservedTranscriptsGiveExactlyFourCandidates() {
        val c = "I spent \$40 on gases shallow this morning. I spent \$50 today. مستدعي مستدعي\n$AR.\nدفعت خمسين جنيه في ستاربوكس النهاردة"
        assertEquals("ME3-C (junk Arabic prefix with embedded newline)", listOf(USD40, USD50, EGP50, EGP50), shape(parse(c)))
        val b = "I spent \$40 on gases shallow this morning. I spent \$50 today. $AR.\nدفعت خمسين جنيه في ستاربوكس النهاردة"
        assertEquals("ME3-B (clean)", listOf(USD40, USD50, EGP50, EGP50), shape(parse(b)))
    }
    @Test fun me1WithUnrelatedArabicPrefixLineStillYieldsFiveThousandUsdAndEgp() {
        val c = "I spent \$50 today. سرعي\nدفعت خمسين جنيه النهار"
        assertEquals("ME1-C: junk prefix line 'سرعي' then the Arabic entry", listOf(USD50, EGP50), shape(parse(c)))
        val b = "I spent \$50 today. دفعت خمسين جنيه النهار"
        assertEquals("ME1-B clean", listOf(USD50, EGP50), shape(parse(b)))
        val onlyPrefix = "سرعي"
        assertTrue("a junk-only Arabic fragment yields no candidate with an amount", parse(onlyPrefix).none { it.amount != null })
    }
    @Test fun lostArabicEntryIsNotInventedFromTheEnglishOne() {
        assertEquals("ME1-PROD / ME2-C shapes: only the spoken entry exists, no invented EGP", listOf(USD50), shape(parse("I spent \$50 today.")))
        assertEquals(listOf(USD40), shape(parse("I spent \$40 on gases shallow this morning.")))
    }
}
