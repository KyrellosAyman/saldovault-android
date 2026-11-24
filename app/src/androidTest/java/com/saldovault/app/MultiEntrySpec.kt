package com.saldovault.app

import com.saldovault.core.Account
import com.saldovault.core.AccountType
import com.saldovault.core.CaptureCandidate
import com.saldovault.core.Currency
import com.saldovault.core.EntryKind
import com.saldovault.core.FinancialParser

/**
 * Pure-JVM spec for the reproducible multi-entry cases (no Android dependency, so it compiles and self-checks on a JVM).
 *
 * Each case concatenates EXISTING sha-verified synthetic fixture WAVs (see CodeSwitchAcceptanceTest.FIXTURES) with
 * generated digital silence. No new audio is synthesized. The concatenated PCM sha256 is pinned below and re-checked at run time.
 * Digital silence is not real room noise; real recordings are not represented.
 *
 * Evaluation is per entry and exact: kind, amount (minor units) and currency must all come from ONE parser candidate.
 * Nothing is merged across candidates. Accounts: one EGP and one USD asset account, NO instruments, so the parser can
 * only learn a currency from the words heard; it cannot infer one from "the only account".
 */
object MultiEntrySpec {
    data class Piece(val fixture: String, val gapAfterMs: Int)
    data class Entry(val label: String, val minor: Long, val currency: Currency, val kind: EntryKind = EntryKind.EXPENSE)
    data class Case(
        val id: String, val pieces: List<Piece>, val entries: List<Entry>, val pcmSha256: String,
        /** Prediction from SpeechWindows rules (>=64000 samples buffered, >=15 quiet 512-frames, or 128000 samples). Checked at run time. */
        val expectedWindows: Int, val expectedFirstWindowNewSamples: Int?, val intent: String
    )
    val ACCOUNTS = listOf(Account("egp", "EGP account", Currency.EGP, AccountType.ASSET), Account("usd", "USD account", Currency.USD, AccountType.ASSET))

    val CASES = listOf(
        Case("ME1_short_entries_one_window",
            listOf(Piece("ctrl-en-pure", 700), Piece("ctrl-ar-pure", 0)),
            listOf(Entry("I spent fifty dollars today", 5000, Currency.USD), Entry("دفعت خمسين جنيه النهارده", 5000, Currency.EGP)),
            "9d0290a602b9625de2a483e2859dc32f3c6be8e40d0828bd492d75624396864b", 1, null,
            "5.62 s total, under the 4 s pause-cut floor at the gap: expect ONE window holding an English and an Arabic entry, so one engine hears both"),
        Case("ME2_pause_cut_between_entries",
            listOf(Piece("us-en-1", 1200), Piece("ctrl-ar-pure", 0)),
            listOf(Entry("I spent forty dollars on gas at Shell", 4000, Currency.USD), Entry("دفعت خمسين جنيه النهارده", 5000, Currency.EGP)),
            "337425a7ce29b6faca1d7e5f7caa9205708094a4ec730d7d22e5e00ab7d43e1e", 2, 64000,
            "1.2 s gap after a 3.0 s entry: expect a pause cut at 64000 samples, then per-window routing of the English and Arabic entries"),
        Case("ME3_forced_8s_cut_inside_entry",
            listOf(Piece("us-en-1", 300), Piece("ctrl-en-pure", 300), Piece("ctrl-ar-pure", 300), Piece("eg-ar-en-1", 0)),
            listOf(Entry("I spent forty dollars on gas at Shell", 4000, Currency.USD), Entry("I spent fifty dollars today", 5000, Currency.USD),
                Entry("دفعت خمسين جنيه النهارده", 5000, Currency.EGP), Entry("دفعت خمسين جنيه في Starbucks النهارده", 5000, Currency.EGP)),
            "e2b91b86aacf9c37caf1a3cc44fdd51728548ede47f1b08d10cd9d33724fce1f", 2, 128000,
            "gaps of 0.3 s are under the 0.48 s quiet rule: expect a forced cut at 8.0 s that lands inside the third entry")
    )

    /** PCM of a case from already-verified fixture PCM; gaps are zeros. */
    fun concat(case: Case, pcm: Map<String, ShortArray>): ShortArray {
        val parts: List<Pair<ShortArray, Int>> = case.pieces.map { p -> Pair(pcm[p.fixture] ?: error("missing fixture ${p.fixture}"), p.gapAfterMs * 16) }
        val out = ShortArray(parts.sumOf { it.first.size + it.second })
        var o = 0
        for ((s, gap) in parts) { s.copyInto(out, o); o += s.size + gap }
        return out
    }

    fun parse(transcript: String): List<CaptureCandidate> = FinancialParser.parse(transcript, ACCOUNTS, emptyList(), emptyList(), emptyMap(), true)

    data class Result(val matched: List<String>, val missing: List<String>, val extra: List<String>, val withoutAmount: List<String>) {
        val pass get() = missing.isEmpty() && extra.isEmpty()
    }
    private fun show(c: CaptureCandidate) = "${c.kind}/${c.amount?.minor}/${c.amount?.currency}/raw=${c.rawAmount}/issues=${c.issues.sorted()}"

    /** Ordered one-to-one match. EXTRA = a candidate with an amount that no expected entry used (misheard or duplicated). */
    fun evaluate(entries: List<Entry>, candidates: List<CaptureCandidate>): Result {
        val used = HashSet<Int>();var last = -1
        val matched = ArrayList<String>();val missing = ArrayList<String>()
        for (e in entries) {
            val i = candidates.indices.firstOrNull { it > last && it !in used && candidates[it].let { c -> c.kind == e.kind && c.amount?.minor == e.minor && c.amount?.currency == e.currency } }
            if (i == null) missing += "${e.label} (${e.kind} ${e.minor} ${e.currency})" else { used += i;last = i;matched += "${e.label} -> ${show(candidates[i])}" }
        }
        val extra = candidates.indices.filter { it !in used && candidates[it].amount != null }.map { show(candidates[it]) }
        val none = candidates.filter { it.amount == null }.map { show(it) }
        return Result(matched, missing, extra, none)
    }

    /** Self-checks with hand-built and real-parser inputs. Returns failures; empty means the evaluator behaves as specified. */
    fun controls(): List<String> {
        val bad = ArrayList<String>()
        fun cand(kind: EntryKind?, minor: Long?, cur: Currency?, raw: String? = null) = CaptureCandidate("f", "t", if (minor != null && cur != null) com.saldovault.core.Money(minor, cur) else null, kind, null, null, null, emptySet(), 0, 1, raw)
        val two = listOf(Entry("a", 5000, Currency.USD), Entry("b", 5000, Currency.EGP))
        if (!evaluate(two, listOf(cand(EntryKind.EXPENSE, 5000, Currency.USD), cand(EntryKind.EXPENSE, 5000, Currency.EGP))).pass) bad += "exact two entries should pass"
        if (evaluate(two, listOf(cand(EntryKind.EXPENSE, 5000, Currency.USD), cand(EntryKind.EXPENSE, 5000, Currency.USD))).missing.size != 1) bad += "wrong currency on second entry must be missing"
        if (evaluate(two, listOf(cand(EntryKind.EXPENSE, 5000, Currency.EGP), cand(EntryKind.EXPENSE, 5000, Currency.USD))).pass) bad += "entries in the wrong order must not pass"
        if (evaluate(two, listOf(cand(EntryKind.EXPENSE, 5000, Currency.USD), cand(EntryKind.EXPENSE, 5000, Currency.EGP), cand(EntryKind.EXPENSE, 7500, Currency.EGP))).extra.size != 1) bad += "an extra amount must be reported"
        if (evaluate(two, listOf(cand(null, 5000, Currency.USD), cand(EntryKind.EXPENSE, 5000, Currency.EGP))).pass) bad += "unknown kind must not satisfy EXPENSE"
        if (evaluate(two, listOf(cand(EntryKind.EXPENSE, 5000, Currency.USD))).missing.size != 1) bad += "one candidate cannot satisfy two entries"
        if (evaluate(two, listOf(cand(EntryKind.EXPENSE, null, null, "50"), cand(EntryKind.EXPENSE, null, null, "50"))).missing.size != 2) bad += "amounts without a grounded currency must not count"
        // Real parser: with two currencies configured and no currency heard, no amount may be invented.
        val noCurrency = parse("I spent fifty today")
        if (noCurrency.any { it.amount != null }) bad += "parser invented a currency for 'I spent fifty today': ${noCurrency.map { show(it) }}"
        val withCurrency = parse("I spent 50 dollars today")
        if (!evaluate(listOf(Entry("x", 5000, Currency.USD)), withCurrency).pass) bad += "parser baseline 'I spent 50 dollars today': ${withCurrency.map { show(it) }}"
        // Case table sanity.
        if (CASES.map { it.id }.toSet().size != CASES.size) bad += "duplicate case ids"
        for (c in CASES) if (c.pieces.isEmpty() || c.entries.isEmpty() || c.pcmSha256.length != 64) bad += "case ${c.id} incomplete"
        return bad
    }
}
