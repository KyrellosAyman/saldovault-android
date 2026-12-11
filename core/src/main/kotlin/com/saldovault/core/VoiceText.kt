package com.saldovault.core

/** Strip recognizer event tokens only. Never infer a purchase or replace an amount. */
object VoiceText {
    private val events = Regex("""(?i)@@@فراغ(?!\p{L})|<(?:hesitation|noise|silence|music|breath|laughter)>|\[(?:blank_audio|silence|music|noise|hesitation)]""")
    private val spaces = Regex("""[ \t]+""")
    private val repeats = Regex("""(?i)(?<!\p{L})(and then|then)(?:\s+\1)+(?!\p{L})""")
    private val repeatedThen = Regex("""(?<!\p{L})(و?بعدين)(?:\s+و?بعدين)+(?!\p{L})""")
    private val trailingJoin = Regex("""(?i)\s+(?:and then|and|then|وبعدين|بعدين|ثم|و)\s*$""")
    fun clean(text: String): String = events.replace(text, " ").replace(spaces, " ").trim()
        .replace(repeats) { it.groupValues[1] }
        .replace(repeatedThen) { it.groupValues[1] }
    fun mixed(text: String): Boolean = clean(text).let { words ->
        words.any { it in '\u0600'..'\u06ff' && it.isLetter() } &&
            words.any { it in 'A'..'Z' || it in 'a'..'z' }
    }
    // On an ambiguous multi-amount clause, show the actual span for this draft
    // instead of reprinting the same list of other payments on each card.
    fun excerpts(text: String, drafts: List<DiaryDraft>): List<String> {
        val normalized = Digits.normalize(text)
        val groups = drafts.groupBy { it.payment.text }
        return drafts.map { draft ->
            val p = draft.payment
            val start = normalized.lastIndexOf(p.text, p.evidenceStart)
            val sameClause = start >= 0 && groups.getValue(p.text).count {
                it.payment.evidenceStart in start until start + p.text.length
            } > 1
            if (sameClause && draft.received == null && p.evidenceStart >= start &&
                p.evidenceEnd in (p.evidenceStart + 1)..(start + p.text.length)) {
                normalized.substring(p.evidenceStart, p.evidenceEnd).trim()
            } else if (drafts.size > 1) p.text.replace(trailingJoin, "").ifBlank { p.text } else p.text
        }
    }
}
