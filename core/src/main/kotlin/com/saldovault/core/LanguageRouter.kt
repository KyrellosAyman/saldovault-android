package com.saldovault.core

/**
 * Chooses which bundled recognizer handles one speech window, from the Arabic and English probabilities that
 * Whisper reports for that window. Pure logic: no audio, no text, no Android types.
 *
 * Policy (recorded for review, not silent defaults):
 * - Only Arabic and English are candidates. A window whose overall top language is something else is still routed to
 *   whichever of the two is more likely. This is deliberate and is not a claim that the window is Arabic or English.
 * - When the overall top language is already Arabic or English, the result equals the previous unconstrained choice
 *   (the best of a subset equals the global best when the global best is in the subset).
 * - Invalid probabilities, no probability mass for either language, or an exact tie are FAILURE. The caller returns no
 *   transcript, which is the same as a failed language detection today: saved audio stays resumable and nothing posts.
 * - A small margin or little combined probability marks the route ambiguous. The branch is still the more likely one;
 *   ambiguity is logged so it can be reviewed, not hidden.
 */
object LanguageRouter {
    enum class Branch { ARABIC, ENGLISH, FAILURE }
    data class Route(val branch: Branch, val arProb: Float, val enProb: Float, val margin: Float, val ambiguous: Boolean, val reason: String)

    /** Order matters: index 0 is Arabic, index 1 is English. */
    val ALLOWED: List<String> = listOf("ar", "en")
    const val AMBIGUOUS_MARGIN = 0.10f
    const val LOW_MASS = 0.10f
    const val TIE_EPSILON = 1e-6f

    /** A failed or abandoned window: a code only, never audio or text. Codes used by callers: closed, cancelled, detect-null, wrong-size. */
    fun failure(code: String) = Route(Branch.FAILURE, 0f, 0f, 0f, true, code)

    private fun valid(p: Float) = p.isFinite() && p >= 0f && p <= 1.0001f

    fun decide(arProb: Float, enProb: Float): Route {
        if (!valid(arProb) || !valid(enProb)) return Route(Branch.FAILURE, arProb, enProb, 0f, true, "invalid-probabilities")
        val total = arProb + enProb
        if (total <= 0f) return Route(Branch.FAILURE, arProb, enProb, 0f, true, "no-probability-mass")
        if (Math.abs(arProb - enProb) < TIE_EPSILON) return Route(Branch.FAILURE, arProb, enProb, 0f, true, "tie")
        val margin = Math.abs(arProb - enProb) / total
        val branch = if (arProb > enProb) Branch.ARABIC else Branch.ENGLISH
        val reasons = buildList {
            if (margin < AMBIGUOUS_MARGIN) add("low-margin")
            if (total < LOW_MASS) add("low-ar-en-mass")
        }
        return Route(branch, arProb, enProb, margin, reasons.isNotEmpty(), if (reasons.isEmpty()) "clear" else reasons.joinToString("+"))
    }
}
